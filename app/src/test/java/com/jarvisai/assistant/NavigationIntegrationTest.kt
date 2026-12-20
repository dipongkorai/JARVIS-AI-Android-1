package com.jarvisai.assistant

import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.ui.components.jarvisCoreModuleSpecs
import com.jarvisai.assistant.ui.components.jarvisLauncherTileSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationIntegrationTest {

    private val allRoutes = setOf(
        JarvisRoutes.SPLASH,
        JarvisRoutes.ONBOARDING,
        JarvisRoutes.HOME,
        JarvisRoutes.SKILLS_CENTER,
        JarvisRoutes.ACTIVITY_TIMELINE,
        JarvisRoutes.MODULE_LAUNCHER,
        JarvisRoutes.CHAT,
        JarvisRoutes.VOICE_ASSISTANT,
        JarvisRoutes.HOLOGRAPHIC_ORB,
        JarvisRoutes.PROVIDER_SETTINGS,
        JarvisRoutes.API_KEY_MANAGEMENT,
        JarvisRoutes.ELEVENLABS_SETTINGS,
        JarvisRoutes.VOICE_PROFILE_MANAGER,
        JarvisRoutes.LANGUAGE_SETTINGS,
        JarvisRoutes.PERSONALIZATION,
        JarvisRoutes.PHONE_AUTOMATION,
        JarvisRoutes.PERMISSION_DASHBOARD,
        JarvisRoutes.SERVICE_DIAGNOSTICS,
        JarvisRoutes.QUICK_ACTIONS,
        JarvisRoutes.NOTES_REMINDERS,
        JarvisRoutes.CONVERSATION_HISTORY,
        JarvisRoutes.USER_MEMORY,
        JarvisRoutes.PRIVACY_CENTER,
        JarvisRoutes.OCR_QR_TOOLS,
        JarvisRoutes.VISION_CAMERA,
        JarvisRoutes.WEB_RESEARCH,
        JarvisRoutes.AUTOMATION_HISTORY,
        JarvisRoutes.PHONE_CONTROL_CENTER,
        JarvisRoutes.ACCESSIBILITY_CONTROL,
        JarvisRoutes.SCREEN_VISION,
        JarvisRoutes.ABOUT
    )

    @Test
    fun launcherTiles_useRealUniqueRoutes() {
        val specs = jarvisLauncherTileSpecs()
        val routes = specs.map { it.route }
        assertEquals("Launcher routes must be unique", routes.size, routes.toSet().size)
        assertTrue("All launcher routes must exist in JarvisRoutes", routes.all { it in allRoutes })
        assertTrue(routes.contains(JarvisRoutes.SKILLS_CENTER))
        assertTrue(routes.contains(JarvisRoutes.PRIVACY_CENTER))
        assertTrue(routes.contains(JarvisRoutes.PERMISSION_DASHBOARD))
        assertTrue(routes.contains(JarvisRoutes.SERVICE_DIAGNOSTICS))
        assertTrue(routes.contains(JarvisRoutes.VISION_CAMERA))
        assertTrue(routes.contains(JarvisRoutes.PHONE_AUTOMATION))
        assertTrue(routes.contains(JarvisRoutes.PHONE_CONTROL_CENTER))
        assertTrue(routes.contains(JarvisRoutes.AUTOMATION_HISTORY))
    }

    @Test
    fun coreModules_useRealUniqueRoutes() {
        val specs = jarvisCoreModuleSpecs()
        val routes = specs.map { it.route }
        assertEquals(4, specs.size)
        assertEquals(routes.size, routes.toSet().size)
        assertTrue(routes.all { it in allRoutes })
        assertTrue(routes.contains(JarvisRoutes.CHAT))
        assertTrue(routes.contains(JarvisRoutes.USER_MEMORY))
        assertTrue(routes.contains(JarvisRoutes.PROVIDER_SETTINGS))
        assertTrue(routes.contains(JarvisRoutes.PERSONALIZATION))
    }
}
