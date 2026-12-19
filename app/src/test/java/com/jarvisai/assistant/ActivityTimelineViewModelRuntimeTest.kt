package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.database.SkillExecutionEntity
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import com.jarvisai.assistant.presentation.ActivityTimelineViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/**
 * Runtime checks for the Activity Timeline ViewModel over a real Room v3
 * database, the real Room Skill audit table and a real append-only JSONL
 * [FileActionLedger]. Verifies merge/sort/filter/summary/export, privacy of
 * Room detail payloads, confirmed clearing, and that clearing removes only the
 * local action ledger while Skill audit rows survive.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ActivityTimelineViewModelRuntimeTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: JarvisDatabase
    private lateinit var databaseName: String
    private lateinit var ledgerDir: File
    private lateinit var ledgerFile: File
    private lateinit var ledger: FileActionLedger
    private lateinit var store: ViewModelStore
    private var viewModel: ActivityTimelineViewModel? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        context = ApplicationProvider.getApplicationContext()
        databaseName = "jarvis-timeline-${System.nanoTime()}.db"
        database = Room.databaseBuilder(context, JarvisDatabase::class.java, databaseName)
            .addMigrations(JarvisDatabase.MIGRATION_1_2, JarvisDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        ledgerDir = Files.createTempDirectory("jarvis-timeline-ledger").toFile()
        ledgerFile = File(ledgerDir, "activity/action_ledger.jsonl")
        ledger = FileActionLedger(ledgerFile)
        store = ViewModelStore()
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        runCatching { database.close() }
        runCatching { context.deleteDatabase(databaseName) }
        ledgerDir.deleteRecursively()
    }

    private fun createViewModel(): ActivityTimelineViewModel {
        val created = ActivityTimelineViewModel(ledger, database.skillDao())
        @Suppress("UNCHECKED_CAST")
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T = created as T
        }
        val retained = ViewModelProvider(store, factory)[ActivityTimelineViewModel::class.java]
        viewModel = retained
        return retained
    }

    private suspend fun awaitUntil(
        timeoutMillis: Long = 5_000L,
        description: String,
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("Timed out waiting for: $description")
            }
            delay(10)
        }
    }

    private fun seedRealRoomAuditRows() {
        runBlocking {
            database.skillDao().insertExecution(
                SkillExecutionEntity(
                    skillId = "skill-alpha",
                    outcome = "success",
                    detail = "SECRET detail +15551234567 secret sms body",
                    createdAt = 200L
                )
            )
            database.skillDao().insertExecution(
                SkillExecutionEntity(
                    skillId = "skill-beta",
                    outcome = "update_failed",
                    detail = "SECRET failure note for Secret Contact",
                    createdAt = 400L
                )
            )
        }
    }

    @Test
    fun mergesRoomAuditAndLocalLedgerWithRealFiltersCountsAndSafeExport() = runBlocking {
        seedRealRoomAuditRows()
        ledger.record(
            ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.Flashlight(true),
                success = true,
                timestampMillis = 300L,
                id = "local-action"
            )
        )
        ledger.record(
            ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.None,
                success = true,
                pending = PendingSensitiveAction.Call("+15551234567"),
                timestampMillis = 100L,
                id = "local-confirm"
            )
        )
        ledger.awaitIdle()

        val vm = createViewModel()
        awaitUntil(description = "Room Skill audit rows to merge") {
            vm.allEvents.value.size == 4
        }

        val all = vm.allEvents.value
        assertEquals(
            listOf("skill-2", "local-action", "skill-1", "local-confirm"),
            all.map { it.id }
        )
        assertTrue(all.any { it.category == LedgerCategory.SKILL && it.skillId == "skill-alpha" })
        assertTrue(all.any { it.category == LedgerCategory.CONFIRMATION && it.outcome == LedgerOutcome.AWAITING_CONFIRMATION })

        val summary = vm.summary.value
        assertEquals(4, summary.total)
        assertEquals(1, summary.actions)
        assertEquals(1, summary.confirmations)
        assertEquals(2, summary.skills)
        assertEquals(2, summary.succeeded) // local action + skill-alpha success
        assertEquals(1, summary.failed) // skill-beta update_failed
        assertEquals(1, summary.awaitingConfirmation)
        assertEquals(0, summary.confirmed)
        assertEquals(0, summary.cancelled)

        assertEquals(4, vm.events.value.size)
        vm.setFilter(LedgerFilter.ACTIONS)
        assertEquals(listOf("local-action"), vm.events.value.map { it.id })
        vm.setFilter(LedgerFilter.CONFIRMATIONS)
        assertEquals(listOf("local-confirm"), vm.events.value.map { it.id })
        vm.setFilter(LedgerFilter.SKILLS)
        assertEquals(listOf("skill-2", "skill-1"), vm.events.value.map { it.id })
        vm.setFilter(LedgerFilter.ALL)
        assertEquals(4, vm.events.value.size)

        val exported = vm.exportJson()
        listOf(
            "+15551234567",
            "SECRET detail",
            "secret sms body",
            "SECRET failure note",
            "Secret Contact"
        ).forEach { secret ->
            assertFalse("Sensitive payload leaked into export: $secret", exported.contains(secret))
        }
        assertTrue(exported.contains("Sensitive call"))
        assertTrue(exported.contains("Skill action succeeded"))
        assertTrue(exported.contains("Skill update failed"))
        assertTrue(exported.contains("skill-alpha"))

        val root = com.google.gson.JsonParser.parseString(exported).asJsonObject
        assertEquals("jarvis-action-timeline", root.get("format").asString)
        assertEquals(4, root.get("eventCount").asInt)
        assertEquals(4, root.getAsJsonArray("events").size())
        // Each exported event remains independently decodable as a valid ledger event.
        root.getAsJsonArray("events").forEach { element ->
            val decoded = ActionLedgerJson.decodeEvent(element.toString())
            assertNotNull("Exported event must validate against the allowlist", decoded)
        }
    }

    @Test
    fun confirmedClearDeletesOnlyLedgerAndPreservesRoomSkillAuditRows() = runBlocking {
        seedRealRoomAuditRows()
        ledger.record(
            ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.BatteryStatus,
                success = true,
                timestampMillis = 500L,
                id = "ledger-action"
            )
        )
        ledger.record(
            ActionLedgerPolicy.eventForIntent(
                intent = AssistantIntent.None,
                success = true,
                pending = PendingSensitiveAction.WhatsAppMessage("Secret Contact", "secret body"),
                timestampMillis = 600L,
                id = "ledger-confirm"
            )
        )
        ledger.awaitIdle()

        val vm = createViewModel()
        awaitUntil(description = "mixed ledger and Skill rows") {
            vm.allEvents.value.size == 4
        }
        assertTrue(ledgerFile.isFile)

        vm.requestClearHistory()
        assertTrue(vm.confirmClearVisible.value)
        vm.dismissClearHistory()
        assertFalse(vm.confirmClearVisible.value)
        assertTrue("Dismiss must not delete ledger records", ledger.events.value.size == 2)

        vm.requestClearHistory()
        vm.confirmClearHistory()
        awaitUntil(description = "clear completion and Skill-only refresh") {
            !vm.confirmClearVisible.value &&
                vm.message.value?.contains("cleared") == true &&
                ledger.events.value.isEmpty() &&
                vm.allEvents.value.size == 2 &&
                vm.allEvents.value.all { it.category == LedgerCategory.SKILL }
        }

        assertFalse("Ledger file must be deleted", ledgerFile.exists())
        assertEquals(listOf("skill-2", "skill-1"), vm.allEvents.value.map { it.id })
        assertEquals(2, vm.summary.value.total)
        assertEquals(0, vm.summary.value.actions)
        assertEquals(0, vm.summary.value.confirmations)
        assertEquals(2, vm.summary.value.skills)
        assertEquals(0, vm.summary.value.awaitingConfirmation)
        assertEquals(2, vm.events.value.size)

        val remainingRoomRows = database.skillDao().recentExecutions(10)
        assertEquals(2, remainingRoomRows.size)
        assertEquals(
            "SECRET detail +15551234567 secret sms body",
            remainingRoomRows.first { it.skillId == "skill-alpha" }.detail
        )
        assertEquals(
            "SECRET failure note for Secret Contact",
            remainingRoomRows.first { it.skillId == "skill-beta" }.detail
        )

        val exportedAfterClear = vm.exportJson()
        assertFalse(exportedAfterClear.contains("Sensitive WhatsApp message"))
        assertFalse(exportedAfterClear.contains("Check battery"))
        assertTrue(exportedAfterClear.contains("skill-alpha"))

        // Reopening the ledger after clear must not resurrect deleted action records.
        val reopened = FileActionLedger(ledgerFile)
        reopened.awaitIdle()
        assertTrue(reopened.events.value.isEmpty())
    }

    @Test
    fun localLedgerEventsPersistAcrossViewModelRecreation() = runBlocking {
        ledger.record(
            ActionLedgerPolicy.eventForVolumeSet(
                success = true,
                timestampMillis = 900L,
                id = "persisted-volume"
            )
        )
        ledger.awaitIdle()

        val first = createViewModel()
        awaitUntil(description = "first ViewModel sees persisted event") {
            first.allEvents.value.any { it.id == "persisted-volume" }
        }
        store.clear()

        val reopenedLedger = FileActionLedger(ledgerFile)
        val reopenedVm = ActivityTimelineViewModel(reopenedLedger, database.skillDao())
        awaitUntil(description = "reopened ledger and ViewModel reload event") {
            reopenedVm.allEvents.value.any { it.id == "persisted-volume" }
        }
        assertEquals("Set media volume", reopenedVm.allEvents.value.single().label)
        assertEquals(LedgerOutcome.SUCCEEDED, reopenedVm.allEvents.value.single().outcome)
        reopenedLedger.awaitIdle()
        reopenedVm.clearMessage()
    }
}
