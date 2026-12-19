package com.jarvisai.assistant.automation

object PhoneControlPolicy {
    fun clampPercent(value: Int): Int = value.coerceIn(0, 100)
    fun clampBrightnessPercent(value: Int): Int = value.coerceIn(5, 100)

    fun percentToStreamLevel(percent: Int, max: Int): Int {
        val safeMax = max.coerceAtLeast(1)
        return ((clampPercent(percent) / 100f) * safeMax).toInt().coerceIn(0, safeMax)
    }

    fun streamLevelToPercent(current: Int, max: Int): Int {
        val safeMax = max.coerceAtLeast(1)
        return ((current.coerceIn(0, safeMax) * 100) / safeMax).coerceIn(0, 100)
    }

    fun brightnessPercentToRaw(percent: Int): Int = ((clampBrightnessPercent(percent) / 100f) * 255).toInt().coerceIn(10, 255)
    fun brightnessRawToPercent(raw: Int): Int = ((raw.coerceIn(0, 255) * 100) / 255).coerceIn(0, 100)

    fun canClaimFlashlightSuccess(hardwareAvailable: Boolean, operationSucceeded: Boolean): Boolean = hardwareAvailable && operationSucceeded
}
