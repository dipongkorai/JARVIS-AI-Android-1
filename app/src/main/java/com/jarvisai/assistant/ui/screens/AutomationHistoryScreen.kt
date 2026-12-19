package com.jarvisai.assistant.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.presentation.ActivityTimelineViewModel

/**
 * S15.8: Automation History view backed by the existing real Action Ledger / audit records.
 * No duplicate audit engine; reuses ActivityTimelineViewModel and defaults to action records.
 */
@Composable
fun AutomationHistoryScreen(
    viewModel: ActivityTimelineViewModel,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) {
        viewModel.setFilter(LedgerFilter.ACTIONS)
        viewModel.refreshSkillActivity()
    }
    ActivityTimelineScreen(
        viewModel = viewModel,
        onBack = onBack,
        title = "Automation History",
        subtitle = "Real action/confirmation audit records · on-device only"
    )
}
