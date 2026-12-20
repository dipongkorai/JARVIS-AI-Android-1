package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.jarvisai.assistant.automation.ConfigurableWeatherProvider
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.WeatherProviderMode
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.security.SecretStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ConfigurableWeatherProviderTest {

    private lateinit var server: MockWebServer
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var secretStore: SecretStore
    private lateinit var provider: ConfigurableWeatherProvider

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()
        settingsStore = AppSettingsStore(context)
        secretStore = mockk(relaxed = true)
        val network = mockk<NetworkAvailability>()
        every { network.hasValidatedInternet() } returns true
        val base = server.url("/v1").toString().trimEnd('/')
        provider = ConfigurableWeatherProvider(
            okHttpClient = OkHttpClient(),
            gson = Gson(),
            settingsStore = settingsStore,
            secretStore = secretStore,
            networkAvailability = network,
            openMeteoGeoBaseUrl = base,
            openMeteoForecastBaseUrl = base,
            openWeatherBaseUrl = server.url("/data/2.5").toString().trimEnd('/')
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun openMeteoSuccessReturnsRealParsedWeather() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.OPEN_METEO)
        server.enqueue(MockResponse().setBody("""{"results":[{"latitude":23.8,"longitude":90.4,"name":"Dhaka","country":"Bangladesh"}]}"""))
        server.enqueue(MockResponse().setBody("""{"current":{"temperature_2m":31.5,"relative_humidity_2m":60,"apparent_temperature":36.0,"weather_code":1,"wind_speed_10m":10.0}}"""))

        val result = provider.getWeather("Dhaka")

        assertTrue(result.message, result.success)
        assertEquals("open_meteo", result.provider)
        assertEquals("Dhaka, Bangladesh", result.locationName)
        assertEquals(31.5, result.temperatureCelsius!!, 0.001)
        assertTrue(result.message.contains("32°C"))
        val geo = server.takeRequest()
        assertEquals("/v1/search", geo.path!!.substringBefore('?'))
        val forecast = server.takeRequest()
        assertEquals("/v1/forecast", forecast.path!!.substringBefore('?'))
    }

    @Test
    fun openMeteoUnknownLocationIsReportedHonestly() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.OPEN_METEO)
        server.enqueue(MockResponse().setBody("""{"results":[]}"""))

        val result = provider.getWeather("Nowhereville")

        assertFalse(result.success)
        assertTrue(result.message.contains("not found", ignoreCase = true))
    }

    @Test
    fun providerHttpErrorIsReportedWithoutFabricatedData() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.OPEN_METEO)
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val result = provider.getWeather("Dhaka")

        assertFalse(result.success)
        assertTrue(result.message.contains("temporarily unavailable", ignoreCase = true))
        assertEquals(null, result.temperatureCelsius)
    }

    @Test
    fun openWeatherMissingKeyDoesNotCallNetwork() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.OPENWEATHERMAP)
        every { secretStore.readSecret(SecretStore.SLOT_WEATHER_API_KEY) } returns null

        val result = provider.getWeather("Dhaka")

        assertFalse(result.success)
        assertTrue(result.message.contains("API key", ignoreCase = true))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun openWeatherSuccessParsesTemperatureAndCondition() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.OPENWEATHERMAP)
        every { secretStore.readSecret(SecretStore.SLOT_WEATHER_API_KEY) } returns "test-key"
        server.enqueue(
            MockResponse().setBody(
                """{"main":{"temp":29.0,"feels_like":33.0,"humidity":70},"wind":{"speed":5.0},"weather":[{"description":"clear sky"}],"name":"Dhaka","sys":{"country":"BD"}}"""
            )
        )

        val result = provider.getWeather("Dhaka")

        assertTrue(result.message, result.success)
        assertEquals("openweathermap", result.provider)
        assertTrue(result.message.contains("29°C"))
        assertTrue(result.message.contains("Dhaka, BD"))
        val request = server.takeRequest()
        assertTrue(request.path!!.contains("appid=test-key"))
    }

    @Test
    fun unconfiguredModeNeverReturnsFakeWeather() = runBlocking {
        settingsStore.setWeatherProviderMode(WeatherProviderMode.UNCONFIGURED)

        val result = provider.getWeather("Dhaka")

        assertFalse(result.success)
        assertTrue(result.message.contains("not configured", ignoreCase = true))
        assertEquals(null, result.temperatureCelsius)
        assertEquals(0, server.requestCount)
    }
}
