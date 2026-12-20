package com.jarvisai.assistant

import com.jarvisai.assistant.automation.UnconfiguredWeatherProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherProviderTest {
    @Test
    fun unconfiguredProviderReturnsTruthfulUnavailableMessage() = runBlocking {
        val result = UnconfiguredWeatherProvider().getWeather("Dhaka")
        assertFalse(result.success)
        assertTrue(result.message.contains("not configured", ignoreCase = true))
        assertTrue(result.message.contains("No weather data", ignoreCase = true))
    }
}
