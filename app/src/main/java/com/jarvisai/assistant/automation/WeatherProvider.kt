package com.jarvisai.assistant.automation

data class WeatherResult(
    val success: Boolean,
    val message: String,
    val provider: String = "none"
)

interface WeatherProvider {
    suspend fun getWeather(location: String): WeatherResult
}

class UnconfiguredWeatherProvider : WeatherProvider {
    override suspend fun getWeather(location: String): WeatherResult {
        val loc = location.trim()
        return WeatherResult(
            success = false,
            provider = "unconfigured",
            message = if (loc.isBlank()) {
                "Weather provider is not configured. No weather data was fetched."
            } else {
                "Weather provider is not configured for \"$loc\". No weather data was fetched."
            }
        )
    }
}
