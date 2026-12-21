package com.jarvisai.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.services.LifecycleDiagnostics
import com.jarvisai.assistant.services.ServiceCommand
import com.jarvisai.assistant.services.ServiceStatusBus
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.VoiceSessionCoordinator
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackgroundMicOwnershipTest {

    @Before
    fun tearDown() {
        LifecycleDiagnostics.clear()
        ServiceStatusBus.updateWake(ServiceCommand.STOP, "Stopped")
    }

    /**
     * Simulates the activity-background path in ChatViewModel.handleAppBackground():
     * release CHAT/VISION foreground mic sessions and interrupt speech. A
     * service-owned WAKE_WORD listening session must survive.
     */
    @Test
    fun wakeWordSessionSurvivesActivityBackgroundRelease() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coord = VoiceSessionCoordinator()
        val mgr = com.jarvisai.assistant.voice.VoiceRecognizerManager(context, coord)

        val wakeRequest = coord.requestListening(MicOwner.WAKE_WORD)
        assertTrue(wakeRequest is com.jarvisai.assistant.voice.MicRequestResult.Granted)

        // Same releases the activity ON_STOP path performs for the foreground console.
        mgr.stopListening(MicOwner.CHAT)
        mgr.stopListening(MicOwner.VISION)
        coord.interruptSpeakingByUser()

        val snap = coord.current()
        assertEquals(VoiceSessionPhase.LISTENING, snap.phase)
        assertEquals(MicOwner.WAKE_WORD, snap.owner)
    }

    @Test
    fun activityBackgroundReleaseDoesNotCancelWakeWordSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coord = VoiceSessionCoordinator()
        val mgr = com.jarvisai.assistant.voice.VoiceRecognizerManager(context, coord)

        assertTrue(coord.requestListening(MicOwner.WAKE_WORD) is com.jarvisai.assistant.voice.MicRequestResult.Granted)
        mgr.stopListening(MicOwner.CHAT)
        mgr.stopListening(MicOwner.VISION)

        val snap = coord.current()
        assertEquals(MicOwner.WAKE_WORD, snap.owner)
        assertEquals(VoiceSessionPhase.LISTENING, snap.phase)
    }

    @Test
    fun activityBackgroundReleaseRecordsWakeStateInDiagnostics() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val coord = VoiceSessionCoordinator()
        val mgr = com.jarvisai.assistant.voice.VoiceRecognizerManager(context, coord)

        ServiceStatusBus.updateWake(ServiceCommand.START, "Listening for wake word")
        assertTrue(coord.requestListening(MicOwner.WAKE_WORD) is com.jarvisai.assistant.voice.MicRequestResult.Granted)
        mgr.stopListening(MicOwner.CHAT)
        mgr.stopListening(MicOwner.VISION)

        val entries = LifecycleDiagnostics.entries.value
        assertTrue(entries.any { it.component == "VoiceSession" && it.event.startsWith("acquire ") })
    }
}
