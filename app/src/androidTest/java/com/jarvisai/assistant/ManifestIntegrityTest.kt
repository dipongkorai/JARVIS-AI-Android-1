package com.jarvisai.assistant

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jarvisai.assistant.services.BootRecoveryReceiver
import com.jarvisai.assistant.services.FloatingOrbService
import com.jarvisai.assistant.services.VoiceWakeWordService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManifestIntegrityTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun foregroundServicesAreDeclaredWithTheRightTypes() {
        val pm = context.packageManager
        val voice = pm.getServiceInfo(ComponentName(context, VoiceWakeWordService::class.java), 0)
        val orb = pm.getServiceInfo(ComponentName(context, FloatingOrbService::class.java), 0)
        assertNotNull(voice)
        assertNotNull(orb)
        assertFalse(voice.exported)
        assertFalse(orb.exported)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertTrue(
                voice.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE != 0
            )
        }
    }

    @Test
    fun requiredPermissionsAreRequested() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions.orEmpty().toSet()
        assertTrue(permissions.contains(Manifest.permission.RECORD_AUDIO))
        assertTrue(permissions.contains(Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(permissions.contains(Manifest.permission.SYSTEM_ALERT_WINDOW))
        assertTrue(permissions.contains(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue(permissions.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED))
    }

    @Test
    fun bootReceiverIsNotExported() {
        val info = context.packageManager.getReceiverInfo(
            ComponentName(context, BootRecoveryReceiver::class.java), 0
        )
        assertFalse(info.exported)
    }
}
