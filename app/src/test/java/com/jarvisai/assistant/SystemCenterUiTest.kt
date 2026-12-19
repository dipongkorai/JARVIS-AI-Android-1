package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.SystemCenterUi
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemCenterUiTest {

    @Test
    fun permissionLabel_mapsGrantedAndNotGranted() {
        assertEquals("Granted", SystemCenterUi.permissionLabel(true))
        assertEquals("Not granted", SystemCenterUi.permissionLabel(false))
    }

    @Test
    fun serviceStateLabel_mapsKnownStates() {
        assertEquals("Running", SystemCenterUi.serviceStateLabel("RUNNING"))
        assertEquals("Paused", SystemCenterUi.serviceStateLabel("PAUSED"))
        assertEquals("Stopped", SystemCenterUi.serviceStateLabel("STOPPED"))
        assertEquals("Permission required", SystemCenterUi.serviceStateLabel("PERMISSION_REQUIRED"))
    }

    @Test
    fun availabilityLabel_distinguishesAvailableAndUnavailable() {
        assertEquals("Available", SystemCenterUi.availabilityLabel(true))
        assertEquals("Unavailable", SystemCenterUi.availabilityLabel(false))
        assertEquals("Connected", SystemCenterUi.availabilityLabel(true, "Connected", "Disconnected"))
        assertEquals("Disconnected", SystemCenterUi.availabilityLabel(false, "Connected", "Disconnected"))
    }
}
