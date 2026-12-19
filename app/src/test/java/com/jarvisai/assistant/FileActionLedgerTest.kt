package com.jarvisai.assistant

import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class FileActionLedgerTest {

    private fun tempDir(): File = Files.createTempDirectory("jarvis-ledger-test").toFile()

    private fun ledgerFile(dir: File): File = File(dir, "activity/action_ledger.jsonl")

    private fun event(
        index: Int,
        timestamp: Long = 10_000L + index
    ): LedgerEvent = LedgerEvent(
        id = "event-$index",
        timestampMillis = timestamp,
        category = LedgerCategory.ACTION,
        action = "flashlight_on",
        label = "Flashlight on",
        outcome = LedgerOutcome.SUCCEEDED
    )

    @Test
    fun eventsPersistToJsonlAndSurviveReopen() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file)
        val first = event(1)
        val second = event(2)
        ledger.record(first)
        ledger.record(second)
        ledger.awaitIdle()

        assertTrue("Ledger file must exist after the barrier", file.isFile)
        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        assertEquals(2, lines.size)
        assertEquals(first, ActionLedgerJson.decodeEvent(lines[0]))
        assertEquals(second, ActionLedgerJson.decodeEvent(lines[1]))

        val reopened = FileActionLedger(file)
        reopened.awaitIdle()
        assertEquals(listOf(first, second), reopened.events.value)
    }

    @Test
    fun defaultFileLedgerIsCappedAtFiveHundredEvents() = runBlocking {
        assertEquals(500, ActionLedgerPolicy.MAX_EVENTS)
        val dir = tempDir()
        val file = ledgerFile(dir)
        file.parentFile.mkdirs()
        val all = (1..505).map { index -> event(index) }
        file.writeText(
            all.joinToString("\n", postfix = "\n") { ActionLedgerJson.encodeEvent(it) },
            Charsets.UTF_8
        )

        val ledger = FileActionLedger(file)
        ledger.awaitIdle()

        assertEquals(500, ledger.events.value.size)
        assertEquals("event-6", ledger.events.value.first().id)
        assertEquals("event-505", ledger.events.value.last().id)
        val rewritten = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        assertEquals("Oversized files must be compacted on load", 500, rewritten.size)
        assertEquals("event-6", ActionLedgerJson.decodeEvent(rewritten.first())?.id)
    }

    @Test
    fun customCapDropsOldestEventsAndCompactsFileOnAppend() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file, maxEvents = 4)
        (1..7).forEach { ledger.record(event(it)) }
        ledger.awaitIdle()

        assertEquals(listOf("event-4", "event-5", "event-6", "event-7"), ledger.events.value.map { it.id })
        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        assertEquals(4, lines.size)
        assertEquals(ledger.events.value, lines.mapNotNull { ActionLedgerJson.decodeEvent(it) })
    }

    @Test
    fun corruptTruncatedAndTamperedLinesAreSkippedAndRepaired() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        file.parentFile.mkdirs()
        val validA = event(1, timestamp = 101L)
        val validB = event(2, timestamp = 102L)
        val tampered = ActionLedgerJson.encodeEvent(event(3))
            .replace("Flashlight on", "Secret leaked label")
        val truncated = ActionLedgerJson.encodeEvent(event(4)).dropLast(12)
        file.writeText(
            listOf(
                ActionLedgerJson.encodeEvent(validA),
                "not-json-at-all",
                "",
                tampered,
                truncated,
                "{broken",
                ActionLedgerJson.encodeEvent(validB)
            ).joinToString("\n"),
            Charsets.UTF_8
        )

        val ledger = FileActionLedger(file)
        ledger.awaitIdle()

        assertEquals(listOf(validA, validB), ledger.events.value)
        val repaired = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        assertEquals(2, repaired.size)
        assertEquals(listOf(validA, validB), repaired.mapNotNull { ActionLedgerJson.decodeEvent(it) })
        assertTrue(file.readText().contains("Flashlight on"))
        assertFalse(file.readText().contains("Secret leaked label"))
    }

    @Test
    fun concurrentWritersNeverLoseAcceptedEventsOrCorruptStorage() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file)
        val total = 320
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(8)
        try {
            (0 until total).forEach { index ->
                executor.submit {
                    start.await()
                    ledger.record(event(index + 1))
                }
            }
            start.countDown()
        } finally {
            executor.shutdown()
            assertTrue("Writer threads must finish", executor.awaitTermination(15, TimeUnit.SECONDS))
        }

        ledger.awaitIdle()
        val events = ledger.events.value
        assertEquals(total, events.size)
        assertEquals(total, events.map { it.id }.distinct().size)
        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        assertEquals(total, lines.size)
        val decoded = lines.mapNotNull { ActionLedgerJson.decodeEvent(it) }
        assertEquals("Every persisted line must be valid JSONL", total, decoded.size)
        assertEquals(events.map { it.id }.toSet(), decoded.map { it.id }.toSet())
    }

    @Test
    fun clearDeletesOnlyLedgerAndKeepsSiblingData() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file)
        ledger.record(event(1))
        ledger.record(event(2))
        ledger.awaitIdle()

        val siblingFile = File(file.parentFile, "unrelated.txt").apply {
            writeText("keep-this-data", Charsets.UTF_8)
        }
        val siblingDir = File(dir, "other").apply { mkdirs() }
        val nested = File(siblingDir, "keep.bin").apply { writeText("keep") }

        assertTrue(ledger.clear())
        assertTrue(ledger.events.value.isEmpty())
        assertFalse("Ledger file must be removed", file.exists())
        assertEquals("keep-this-data", siblingFile.readText())
        assertEquals("keep", nested.readText())
        assertTrue(siblingFile.exists())

        assertTrue("Clearing an already empty ledger is safe", ledger.clear())
        val siblingAfter = File(file.parentFile, "after.txt").apply { writeText("safe") }
        assertTrue(siblingAfter.exists())
        assertEquals("safe", siblingAfter.readText())
    }

    @Test
    fun clearOnReopenedLedgerPreventsOldEventsFromReturning() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        FileActionLedger(file).apply {
            record(event(1))
            record(event(2))
            awaitIdle()
        }

        val reopened = FileActionLedger(file)
        reopened.awaitIdle()
        assertEquals(2, reopened.events.value.size)
        assertTrue(reopened.clear())
        reopened.awaitIdle()
        assertTrue(reopened.events.value.isEmpty())

        val afterClear = FileActionLedger(file)
        afterClear.awaitIdle()
        assertTrue(afterClear.events.value.isEmpty())
    }

    @Test
    fun writeFailureIsIsolatedAndNeverThrowsOrBlocksTheCaller() = runBlocking {
        val dir = tempDir()
        // Make the parent path a regular file so the ledger cannot create its directory.
        val blockingParent = File(dir, "not-a-directory").apply {
            writeText("blocked", Charsets.UTF_8)
        }
        val impossibleFile = File(blockingParent, "action_ledger.jsonl")
        val ledger = FileActionLedger(impossibleFile)

        // None of these calls may throw, even though persistence can never succeed.
        ledger.record(event(1))
        ledger.record(event(2))
        ledger.awaitIdle()
        assertEquals(listOf("event-1", "event-2"), ledger.events.value.map { it.id })
        assertEquals("blocked", blockingParent.readText())
        assertFalse(impossibleFile.exists())

        // Clearing still resolves and removes only in-memory state; the blocking file stays intact.
        assertTrue(ledger.clear())
        assertTrue(ledger.events.value.isEmpty())
        assertEquals("blocked", blockingParent.readText())
    }

    @Test
    fun forgedOrNonAllowlistedEventsAreRejectedBeforeMemoryDiskOrExport() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file)
        val valid = event(1)
        val forgedLabel = valid.copy(id = "forged-label", label = "+15551234567 Secret Contact")
        val forgedAction = valid.copy(id = "forged-action", action = "exfiltrate_secret")
        val forgedSkill = valid.copy(
            id = "forged-skill",
            category = LedgerCategory.SKILL,
            action = "skill_execution",
            skillId = "Secret Bank App\ninjected"
        )

        ledger.record(forgedLabel)
        ledger.record(forgedAction)
        ledger.record(forgedSkill)
        ledger.record(valid)
        ledger.awaitIdle()

        assertEquals(listOf(valid), ledger.events.value)
        val persisted = file.readText(Charsets.UTF_8)
        assertEquals(ActionLedgerJson.encodeEvent(valid) + "\n", persisted)
        assertFalse(persisted.contains("+15551234567"))
        assertFalse(persisted.contains("Secret Contact"))
        assertFalse(persisted.contains("Secret Bank App"))
        assertFalse(persisted.contains("exfiltrate_secret"))

        val exported = ActionLedgerJson.export(ledger.events.value, exportedAtMillis = 5L)
        assertFalse(exported.contains("+15551234567"))
        assertFalse(exported.contains("Secret Contact"))
        val forgedExport = ActionLedgerJson.export(listOf(forgedLabel, forgedAction), exportedAtMillis = 5L)
        assertFalse(forgedExport.contains("+15551234567"))
        assertFalse(forgedExport.contains("Secret Contact"))
        assertFalse(forgedExport.contains("exfiltrate_secret"))
        assertTrue(forgedExport.contains("\"eventCount\":0"))
    }

    @Test
    fun emptyLedgerStartsCleanAndHasNoFileUntilRecorded() = runBlocking {
        val dir = tempDir()
        val file = ledgerFile(dir)
        val ledger = FileActionLedger(file)
        ledger.awaitIdle()
        assertTrue(ledger.events.value.isEmpty())
        assertFalse(file.exists())
        assertTrue(ledger.clear())
        assertFalse(file.exists())
    }
}
