package com.jarvisai.assistant

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fast navigation/UI wiring guards for the S11 Activity Timeline. Runtime state
 * and privacy behavior are covered by ActivityTimelineViewModelRuntimeTest and
 * the ledger tests; these checks prevent the route, launcher tile/icon and
 * Home entry points from silently drifting apart.
 */
class ActivityTimelineWiringTest {

    private val main: String by lazy {
        File("src/main/java/com/jarvisai/assistant/presentation/MainActivity.kt").readText()
    }
    private val coreScreens: String by lazy {
        File("src/main/java/com/jarvisai/assistant/ui/screens/CoreScreens.kt").readText()
    }
    private val components: String by lazy {
        File("src/main/java/com/jarvisai/assistant/ui/components/JarvisComponents.kt").readText()
    }
    private val timelineScreen: String by lazy {
        File("src/main/java/com/jarvisai/assistant/ui/screens/ActivityTimelineScreen.kt").readText()
    }
    private val launcherIcons: String by lazy {
        File("src/main/java/com/jarvisai/assistant/ui/components/LauncherIcons.kt").readText()
    }

    @Test
    fun launcherTileAndIconMapBothCoverActivityTimeline() {
        assertTrue(
            "Launcher tile spec must include Activity Timeline",
            components.contains(
                "LauncherTileSpec(\"Activity Timeline\", \"Local action, confirmation & Skill audit\", JarvisRoutes.ACTIVITY_TIMELINE"
            )
        )
        assertTrue(
            "Module Launcher icon map must cover the new route to avoid a missing-icon crash",
            launcherIcons.contains("JarvisRoutes.ACTIVITY_TIMELINE to Icons.Default.History")
        )
    }

    @Test
    fun navHostAndHomeDashboardWireActivityTimelineViewModel() {
        assertTrue(main.contains("val activityVm: ActivityTimelineViewModel = koinViewModel()"))
        assertTrue(main.contains("activityViewModel = activityVm"))
        assertTrue(main.contains("composable(JarvisRoutes.ACTIVITY_TIMELINE)"))
        assertTrue(main.contains("ActivityTimelineScreen("))
        assertTrue(
            "Home Recent Activity must link to the timeline",
            coreScreens.contains("onNavigate(JarvisRoutes.ACTIVITY_TIMELINE)")
        )
        assertTrue(coreScreens.contains("HomeDashboardScreen("))
        assertTrue(coreScreens.contains("activityViewModel: ActivityTimelineViewModel"))
    }

    @Test
    fun timelineScreenExposesFiltersExportAndConfirmedClearControls() {
        listOf(
            "viewModel.setFilter(LedgerFilter.ALL)",
            "viewModel.setFilter(LedgerFilter.ACTIONS)",
            "viewModel.setFilter(LedgerFilter.CONFIRMATIONS)",
            "viewModel.setFilter(LedgerFilter.SKILLS)",
            "viewModel.exportJson()",
            "Intent(Intent.ACTION_SEND)",
            "viewModel.requestClearHistory()",
            "AlertDialog(",
            "viewModel.confirmClearHistory()",
            "viewModel.dismissClearHistory()"
        ).forEach { expected ->
            assertTrue("ActivityTimelineScreen missing: $expected", timelineScreen.contains(expected))
        }
    }
}
