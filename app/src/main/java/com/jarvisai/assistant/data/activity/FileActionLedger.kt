package com.jarvisai.assistant.data.activity

import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Persistent, bounded, thread-safe JSONL action ledger.
 *
 * All file I/O happens on a single serialized worker; [record] is a
 * non-blocking enqueue and [clear] removes only this ledger file. Corrupt or
 * truncated lines are skipped without discarding valid records, and any I/O
 * failure is isolated so real device actions are never blocked or altered.
 */
class FileActionLedger(
    private val file: File,
    private val maxEvents: Int = ActionLedgerPolicy.MAX_EVENTS,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : ActionLedger {

    init {
        require(maxEvents > 0) { "maxEvents must be positive" }
    }

    private val _events = MutableStateFlow<List<LedgerEvent>>(emptyList())
    override val events: StateFlow<List<LedgerEvent>> = _events.asStateFlow()

    private sealed interface Command {
        data class Append(val event: LedgerEvent) : Command
        data class Clear(val done: CompletableDeferred<Boolean>) : Command
        data class Barrier(val done: CompletableDeferred<Unit>) : Command
    }

    private val commands = Channel<Command>(Channel.UNLIMITED)

    init {
        scope.launch {
            initialize()
            for (command in commands) {
                when (command) {
                    is Command.Append -> runCatching { persist(command.event) }
                    is Command.Clear -> {
                        val cleared = runCatching { clearFile() }.getOrDefault(false)
                        command.done.complete(cleared)
                    }
                    is Command.Barrier -> command.done.complete(Unit)
                }
            }
        }
    }

    override fun record(event: LedgerEvent) {
        // Defense in depth: reject forged/non-allowlisted labels before they can
        // reach memory, disk or export. Never throws or blocks the caller.
        if (!ActionLedgerPolicy.isValid(event)) return
        runCatching { commands.trySend(Command.Append(event)) }
    }

    override suspend fun clear(): Boolean {
        val done = CompletableDeferred<Boolean>()
        if (commands.trySend(Command.Clear(done)).isFailure) return false
        return done.await()
    }

    /** Waits until all previously recorded events have been processed. */
    suspend fun awaitIdle() {
        val done = CompletableDeferred<Unit>()
        if (commands.trySend(Command.Barrier(done)).isFailure) return
        done.await()
    }

    private data class Loaded(
        val events: List<LedgerEvent>,
        val needsRewrite: Boolean
    )

    private fun initialize() {
        val loaded = runCatching { load() }.getOrElse {
            Loaded(events = emptyList(), needsRewrite = false)
        }
        _events.value = loaded.events
        if (loaded.needsRewrite) {
            runCatching { rewrite(loaded.events) }
        }
    }

    private fun load(): Loaded {
        if (!file.isFile) return Loaded(events = emptyList(), needsRewrite = false)
        val lines = file.readLines(Charsets.UTF_8)
        val valid = mutableListOf<LedgerEvent>()
        var hadInvalid = false
        for (line in lines) {
            if (line.isBlank()) continue
            val event = ActionLedgerJson.decodeEvent(line)
            if (event == null) {
                hadInvalid = true
            } else {
                valid += event
            }
        }
        val capped = valid.takeLast(maxEvents)
        return Loaded(
            events = capped,
            needsRewrite = hadInvalid || valid.size > maxEvents
        )
    }

    private fun persist(event: LedgerEvent) {
        val next = (_events.value + event).takeLast(maxEvents)
        // Audit visibility does not depend on disk success.
        _events.value = next
        try {
            rewrite(next)
        } catch (_: Exception) {
            // Persistence failure is isolated; the action outcome is untouched.
        }
    }

    private fun clearFile(): Boolean {
        val cleared = !file.exists() || file.delete()
        if (cleared) _events.value = emptyList()
        return cleared
    }

    private fun rewrite(events: List<LedgerEvent>) {
        val parent = file.parentFile
        parent?.mkdirs()
        val content = if (events.isEmpty()) {
            ""
        } else {
            events.joinToString(separator = "\n", postfix = "\n") { ActionLedgerJson.encodeEvent(it) }
        }
        val temp = File(parent, "${file.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            try {
                file.writeText(content, Charsets.UTF_8)
            } finally {
                temp.delete()
            }
        }
    }
}
