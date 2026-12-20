package com.jarvisai.assistant

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.automation.AndroidLocationProvider
import com.jarvisai.assistant.automation.LocationResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AndroidLocationProviderTest {

    private lateinit var context: Context
    private lateinit var manager: LocationManager
    private lateinit var provider: AndroidLocationProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        provider = AndroidLocationProvider(context)
    }

    @Test
    fun missingPermissionIsReportedWithoutCoordinates() = runBlocking {
        Shadows.shadowOf(context as Application)
            .denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

        assertEquals(LocationResult.PermissionMissing, provider.getCurrentLocation(timeoutMillis = 100))
    }

    @Test
    fun disabledLocationServicesAreReported() = runBlocking {
        Shadows.shadowOf(context as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val shadow = Shadows.shadowOf(manager)
        shadow.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, false)

        assertEquals(LocationResult.ServicesDisabled, provider.getCurrentLocation(timeoutMillis = 100))
    }

    @Test
    fun recentLastKnownFixIsReturnedAsSuccess() = runBlocking {
        Shadows.shadowOf(context as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val shadow = Shadows.shadowOf(manager)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadow.setLastKnownLocation(
            LocationManager.NETWORK_PROVIDER,
            Location(LocationManager.NETWORK_PROVIDER).apply {
                latitude = 23.8103
                longitude = 90.4125
                time = System.currentTimeMillis()
            }
        )

        val result = provider.getCurrentLocation(timeoutMillis = 100)

        assertTrue(result is LocationResult.Success)
        val success = result as LocationResult.Success
        assertEquals(23.8103, success.latitude, 0.0001)
        assertEquals(90.4125, success.longitude, 0.0001)
        assertEquals(LocationManager.NETWORK_PROVIDER, success.provider)
    }

    @Test
    fun staleFixWithoutFreshLocationTimesOutHonestly() = runBlocking {
        Shadows.shadowOf(context as Application).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val shadow = Shadows.shadowOf(manager)
        shadow.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        shadow.setLastKnownLocation(
            LocationManager.NETWORK_PROVIDER,
            Location(LocationManager.NETWORK_PROVIDER).apply {
                latitude = 1.0
                longitude = 2.0
                time = System.currentTimeMillis() - 60 * 60 * 1000L // one hour old
            }
        )

        val result = provider.getCurrentLocation(timeoutMillis = 100)

        assertTrue(result is LocationResult.Unavailable)
    }
}
