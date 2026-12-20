package com.jarvisai.assistant.automation

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.WeatherProviderMode
import com.jarvisai.assistant.network.EndpointSecurity
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.security.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.math.roundToInt

data class WeatherResult(
    val success: Boolean,
    val message: String,
    val provider: String = "none",
    val locationName: String = "",
    val temperatureCelsius: Double? = null,
    val condition: String = ""
)

interface WeatherProvider {
    suspend fun getWeather(location: String): WeatherResult
    suspend fun getWeatherByCoordinates(latitude: Double, longitude: Double): WeatherResult =
        getWeather("${latitude},${longitude}")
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

/**
 * Configurable real HTTP weather provider (S15.6).
 *
 * Supports:
 * - [WeatherProviderMode.UNCONFIGURED]: fail-closed, never fabricates weather.
 * - [WeatherProviderMode.OPEN_METEO]: HTTPS Open-Meteo geocoding + forecast API.
 * - [WeatherProviderMode.OPENWEATHERMAP]: OpenWeatherMap Current Weather API using encrypted key in [SecretStore].
 * - [WeatherProviderMode.CUSTOM_OPENWEATHER]: User-configured HTTPS endpoint validated by [EndpointSecurity].
 */
class ConfigurableWeatherProvider(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    private val settingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val networkAvailability: NetworkAvailability,
    private val openMeteoGeoBaseUrl: String = "https://geocoding-api.open-meteo.com/v1",
    private val openMeteoForecastBaseUrl: String = "https://api.open-meteo.com/v1",
    private val openWeatherBaseUrl: String = "https://api.openweathermap.org/data/2.5"
) : WeatherProvider {

    override suspend fun getWeather(location: String): WeatherResult = withContext(Dispatchers.IO) {
        val settings = settingsStore.settingsFlow.first()
        val loc = location.trim().ifBlank { settings.weatherDefaultLocation.trim() }
        val mode = settings.weatherProviderMode
        if (mode == WeatherProviderMode.UNCONFIGURED) {
            return@withContext UnconfiguredWeatherProvider().getWeather(loc)
        }
        if (loc.isBlank()) {
            return@withContext WeatherResult(
                success = false,
                provider = mode.name.lowercase(),
                message = "No location specified and current location was unavailable. Try \"weather in <city>\"."
            )
        }
        if (!networkAvailability.hasValidatedInternet()) {
            return@withContext WeatherResult(
                success = false,
                provider = mode.name.lowercase(),
                message = "No internet connection. Cannot fetch live weather for \"$loc\"."
            )
        }
        return@withContext when (mode) {
            WeatherProviderMode.UNCONFIGURED -> UnconfiguredWeatherProvider().getWeather(loc)
            WeatherProviderMode.OPEN_METEO -> fetchOpenMeteoByCity(loc)
            WeatherProviderMode.OPENWEATHERMAP -> fetchOpenWeather(
                baseUrl = openWeatherBaseUrl,
                location = loc,
                lat = null,
                lon = null
            )
            WeatherProviderMode.CUSTOM_OPENWEATHER -> fetchOpenWeather(
                baseUrl = settings.weatherCustomEndpoint.trim(),
                location = loc,
                lat = null,
                lon = null
            )
        }
    }

    override suspend fun getWeatherByCoordinates(latitude: Double, longitude: Double): WeatherResult =
        withContext(Dispatchers.IO) {
            val settings = settingsStore.settingsFlow.first()
            val mode = settings.weatherProviderMode
            if (mode == WeatherProviderMode.UNCONFIGURED) {
                return@withContext UnconfiguredWeatherProvider().getWeather("")
            }
            if (!networkAvailability.hasValidatedInternet()) {
                return@withContext WeatherResult(
                    success = false,
                    provider = mode.name.lowercase(),
                    message = "No internet connection. Cannot fetch live weather for your location."
                )
            }
            return@withContext when (mode) {
                WeatherProviderMode.UNCONFIGURED -> UnconfiguredWeatherProvider().getWeather("")
                WeatherProviderMode.OPEN_METEO -> fetchOpenMeteoForecast(
                    lat = latitude,
                    lon = longitude,
                    displayLocation = "current location (${formatCoord(latitude)}, ${formatCoord(longitude)})"
                )
                WeatherProviderMode.OPENWEATHERMAP -> fetchOpenWeather(
                    baseUrl = openWeatherBaseUrl,
                    location = "",
                    lat = latitude,
                    lon = longitude
                )
                WeatherProviderMode.CUSTOM_OPENWEATHER -> fetchOpenWeather(
                    baseUrl = settings.weatherCustomEndpoint.trim(),
                    location = "",
                    lat = latitude,
                    lon = longitude
                )
            }
        }

    private fun fetchOpenMeteoByCity(city: String): WeatherResult {
        val geoBaseError = EndpointSecurity.validateEndpoint(openMeteoGeoBaseUrl)
        if (geoBaseError != null) {
            return WeatherResult(false, geoBaseError, provider = "open_meteo")
        }
        val baseUrl = openMeteoGeoBaseUrl.trimEnd('/')
        val url = "$baseUrl/search".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("name", city)
            ?.addQueryParameter("count", "1")
            ?.addQueryParameter("language", "en")
            ?.addQueryParameter("format", "json")
            ?.build()
            ?: return WeatherResult(false, "Invalid geocoding URL.", provider = "open_meteo")

        return executeJsonGet(url.toString(), "open_meteo") { body ->
            val root = JsonParser.parseString(body).asJsonObject
            val results = root.getAsJsonArray("results")
            if (results == null || results.size() == 0) {
                return@executeJsonGet WeatherResult(
                    success = false,
                    provider = "open_meteo",
                    message = "Location \"$city\" was not found."
                )
            }
            val first = results[0].asJsonObject
            val lat = first.get("latitude")?.asDouble
                ?: return@executeJsonGet WeatherResult(false, "Invalid geocoding coordinates.", provider = "open_meteo")
            val lon = first.get("longitude")?.asDouble
                ?: return@executeJsonGet WeatherResult(false, "Invalid geocoding coordinates.", provider = "open_meteo")
            val name = first.get("name")?.asString ?: city
            val country = first.get("country")?.asString.orEmpty()
            val label = if (country.isNotBlank()) "$name, $country" else name
            fetchOpenMeteoForecast(lat, lon, label)
        }
    }

    private fun fetchOpenMeteoForecast(lat: Double, lon: Double, displayLocation: String): WeatherResult {
        val baseError = EndpointSecurity.validateEndpoint(openMeteoForecastBaseUrl)
        if (baseError != null) {
            return WeatherResult(false, baseError, provider = "open_meteo")
        }
        val baseUrl = openMeteoForecastBaseUrl.trimEnd('/')
        val url = "$baseUrl/forecast".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("latitude", lat.toString())
            ?.addQueryParameter("longitude", lon.toString())
            ?.addQueryParameter("current", "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m")
            ?.build()
            ?: return WeatherResult(false, "Invalid forecast URL.", provider = "open_meteo")

        return executeJsonGet(url.toString(), "open_meteo") { body ->
            val root = JsonParser.parseString(body).asJsonObject
            val current = root.getAsJsonObject("current")
                ?: return@executeJsonGet WeatherResult(false, "Weather provider returned incomplete forecast data.", provider = "open_meteo")
            val temp = current.get("temperature_2m")?.asDouble
                ?: return@executeJsonGet WeatherResult(false, "Weather provider returned no temperature reading.", provider = "open_meteo")
            val feelsLike = current.get("apparent_temperature")?.asDouble
            val humidity = current.get("relative_humidity_2m")?.asInt
            val wind = current.get("wind_speed_10m")?.asDouble
            val code = current.get("weather_code")?.asInt ?: -1
            val condition = describeWmoCode(code)

            val details = buildList {
                add("${temp.roundToInt()}°C")
                if (condition.isNotBlank()) add(condition)
                feelsLike?.let { add("feels like ${it.roundToInt()}°C") }
                humidity?.let { add("humidity $it%") }
                wind?.let { add("wind ${it.roundToInt()} km/h") }
            }.joinToString(", ")

            WeatherResult(
                success = true,
                provider = "open_meteo",
                locationName = displayLocation,
                temperatureCelsius = temp,
                condition = condition,
                message = "Weather in $displayLocation: $details (via Open-Meteo)."
            )
        }
    }

    private fun fetchOpenWeather(
        baseUrl: String,
        location: String,
        lat: Double?,
        lon: Double?
    ): WeatherResult {
        val providerLabel = "openweathermap"
        if (baseUrl.isBlank()) {
            return WeatherResult(false, "Custom weather endpoint URL is not configured.", provider = providerLabel)
        }
        val endpointError = EndpointSecurity.validateEndpoint(baseUrl)
        if (endpointError != null) {
            return WeatherResult(false, endpointError, provider = providerLabel)
        }
        val apiKey = secretStore.readSecret(SecretStore.SLOT_WEATHER_API_KEY).orEmpty()
        if (apiKey.isBlank()) {
            return WeatherResult(
                success = false,
                provider = providerLabel,
                message = "Weather API key is missing. Add your encrypted key in API Key Management."
            )
        }

        val cleanBase = baseUrl.trimEnd('/')
        val builder = "$cleanBase/weather".toHttpUrlOrNull()?.newBuilder()
            ?: return WeatherResult(false, "Invalid weather endpoint URL.", provider = providerLabel)
        if (lat != null && lon != null) {
            builder.addQueryParameter("lat", lat.toString())
            builder.addQueryParameter("lon", lon.toString())
        } else {
            builder.addQueryParameter("q", location)
        }
        builder.addQueryParameter("units", "metric")
        builder.addQueryParameter("appid", apiKey)

        return executeJsonGet(builder.build().toString(), providerLabel) { body ->
            val root = JsonParser.parseString(body).asJsonObject
            val main = root.getAsJsonObject("main")
                ?: return@executeJsonGet WeatherResult(false, "Weather provider returned no temperature data.", provider = providerLabel)
            val temp = main.get("temp")?.asDouble
                ?: return@executeJsonGet WeatherResult(false, "Weather provider returned no temperature value.", provider = providerLabel)
            val feelsLike = main.get("feels_like")?.asDouble
            val humidity = main.get("humidity")?.asInt
            val windSpeedMs = root.getAsJsonObject("wind")?.get("speed")?.asDouble
            val condition = root.getAsJsonArray("weather")
                ?.firstOrNull()?.asJsonObject?.get("description")?.asString
                ?.replaceFirstChar { it.uppercase() }
                .orEmpty()
            val city = root.get("name")?.asString?.ifBlank { null } ?: location.ifBlank { "current location" }
            val country = root.getAsJsonObject("sys")?.get("country")?.asString.orEmpty()
            val displayLocation = if (country.isNotBlank() && !city.contains(",")) "$city, $country" else city

            val details = buildList {
                add("${temp.roundToInt()}°C")
                if (condition.isNotBlank()) add(condition)
                feelsLike?.let { add("feels like ${it.roundToInt()}°C") }
                humidity?.let { add("humidity $it%") }
                windSpeedMs?.let { add("wind ${(it * 3.6).roundToInt()} km/h") }
            }.joinToString(", ")

            WeatherResult(
                success = true,
                provider = providerLabel,
                locationName = displayLocation,
                temperatureCelsius = temp,
                condition = condition,
                message = "Weather in $displayLocation: $details."
            )
        }
    }

    private inline fun executeJsonGet(
        url: String,
        providerLabel: String,
        onSuccess: (String) -> WeatherResult
    ): WeatherResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = when (response.code) {
                        401, 403 -> "Weather API authentication failed (HTTP ${response.code}). Check your Weather API key."
                        404 -> "Location not found by weather provider (HTTP 404)."
                        429 -> "Weather API rate limit exceeded (HTTP 429). Try again later."
                        in 500..599 -> "Weather service is temporarily unavailable (HTTP ${response.code})."
                        else -> "Weather provider returned HTTP ${response.code}."
                    }
                    return WeatherResult(false, errorMsg, provider = providerLabel)
                }
                if (body.isBlank()) {
                    return WeatherResult(false, "Weather provider returned an empty response.", provider = providerLabel)
                }
                onSuccess(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            WeatherResult(false, "Weather request timed out. Please try again.", provider = providerLabel)
        } catch (e: IOException) {
            WeatherResult(false, "Network error while fetching weather: ${e.message ?: "connection failed"}", provider = providerLabel)
        } catch (_: Exception) {
            WeatherResult(false, "Received an invalid response from the weather provider.", provider = providerLabel)
        }
    }

    private fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> ""
    }

    private fun formatCoord(v: Double): String = "%.2f".format(v)
}
