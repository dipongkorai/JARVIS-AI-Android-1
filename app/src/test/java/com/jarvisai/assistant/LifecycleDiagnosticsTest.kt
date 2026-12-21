package com.jarvisai.assistant

import com.jarvisai.assistant.services.LifecycleDiagnostics
import com.jarvisai.assistant.voice.MicOwner
import com.jarvisai.assistant.voice.VoiceSessionCoordinator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleDiagnosticsTest {

    @After
    fun tearDown() {
        LifecycleDiagnostics.clear()
    }

    @Test
    fun recordsEventsInOrder() {
        LifecycleDiagnostics.record("MainActivity", "ON_START", nowMillis = 1)
        LifecycleDiagnostics.record("MainActivity", "ON_STOP", nowMillis = 2)
        val entries = LifecycleDiagnostics.entries.value
        assertEquals(listOf("ON_START", "ON_STOP"), entries.map { it.event })
    }

    @Test
    fun keepsOnlyTheMostRecentEntries() {
        repeat(LifecycleDiagnostics.MAX_ENTRIES + 20) { i ->
            LifecycleDiagnostics.record("Wake", "cycle-$i", nowMillis = i.toLong())
        }
        val entries = LifecycleDiagnostics.entries.value
        assertEquals(LifecycleDiagnostics.MAX_ENTRIES, entries.size)
        assertEquals("cycle-${LifecycleDiagnostics.MAX_ENTRIES + 19}", entries.last().event)
    }

    @Test
    fun lastErrorTracksOnlyFailures() {
        LifecycleDiagnostics.record("Wake", "startForeground")
        assertNull(LifecycleDiagnostics.lastError.value)
        LifecycleDiagnostics.record("Wake", "startForeground rejected", isError = true)
        assertEquals("startForeground rejected", LifecycleDiagnostics.lastError.value?.event)
    }

    @Test
    fun microphoneAcquireAndReleaseAreRecorded() {
        val coordinator = VoiceSessionCoordinator()
        coordinator.requestListening(MicOwner.CHAT)
        coordinator.requestListening(MicOwner.VISION) // denied: must not log a second acquire
        coordinator.cancelSession(MicOwner.CHAT)
        val events = LifecycleDiagnostics.entries.value.filter { it.component == "VoiceSession" }
        assertEquals(listOf("acquire CHAT", "release CHAT"), events.map { it.event })
    }

    @Test
    fun logIsMemoryOnlyAndResetsLikeAProcessRestart() {
        LifecycleDiagnostics.record("Process", "process start (in-memory log reset)")
        LifecycleDiagnostics.record("Wake", "onCreate")
        LifecycleDiagnostics.clear()
        assertTrue(LifecycleDiagnostics.entries.value.isEmpty())
        assertNull(LifecycleDiagnostics.lastError.value)
    }

    @Test
    fun longFieldsAreTruncated() {
        LifecycleDiagnostics.record("C".repeat(100), "E".repeat(500))
        val entry = LifecycleDiagnostics.entries.value.single()
        assertTrue(entry.component.length <= 40)
        assertTrue(entry.event.length <= 160)
    }
}
