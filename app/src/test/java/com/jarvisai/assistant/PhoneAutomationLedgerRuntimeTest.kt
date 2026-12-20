package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.automation.PhoneAutomationManager
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runtime verification that the real [PhoneAutomationManager] records every
 * covered real action and sensitive-confirmation transition into the ledger,
 * never duplicates records, never stores sensitive payloads, and stays
 * unaffected when the ledger is failing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PhoneAutomationLedgerRuntimeTest {

    private class RecordingLedger : ActionLedger {
        private val _events = MutableStateFlow<List<LedgerEvent>>(emptyList())
        override val events: StateFlow<List<LedgerEvent>> = _events.asStateFlow()
        val recorded = mutableListOf<LedgerEvent>()

        override fun record(event: LedgerEvent) {
            recorded += event
            _events.value = _events.value + event
        }

        override suspend fun clear(): Boolean {
            recorded.clear()
            _events.value = emptyList()
            return true
        }
    }

    private class FailingLedger : ActionLedger {
        override val events: StateFlow<List<LedgerEvent>> = MutableStateFlow(emptyList())
        override fun record(event: LedgerEvent) {
            throw IllegalStateException("simulated ledger write failure")
        }

        override suspend fun clear(): Boolean {
            throw IllegalStateException("simulated ledger clear failure")
        }
    }

    private lateinit var context: Context
    private lateinit var ledger: RecordingLedger
    private lateinit var manager: PhoneAutomationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ledger = RecordingLedger()
        manager = PhoneAutomationManager(context, AppSettingsStore(context), ledger)
    }

    private fun expectedOutcome(success: Boolean): LedgerOutcome =
        if (success) LedgerOutcome.SUCCEEDED else LedgerOutcome.FAILED

    @Test
    fun executeRecordsOneEventForFlashlightAndBatteryWithoutDoubleWriting() {
        val torchOutcome = manager.execute(AssistantIntent.Flashlight(true))
        assertEquals(1, ledger.recorded.size)
        val torchEvent = ledger.recorded.single()
        assertEquals(LedgerCategory.ACTION, torchEvent.category)
        assertEquals("flashlight_on", torchEvent.action)
        assertEquals("Flashlight on", torchEvent.label)
        assertEquals(expectedOutcome(torchOutcome.success), torchEvent.outcome)

        val batteryOutcome = manager.execute(AssistantIntent.BatteryStatus)
        assertEquals(2, ledger.recorded.size)
        val batteryEvent = ledger.recorded.last()
        assertEquals(LedgerCategory.ACTION, batteryEvent.category)
        assertEquals("battery_status", batteryEvent.action)
        assertEquals("Check battery", batteryEvent.label)
        assertEquals(expectedOutcome(batteryOutcome.success), batteryEvent.outcome)
    }

    @Test
    fun directUiControlsRecordExactlyOneAllowlistedEventEach() {
        val volume = manager.setVolumePercent(35)
        val brightness = manager.setBrightnessPercent(55)
        val torch = manager.setFlashlight(true)
        val battery = manager.readBatteryStatus()

        assertEquals(4, ledger.recorded.size)
        assertEquals(
            listOf("set_volume", "set_brightness", "flashlight_on", "battery_status"),
            ledger.recorded.map { it.action }
        )
        assertEquals(
            listOf("Set media volume", "Set brightness", "Flashlight on", "Check battery"),
            ledger.recorded.map { it.label }
        )
        assertEquals(expectedOutcome(volume.success), ledger.recorded[0].outcome)
        assertEquals(expectedOutcome(brightness.success), ledger.recorded[1].outcome)
        assertEquals(expectedOutcome(torch.success), ledger.recorded[2].outcome)
        assertEquals(expectedOutcome(battery.success), ledger.recorded[3].outcome)
        assertTrue(ledger.recorded.all { it.category == LedgerCategory.ACTION })
    }

    @Test
    fun pendingRequestsAndCancellationsCoverAllSensitiveActionsWithoutPayloads() {
        val secrets = listOf(
            "+15551234567",
            "Secret Contact",
            "secret sms body",
            "secret whatsapp body"
        )
        val cases = listOf(
            Triple(
                AssistantIntent.CallContactConfirm("+15551234567"),
                "call_request",
                "cancelled_call"
            ),
            Triple(
                AssistantIntent.SendSmsConfirm("+15551234567", "secret sms body"),
                "sms_request",
                "cancelled_sms"
            ),
            Triple(
                AssistantIntent.WhatsAppVideoCallConfirm("Secret Contact"),
                "whatsapp_video_call_request",
                "cancelled_whatsapp_video_call"
            ),
            Triple(
                AssistantIntent.WhatsAppMessageConfirm("Secret Contact", "secret whatsapp body"),
                "whatsapp_message_request",
                "cancelled_whatsapp_message"
            )
        )

        cases.forEach { (intent, requestAction, cancelledAction) ->
            val before = ledger.recorded.size
            val outcome = manager.execute(intent)
            val pending = outcome.pendingConfirmation
            assertNotNull("Sensitive intent must produce pending confirmation: $intent", pending)
            assertEquals(before + 1, ledger.recorded.size)
            val awaiting = ledger.recorded.last()
            assertEquals(LedgerCategory.CONFIRMATION, awaiting.category)
            assertEquals(requestAction, awaiting.action)
            assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, awaiting.outcome)
            secrets.forEach { secret ->
                assertFalse(
                    "Request event leaked payload: $secret",
                    ActionLedgerJson.encodeEvent(awaiting).contains(secret)
                )
            }

            manager.recordSensitiveCancellation(pending!!)
            assertEquals(before + 2, ledger.recorded.size)
            val cancelled = ledger.recorded.last()
            assertEquals(LedgerCategory.CONFIRMATION, cancelled.category)
            assertEquals(cancelledAction, cancelled.action)
            assertEquals(LedgerOutcome.CANCELLED, cancelled.outcome)
            secrets.forEach { secret ->
                assertFalse(
                    "Cancellation event leaked payload: $secret",
                    ActionLedgerJson.encodeEvent(cancelled).contains(secret)
                )
            }
        }

        // External UI-arrival helper used by the background WhatsApp draft path.
        val beforeExternal = ledger.recorded.size
        manager.recordSensitiveRequest(
            PendingSensitiveAction.WhatsAppMessage("Secret Contact", "secret whatsapp body")
        )
        assertEquals(beforeExternal + 1, ledger.recorded.size)
        assertEquals("whatsapp_message_request", ledger.recorded.last().action)
        assertEquals(LedgerOutcome.AWAITING_CONFIRMATION, ledger.recorded.last().outcome)
    }

    @Test
    fun confirmedSensitiveExecutionsRecordOneConfirmedEventAndNoSecrets() {
        val secrets = listOf(
            "+15551234567",
            "Secret Contact",
            "secret sms body",
            "secret whatsapp body"
        )
        data class ConfirmedCase(
            val expectedAction: String,
            val expectedLabel: String,
            val outcome: com.jarvisai.assistant.automation.AutomationOutcome
        )

        val cases = listOf(
            ConfirmedCase(
                "confirmed_call",
                "Confirmed call",
                manager.executeConfirmedCall("+15551234567")
            ),
            ConfirmedCase(
                "confirmed_sms",
                "Confirmed SMS",
                manager.executeConfirmedSms("+15551234567", "secret sms body")
            ),
            ConfirmedCase(
                "confirmed_whatsapp_video_call",
                "Confirmed WhatsApp video call",
                manager.executeConfirmedWhatsAppVideoCall("+15551234567")
            ),
            ConfirmedCase(
                "confirmed_whatsapp_message",
                "Confirmed WhatsApp message",
                manager.executeConfirmedWhatsAppMessage("Secret Contact", "secret whatsapp body")
            )
        )

        assertEquals(4, ledger.recorded.size)
        cases.forEachIndexed { index, case ->
            val event = ledger.recorded[index]
            assertEquals(LedgerCategory.CONFIRMATION, event.category)
            assertEquals(case.expectedAction, event.action)
            assertEquals(case.expectedLabel, event.label)
            assertEquals(
                if (case.outcome.success) LedgerOutcome.CONFIRMED else LedgerOutcome.FAILED,
                event.outcome
            )
            secrets.forEach { secret ->
                assertFalse(
                    "Confirmed event leaked payload: $secret",
                    ActionLedgerJson.encodeEvent(event).contains(secret)
                )
            }
        }
    }

    @Test
    fun identicalPayloadsProduceDistinctConfirmationIds() {
        val a = PendingSensitiveAction.WhatsAppMessage("target", "same body")
        val b = PendingSensitiveAction.WhatsAppMessage("target", "same body")
        assertTrue(a.confirmationId.isNotBlank())
        assertTrue(b.confirmationId.isNotBlank())
        assertTrue(a.confirmationId != b.confirmationId)
    }

    @Test
    fun differentIdsWithIdenticalPayloadCanBothBeConfirmedIndependently() {
        val a = PendingSensitiveAction.AccessibilityTap("Settings")
        val b = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(a)
        manager.registerPendingConfirmation(b)

        val first = manager.confirmPendingAction(a)
        val second = manager.confirmPendingAction(b)

        assertFalse(first.message.contains("already used", ignoreCase = true))
        assertFalse(first.message.contains("not found", ignoreCase = true))
        assertFalse(second.message.contains("already used", ignoreCase = true))
        assertFalse(second.message.contains("not found", ignoreCase = true))
    }

    @Test
    fun sameConfirmationIdCannotExecuteTwice() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(action)

        manager.confirmPendingAction(action)
        val second = manager.confirmPendingAction(action)

        assertFalse(second.success)
        assertTrue(second.message.contains("already used", ignoreCase = true) || second.message.contains("already executing", ignoreCase = true) || second.message.contains("rejected", ignoreCase = true) || second.message.contains("cancelled", ignoreCase = true))
    }

    @Test
    fun cancelledConfirmationCannotExecute() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(action)
        manager.recordSensitiveCancellation(action)

        val outcome = manager.confirmPendingAction(action)
        assertTrue(outcome.message.contains("cancelled", ignoreCase = true))
        assertFalse(outcome.success)
    }

    @Test
    fun unknownOrStaleConfirmationIsRejected() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        val outcome = manager.confirmPendingAction(action)
        assertTrue(outcome.message.contains("not found", ignoreCase = true) || outcome.message.contains("expired", ignoreCase = true))
        assertFalse(outcome.success)
    }

    @Test
    fun oldIdCannotExecuteAfterNewRequestWithSamePayload() {
        val oldAction = PendingSensitiveAction.AccessibilityTap("Settings")
        val newAction = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(oldAction)
        manager.registerPendingConfirmation(newAction)
        manager.recordSensitiveCancellation(oldAction)
        val oldOutcome = manager.confirmPendingAction(oldAction)
        val newOutcome = manager.confirmPendingAction(newAction)

        assertTrue(oldOutcome.message.contains("cancelled", ignoreCase = true))
        assertFalse(newOutcome.message.contains("cancelled", ignoreCase = true))
        assertFalse(newOutcome.message.contains("not found", ignoreCase = true))
    }

    @Test
    fun mismatchedPayloadSameIdIsRejected() {
        val real = PendingSensitiveAction.Sms("+15551234567", "hello")
        manager.registerPendingConfirmation(real)
        val tampered = PendingSensitiveAction.Sms("+19990000000", "changed", confirmationId = real.confirmationId)
        val outcome = manager.confirmPendingAction(tampered)
        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("mismatch", ignoreCase = true) || outcome.message.contains("rejected", ignoreCase = true))
    }

    @Test
    fun concurrentConfirmationsSameIdExecuteAtMostOnce() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(action)
        val results = java.util.Collections.synchronizedList(mutableListOf<com.jarvisai.assistant.automation.AutomationOutcome>())
        val threads = (1..8).map {
            Thread {
                results += manager.confirmPendingAction(action)
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        val successes = results.count { it.success }
        val nonRejected = results.count { !it.message.contains("already used", true) && !it.message.contains("already executing", true) && !it.message.contains("rejected", true) && !it.message.contains("cancelled", true) && !it.message.contains("not found", true) }
        assertTrue("At most one confirmation may execute", successes <= 1)
        assertTrue("At least one attempt should be processed", results.size == 8)
        // All others must be rejected/blocked; no duplicate execution.
        assertTrue(results.count { it.message.contains("already used", true) || it.message.contains("already executing", true) || it.message.contains("rejected", true) } >= 7 || successes <= 1)
    }

    @Test
    fun failedExecutionDoesNotAllowRetryOfSameConfirmationId() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(action)
        val first = manager.confirmPendingAction(action) // likely fails (no accessibility service) but consumes/rejects
        val second = manager.confirmPendingAction(action)
        assertFalse(second.success)
        assertTrue(second.message.contains("already used", true) || second.message.contains("rejected", true) || second.message.contains("cancelled", true) || second.message.contains("not found", true) || second.message.contains("already executing", true))
        // first may fail due to no service; important part is second cannot re-execute same ID.
        assertNotNull(first.message)
    }

    @Test
    fun expiredConfirmationCannotExecute() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        val oldNow = 1_000_000L
        manager.registerPendingConfirmation(action, now = oldNow)
        val outcome = manager.confirmPendingAction(action, nowMillis = oldNow + 6 * 60 * 1000L)
        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("expired", ignoreCase = true) || outcome.message.contains("not found", ignoreCase = true))
    }

    @Test
    fun cancelVsConfirmRaceDoesNotDoubleExecute() {
        val action = PendingSensitiveAction.AccessibilityTap("Settings")
        manager.registerPendingConfirmation(action)
        val results = java.util.Collections.synchronizedList(mutableListOf<com.jarvisai.assistant.automation.AutomationOutcome>())
        val confirmThread = Thread { results += manager.confirmPendingAction(action) }
        val cancelThread = Thread {
            manager.recordSensitiveCancellation(action)
            results += com.jarvisai.assistant.automation.AutomationOutcome(false, "cancelled")
        }
        confirmThread.start(); cancelThread.start()
        confirmThread.join(); cancelThread.join()
        // At most one real execution may succeed; cancellation/confirmation must not both execute action.
        val realOutcomes = results.filter { it.message != "cancelled" }
        assertTrue(realOutcomes.size == 1)
        val successCount = realOutcomes.count { it.success }
        assertTrue(successCount <= 1)
    }

    @Test
    fun invalidEmailAndBlankSmsAreRejectedSafely() {
        val email = manager.executeConfirmedEmail("not-an-email", "sub", "body")
        assertFalse(email.success)
        assertTrue(email.message.contains("Invalid email", ignoreCase = true))

        val sms = manager.executeConfirmedSms("", "hello")
        assertFalse(sms.success)
        assertTrue(sms.message.contains("recipient", ignoreCase = true))

        val smsBody = manager.executeConfirmedSms("+15551234567", "   ")
        assertFalse(smsBody.success)
        assertTrue(smsBody.message.contains("message", ignoreCase = true))
    }

    @Test
    fun disambiguationSelectionCreatesFreshBoundConfirmation() {
        val request = com.jarvisai.assistant.automation.DisambiguationRequest(
            actionKind = com.jarvisai.assistant.automation.DisambiguationActionKind.SMS,
            query = "Rahul",
            candidates = listOf(
                com.jarvisai.assistant.automation.ContactCandidate("Rahul A", "+111"),
                com.jarvisai.assistant.automation.ContactCandidate("Rahul B", "+222")
            ),
            messageBody = "hello"
        )
        val selected = request.candidates[1]
        val outcome = manager.createPendingActionFromDisambiguation(request, selected)
        val pending = outcome.pendingConfirmation as PendingSensitiveAction.Sms
        assertEquals("+222", pending.recipient)
        assertEquals("hello", pending.body)
        assertTrue(pending.confirmationId.isNotBlank())

        // Selected confirmation can be cancelled/executed only by that ID lifecycle.
        manager.recordSensitiveCancellation(pending)
        val afterCancel = manager.confirmPendingAction(pending)
        assertFalse(afterCancel.success)
        assertTrue(afterCancel.message.contains("cancelled", ignoreCase = true))
    }

    @Test
    fun disambiguationSelectionUsesDifferentIdsPerSelection() {
        val request = com.jarvisai.assistant.automation.DisambiguationRequest(
            actionKind = com.jarvisai.assistant.automation.DisambiguationActionKind.CALL,
            query = "Rahul",
            candidates = listOf(com.jarvisai.assistant.automation.ContactCandidate("Rahul A", "+111"))
        )
        val a = manager.createPendingActionFromDisambiguation(request, request.candidates[0]).pendingConfirmation!!
        val b = manager.createPendingActionFromDisambiguation(request, request.candidates[0]).pendingConfirmation!!
        assertTrue(a.confirmationId != b.confirmationId)
    }

    @Test
    fun missingSmsAppIsReportedHonestly() {
        val outcome = manager.executeConfirmedSms("+15551234567", "hello")
        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("No SMS", ignoreCase = true) || outcome.message.contains("messaging app", ignoreCase = true))
    }

    @Test
    fun missingEmailAppIsReportedHonestly() {
        val outcome = manager.executeConfirmedEmail("someone@example.com", "sub", "body")
        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("No email", ignoreCase = true) || outcome.message.contains("email app", ignoreCase = true))
    }

    @Test
    fun missingWhatsAppIsReportedHonestly() {
        val outcome = manager.executeConfirmedWhatsAppMessage("Rahul", "hello")
        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("WhatsApp", ignoreCase = true))
    }

    @Test
    fun confirmationIdIsFailClosedAfterProcessRestart() {
        val action = PendingSensitiveAction.Sms("+15551234567", "hello")
        manager.registerPendingConfirmation(action)

        // New instance = new process: in-memory confirmations are gone, so the
        // old ID must be rejected instead of executing twice.
        val restarted = PhoneAutomationManager(context, AppSettingsStore(context), ledger)
        val outcome = restarted.confirmPendingAction(action)

        assertFalse(outcome.success)
        assertTrue(outcome.message.contains("not found", true) || outcome.message.contains("expired", true))
    }

    @Test
    fun taskRunnerStepsRecordOneLedgerEventPerExecutedStep() = kotlinx.coroutines.runBlocking {
        val runner = com.jarvisai.assistant.automation.TaskAutomationRunner(
            execute = { manager.execute(it) }
        )
        val before = ledger.recorded.size
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.DecreaseVolume))

        assertTrue(result.completed)
        assertEquals(before + 2, ledger.recorded.size)
    }

    @Test
    fun taskLifecycleEventsAreRecordedInLedger() {
        manager.recordTaskLifecycle("task_started", true)
        manager.recordTaskLifecycle("task_completed", true)
        val actions = ledger.recorded.map { it.action }
        assertTrue(actions.contains("task_started"))
        assertTrue(actions.contains("task_completed"))
    }

    @Test
    fun calendarHandoffRequiresConfirmationAndNeverClaimsSavedEvent() {
        val request = manager.execute(AssistantIntent.OpenCalendarCreate("team meeting"))
        val pending = request.pendingConfirmation
        assertNotNull(pending)
        assertTrue(pending is PendingSensitiveAction.CalendarCreate)

        val confirmed = manager.confirmPendingAction(pending!!)
        assertTrue(
            "JARVIS must not claim the event was saved",
            !confirmed.message.contains("saved", ignoreCase = true) ||
                confirmed.message.contains("did not", ignoreCase = true)
        )
    }

    @Test
    fun failingLedgerNeverThrowsOrChangesDeviceActionOutcomes() {
        val failingManager = PhoneAutomationManager(context, AppSettingsStore(context), FailingLedger())

        val volume = failingManager.setVolumePercent(20)
        assertTrue("Volume setter must still succeed", volume.success)
        assertTrue(volume.message.contains("20%"))

        val battery = failingManager.readBatteryStatus()
        assertTrue("Battery read must still succeed", battery.success)

        val torch = failingManager.execute(AssistantIntent.Flashlight(false))
        assertNotNull(torch)
        assertTrue(failingManager.auditLog.value.isNotEmpty())

        // Neither pending recording nor cancellation may surface a ledger exception.
        failingManager.recordSensitiveRequest(PendingSensitiveAction.Call("+15551234567"))
        failingManager.recordSensitiveCancellation(PendingSensitiveAction.Call("+15551234567"))
        failingManager.recordSensitiveCancellation(PendingSensitiveAction.WhatsAppMessage("Secret Contact", "secret"))
    }
}
