package com.jarvisai.assistant.ui.components

object SystemCenterUi {
    fun permissionLabel(granted: Boolean): String = if (granted) "Granted" else "Not granted"

    fun serviceStateLabel(stateName: String): String = when (stateName.uppercase()) {
        "RUNNING" -> "Running"
        "PAUSED" -> "Paused"
        "STOPPED" -> "Stopped"
        "PERMISSION_REQUIRED" -> "Permission required"
        "ERROR" -> "Error"
        else -> stateName.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
    }

    fun availabilityLabel(available: Boolean, availableLabel: String = "Available", unavailableLabel: String = "Unavailable"): String =
        if (available) availableLabel else unavailableLabel
}
