package com.jarvisai.assistant

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.services.ServiceCommand
import com.jarvisai.assistant.services.ServiceStateReducer
import com.jarvisai.assistant.services.ServiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServiceStateTest {

    @Test
    fun startPauseResumeStopAreDistinctStates() {
        var status = ServiceStatus()
        status = ServiceStateReducer.current(status, ServiceCommand.START, "Listening")
        assertEquals(AssistantServiceState.RUNNING, status.state)
        status = ServiceStateReducer.current(status, ServiceCommand.PAUSE, "Paused")
        assertEquals(AssistantServiceState.PAUSED, status.state)
        status = ServiceStateReducer.current(status, ServiceCommand.RESUME, "Listening")
        assertEquals(AssistantServiceState.RUNNING, status.state)
        status = ServiceStateReducer.current(status, ServiceCommand.STOP, "Stopped")
        assertEquals(AssistantServiceState.STOPPED, status.state)
    }

    @Test
    fun missingPermissionHasItsOwnState() {
        val status = ServiceStateReducer.current(
            ServiceStatus(),
            ServiceCommand.PERMISSION_MISSING,
            "Microphone permission required",
            "RECORD_AUDIO denied"
        )
        assertEquals(AssistantServiceState.PERMISSION_REQUIRED, status.state)
        assertEquals("RECORD_AUDIO denied", status.lastError)
    }

    @Test
    fun recoverableErrorPausesAndKeepsTheErrorVisible() {
        val running = ServiceStateReducer.current(ServiceStatus(), ServiceCommand.START, "Listening")
        val errored = ServiceStateReducer.current(running, ServiceCommand.ERROR, "Recoverable error", "mic busy")
        assertEquals(AssistantServiceState.PAUSED, errored.state)
        assertEquals("mic busy", errored.lastError)
        val recovered = ServiceStateReducer.current(errored, ServiceCommand.RECOVER, "Recovered")
        assertEquals(AssistantServiceState.RUNNING, recovered.state)
        assertNull(recovered.lastError)
    }

    @Test
    fun restartReturnsToRunningWithoutLosingTheErrorClearingSemantics() {
        val paused = ServiceStateReducer.current(
            ServiceStatus(),
            ServiceCommand.ERROR,
            "Recoverable error",
            "overlay attach failed"
        )
        val restarted = ServiceStateReducer.current(paused, ServiceCommand.RESTART, "Restarted")
        assertEquals(AssistantServiceState.RUNNING, restarted.state)
        assertNull(restarted.lastError)
    }

    @Test
    fun stoppedIsTheSafeInitialState() {
        assertEquals(AssistantServiceState.STOPPED, ServiceStatus().state)
    }
}
