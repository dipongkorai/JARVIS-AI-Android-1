package com.jarvisai.assistant.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisai.assistant.database.SkillDao
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerEvent
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.domain.activity.LedgerSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Local Activity Timeline state.
 *
 * Reads real persisted action-ledger events and existing Room Skill audit
 * rows. Skill rows are projected read-only (no duplicate writes). Clearing
 * history deletes only the local ledger file, never Room data.
 */
class ActivityTimelineViewModel(
    private val ledger: ActionLedger,
    private val skillDao: SkillDao
) : ViewModel() {

    private val _filter = MutableStateFlow(LedgerFilter.ALL)
    val filter: StateFlow<LedgerFilter> = _filter.asStateFlow()

    private val _allEvents = MutableStateFlow<List<LedgerEvent>>(emptyList())
    val allEvents: StateFlow<List<LedgerEvent>> = _allEvents.asStateFlow()

    private val _events = MutableStateFlow<List<LedgerEvent>>(emptyList())
    val events: StateFlow<List<LedgerEvent>> = _events.asStateFlow()

    private val _summary = MutableStateFlow(ActionLedgerPolicy.summarize(emptyList()))
    val summary: StateFlow<LedgerSummary> = _summary.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _confirmClearVisible = MutableStateFlow(false)
    val confirmClearVisible: StateFlow<Boolean> = _confirmClearVisible.asStateFlow()

    private val _skillEvents = MutableStateFlow<List<LedgerEvent>>(emptyList())
    private var clearing = false

    init {
        viewModelScope.launch {
            ledger.events.collect { local ->
                recompute(local, _skillEvents.value)
            }
        }
        refreshSkillActivity()
    }

    fun setFilter(filter: LedgerFilter) {
        _filter.value = filter
        recompute(ledger.events.value, _skillEvents.value)
    }

    fun refreshSkillActivity() {
        viewModelScope.launch {
            val rows = runCatching { skillDao.recentExecutions(SKILL_ROW_LIMIT) }
                .getOrDefault(emptyList())
            _skillEvents.value = rows.map { row ->
                ActionLedgerPolicy.eventForSkill(
                    rowId = row.id,
                    skillId = row.skillId,
                    outcome = row.outcome,
                    createdAt = row.createdAt
                )
            }
            recompute(ledger.events.value, _skillEvents.value)
        }
    }

    fun requestClearHistory() {
        _confirmClearVisible.value = true
    }

    fun dismissClearHistory() {
        _confirmClearVisible.value = false
    }

    fun confirmClearHistory() {
        if (clearing) return
        clearing = true
        viewModelScope.launch {
            val cleared = runCatching { ledger.clear() }.getOrDefault(false)
            _confirmClearVisible.value = false
            _message.value = if (cleared) {
                "Action ledger cleared. Skill audit history and other data were kept."
            } else {
                "Could not clear the action ledger."
            }
            clearing = false
            refreshSkillActivity()
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    /** Complete, privacy-safe JSON snapshot of the current timeline. */
    fun exportJson(): String = ActionLedgerJson.export(
        events = ActionLedgerPolicy.sortNewestFirst(ledger.events.value + _skillEvents.value),
        exportedAtMillis = System.currentTimeMillis()
    )

    private fun recompute(local: List<LedgerEvent>, skills: List<LedgerEvent>) {
        val merged = ActionLedgerPolicy.sortNewestFirst(local + skills)
        _allEvents.value = merged
        _summary.value = ActionLedgerPolicy.summarize(merged)
        _events.value = ActionLedgerPolicy.filterEvents(merged, _filter.value)
    }

    private companion object {
        const val SKILL_ROW_LIMIT = 200
    }
}
