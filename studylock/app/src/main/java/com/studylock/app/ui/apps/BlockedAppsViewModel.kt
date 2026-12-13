package com.studylock.app.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studylock.app.apps.InstalledApp
import com.studylock.app.apps.InstalledAppsProvider
import com.studylock.app.blocking.LockStateHolder
import com.studylock.app.data.repo.BlockedAppRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppRow(val app: InstalledApp, val blocked: Boolean)

data class BlockedAppsState(
    val loading: Boolean = true,
    val rows: List<AppRow> = emptyList(),
    val query: String = "",
    /** While locked, apps can be added but not removed: otherwise unblocking is one tap away. */
    val locked: Boolean = false,
)

class BlockedAppsViewModel(
    private val provider: InstalledAppsProvider,
    private val repo: BlockedAppRepository,
    lockState: LockStateHolder,
) : ViewModel() {

    private val installed = MutableStateFlow<List<InstalledApp>?>(null)
    private val query = MutableStateFlow("")

    val state: StateFlow<BlockedAppsState> = combine(
        installed, repo.observeBlockedApps().map { list -> list.mapTo(HashSet()) { it.packageName } }, query, lockState.snapshot,
    ) { apps, blocked, q, snap ->
        BlockedAppsState(
            loading = apps == null,
            rows = apps.orEmpty()
                .filter { q.isBlank() || it.label.contains(q, ignoreCase = true) }
                .map { AppRow(it, it.packageName in blocked) },
            query = q,
            locked = snap.isLocked,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BlockedAppsState())

    init {
        viewModelScope.launch { installed.value = provider.launchableApps() }
    }

    fun setQuery(q: String) { query.value = q }

    fun toggle(row: AppRow) {
        if (row.blocked && state.value.locked) return
        viewModelScope.launch { repo.setBlocked(row.app.packageName, row.app.label, !row.blocked) }
    }

    fun blockSuggested() {
        viewModelScope.launch {
            state.value.rows.filter { it.app.suggested && !it.blocked }
                .forEach { repo.setBlocked(it.app.packageName, it.app.label, true) }
        }
    }
}
