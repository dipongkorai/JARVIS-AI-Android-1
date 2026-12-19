package com.jarvisai.assistant

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.InternalActionRequestGate
import com.jarvisai.assistant.data.activity.FileActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.provider.ProviderFailureClassifier
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.services.WakeWordPolicy
import com.jarvisai.assistant.services.WakeWordStartupStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class S127HardeningTest {

    @Test
    fun externalIntentWithoutTokenIsRejected() {
        val intent = Intent().apply {
            putExtra("com.jarvisai.assistant.extra.PENDING_ACTION_KIND", "call")
            putExtra("com.jarvisai.assistant.extra.PENDING_ACTION_TARGET", "+15550001111")
        }
        assertFalse(InternalActionRequestGate.consume(intent))
    }

    @Test
    fun internalTokenIsOneTimeAndValidatesPayloadBounds() {
        val intent = Intent().apply {
            putExtra("com.jarvisai.assistant.extra.PENDING_ACTION_KIND", "sms")
            putExtra("com.jarvisai.assistant.extra.PENDING_ACTION_TARGET", "Alice")
            putExtra("com.jarvisai.assistant.extra.PENDING_ACTION_BODY", "hello")
        }
        InternalActionRequestGate.attach(intent)
        assertTrue(InternalActionRequestGate.consume(intent))
        // one-time
        assertFalse(InternalActionRequestGate.consume(Intent(intent)))

        assertTrue(InternalActionRequestGate.isAllowedKind("call"))
        assertFalse(InternalActionRequestGate.isAllowedKind("delete_everything"))
        assertEquals(160, InternalActionRequestGate.sanitizeTarget("x".repeat(200))?.length)
        assertEquals(1000, InternalActionRequestGate.sanitizeBody("y".repeat(1205)).length)
    }

    @Test
    fun malformedOrUnexpectedActionKindsAreRejected() {
        assertFalse(InternalActionRequestGate.isAllowedKind(""))
        assertFalse(InternalActionRequestGate.isAllowedKind("launch_shell"))
        assertFalse(InternalActionRequestGate.isAllowedKind("CALL;rm -rf"))
        assertNull(InternalActionRequestGate.sanitizeTarget("   "))
    }

    @Test
    fun ledgerDetectsTamperingAndRecoversValidRecords() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dir = File(context.filesDir, "ledger-test").apply { mkdirs() }
        val file = File(dir, "action_ledger.jsonl")
        val ledger = FileActionLedger(file)
        val event = ActionLedgerPolicy.eventForIntent(
            intent = com.jarvisai.assistant.domain.AssistantIntent.BatteryStatus,
            success = true,
            pending = null
        )
        ledger.record(event)
        ledger.awaitIdle()

        // Tamper with the ledger file after it was written.
        file.writeText("{\"bad\":true}\n")

        val reloaded = FileActionLedger(file)
        reloaded.awaitIdle()
        val warning = reloaded.integrityWarning.value
        assertNotNull(warning)
        assertTrue(warning!!.contains("integrity", ignoreCase = true))
        // Corrupted line is not loaded as a valid event.
        assertTrue(reloaded.events.value.isEmpty())
    }

    @Test
    fun ledgerClearRemovesLedgerAndIntegrityMetadata() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dir = File(context.filesDir, "ledger-clear").apply { mkdirs() }
        val file = File(dir, "action_ledger.jsonl")
        val ledger = FileActionLedger(file)
        ledger.record(
            ActionLedgerPolicy.eventForIntent(
                intent = com.jarvisai.assistant.domain.AssistantIntent.OpenWifiSettings,
                success = true,
                pending = null
            )
        )
        ledger.awaitIdle()
        assertTrue(file.exists())
        assertTrue(File(dir, "action_ledger.jsonl.sha256").exists())

        assertTrue(ledger.clear())
        assertFalse(file.exists())
        assertFalse(File(dir, "action_ledger.jsonl.sha256").exists())
        assertTrue(ledger.events.value.isEmpty())
    }

    @Test
    fun providerClassificationStillBlocksConfigAuthInvalidUnknown() {
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.CONFIGURATION))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.AUTHENTICATION))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.INVALID_REQUEST))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.UNKNOWN))
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.CANCELLED))
        assertTrue(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.TIMEOUT))
        assertTrue(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.CONNECTION))
        assertTrue(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.RATE_LIMIT))
        assertTrue(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.SERVER_ERROR))
    }

    @Test
    fun wakeWordPolicyDoesNotStartWithoutPermissionOrEngine() {
        assertEquals(WakeWordStartupStatus.PERMISSION_REQUIRED, WakeWordPolicy.startupStatus(permissionGranted = false, engineAvailable = true))
        assertEquals(WakeWordStartupStatus.ENGINE_UNAVAILABLE, WakeWordPolicy.startupStatus(permissionGranted = true, engineAvailable = false))
        assertEquals(WakeWordStartupStatus.READY, WakeWordPolicy.startupStatus(permissionGranted = true, engineAvailable = true))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = false, micBusy = false, assistantSpeaking = false))
        assertFalse(WakeWordPolicy.shouldListen(serviceRunning = true, permissionGranted = true, micBusy = true, assistantSpeaking = false))
    }
}
