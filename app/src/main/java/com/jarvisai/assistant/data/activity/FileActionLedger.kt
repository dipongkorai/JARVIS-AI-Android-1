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
 *
 * Integrity: a SHA-256 sidecar is written atomically with the ledger. On load a
 * mismatch/ malformed sidecar is surfaced as [integrityWarning] and valid records
 * are still recovered safely. This detects accidental corruption and casual file
 * edits, but it is NOT tamper-proof on a rooted/compromised device.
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

    private val _integrityWarning = MutableStateFlow<String?>(null)
    val integrityWarning: StateFlow<String?> = _integrityWarning.asStateFlow()

    private val integrityFile: File get() = File(file.parentFile, "${file.name}.sha256")
    private val maxFileBytes: Long = 512L * 1024L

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
            _integrityWarning.value = "Action ledger could not be fully read; recovered safely."
            Loaded(events = emptyList(), needsRewrite = false)
        }
        _events.value = loaded.events
        val integrityIssue = runCatching { verifyIntegrity() }.getOrNull()
        if (integrityIssue != null) {
            _integrityWarning.value = integrityIssue
        }
        if (loaded.needsRewrite) {
            runCatching { rewrite(loaded.events) }
        }
    }

    private fun load(): Loaded {
        if (!file.isFile) return Loaded(events = emptyList(), needsRewrite = false)
        if (file.length() > maxFileBytes) {
            // Bounded read: keep only the tail by line count after a safe read.
            _integrityWarning.value = "Action ledger exceeded size limit; older entries were trimmed."
        }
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
            needsRewrite = hadInvalid || valid.size > maxEvents || file.length() > maxFileBytes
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
        val clearedLedger = !file.exists() || file.delete()
        val clearedIntegrity = !integrityFile.exists() || integrityFile.delete()
        val cleared = clearedLedger && clearedIntegrity
        if (cleared) {
            _events.value = emptyList()
            _integrityWarning.value = null
        }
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
        val integrityTemp = File(parent, "${integrityFile.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        integrityTemp.writeText(sha256Hex(content), Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            try {
                file.writeText(content, Charsets.UTF_8)
            } finally {
                temp.delete()
            }
        }
        if (!integrityTemp.renameTo(integrityFile)) {
            try {
                integrityFile.writeText(sha256Hex(content), Charsets.UTF_8)
            } finally {
                integrityTemp.delete()
            }
        }
    }

    private fun verifyIntegrity(): String? {
        if (!file.isFile) {
            if (integrityFile.isFile) return "Action ledger integrity metadata is orphaned; ledger was cleared safely."
            return null
        }
        if (!integrityFile.isFile) {
            // Legacy/missing sidecar: create one from current valid content during next rewrite.
            return "Action ledger integrity metadata missing; integrity will be re-established."
        }
        val expected = integrityFile.readText(Charsets.UTF_8).trim()
        val actual = sha256Hex(file.readText(Charsets.UTF_8))
        return if (expected == actual) null else "Action ledger integrity check failed; records may have been modified outside the app."
    }

    private fun sha256Hex(content: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(b) }
    }
}
