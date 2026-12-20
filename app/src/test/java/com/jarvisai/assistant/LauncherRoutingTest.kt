package com.jarvisai.assistant

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.ui.components.LauncherIconsByRoute
import com.jarvisai.assistant.ui.components.jarvisLauncherTileSpecs
import com.jarvisai.assistant.ui.components.launcherIconFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherRoutingTest {

    @Test
    fun launcherTilesHaveUniqueRoutesAndLabels() {
        val tiles = jarvisLauncherTileSpecs()
        assertTrue(tiles.isNotEmpty())
        assertEquals(
            "Duplicate routes crash the keyed launcher list",
            tiles.size,
            tiles.map { it.route }.distinct().size
        )
        assertEquals(tiles.size, tiles.map { it.title }.distinct().size)
        tiles.forEach { tile ->
            assertTrue(tile.route.isNotBlank())
            assertTrue(tile.title.isNotBlank())
            assertTrue(tile.subtitle.isNotBlank())
        }
    }

    @Test
    fun allRouteConstantsAreUnique() {
        val routes = JarvisRoutes::class.java.declaredFields
            .filter { it.type == String::class.java }
            .map { it.get(null) as String }
        assertTrue(routes.isNotEmpty())
        assertEquals("Duplicate route constants break navigation", routes.size, routes.distinct().size)
        routes.forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun everyLauncherTileHasAnExplicitIcon() {
        jarvisLauncherTileSpecs().forEach { tile ->
            assertTrue(
                "Launcher tile ${tile.title} (${tile.route}) has no icon; getValue would crash the screen",
                tile.route in LauncherIconsByRoute
            )
        }
    }

    @Test
    fun unknownRouteFallsBackInsteadOfThrowing() {
        assertEquals(Icons.Default.Apps, launcherIconFor("not_a_real_route"))
    }

    @Test
    fun everyLauncherRouteIsADeclaredRouteConstant() {
        val declared = JarvisRoutes::class.java.declaredFields
            .filter { it.type == String::class.java }
            .map { it.get(null) as String }
            .toSet()
        jarvisLauncherTileSpecs().forEach { tile ->
            assertTrue("Launcher route ${tile.route} is not a JarvisRoutes constant", tile.route in declared)
        }
    }
}
