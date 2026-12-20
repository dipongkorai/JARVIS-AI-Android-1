package com.jarvisai.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.jarvisai.assistant.permissions.PermissionAccessType
import com.jarvisai.assistant.permissions.PermissionCenterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PermissionCenterCatalogTest {

    private val entries = PermissionCenterCatalog.entries(
        ApplicationProvider.getApplicationContext<Context>()
    )

    @Test
    fun coversAllFourteenCategoriesExactlyOnce() {
        assertEquals(14, entries.size)
        assertEquals(14, entries.map { it.category.substringBefore('.') }.distinct().size)
        (1..14).forEach { index ->
            assertTrue(
                "Missing category $index",
                entries.any { it.category.startsWith("$index.") }
            )
        }
    }

    @Test
    fun everyEntryHasUserFacingExplanationAndAction() {
        entries.forEach { entry ->
            assertTrue(entry.title.isNotBlank())
            assertTrue(entry.why.isNotBlank())
            assertTrue(entry.feature.isNotBlank())
            assertTrue(entry.permission.isNotBlank())
            assertTrue(entry.actionLabel.isNotBlank())
        }
    }

    @Test
    fun runtimeEntriesListThePermissionsTheyRequest() {
        entries.filter { it.accessType == PermissionAccessType.RUNTIME && it.title != "Background voice service" }
            .filter { it.category.startsWith("1.") || it.category.startsWith("3.") || it.category.startsWith("11.") || it.category.startsWith("14.") }
            .forEach { entry ->
                assertTrue("Runtime entry ${entry.category} must request a permission", entry.runtimePermissions.isNotEmpty())
            }
    }

    @Test
    fun cameraStatusIsNotClaimedGrantedWhenPermissionIsDenied() {
        val camera = entries.first { it.category.startsWith("3.") }
        assertTrue(camera.why.contains("Camera", ignoreCase = true))
        // Robolectric denies runtime permissions by default: the catalog must not lie.
        assertTrue(camera.state.name != "GRANTED")
    }
}
