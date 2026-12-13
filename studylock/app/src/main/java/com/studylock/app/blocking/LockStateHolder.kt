package com.studylock.app.blocking

import android.content.Context
import com.studylock.app.data.repo.BlockedAppRepository
import com.studylock.app.data.repo.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Single source of truth for "is the lock on, and for which apps".
 *
 * Fed by Room flows, so it updates the moment a proof is accepted or a task is added.
 * The latest snapshot is also cached in SharedPreferences: when Android restarts the process
 * for the accessibility service, the cached value is enforced immediately, before Room has
 * delivered its first result.
 */
class LockStateHolder(
    context: Context,
    tasks: TaskRepository,
    blockedApps: BlockedAppRepository,
    scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("lock_cache", Context.MODE_PRIVATE)
    private val _snapshot = MutableStateFlow(readCache())
    val snapshot: StateFlow<LockSnapshot> = _snapshot.asStateFlow()

    init {
        scope.launch {
            combine(tasks.observeOutstandingCount(), blockedApps.observeBlockedApps()) { count, apps ->
                LockSnapshot(count, apps.mapTo(HashSet()) { it.packageName })
            }.distinctUntilChanged().collect { snap ->
                _snapshot.value = snap
                writeCache(snap)
            }
        }
    }

    private fun readCache(): LockSnapshot = LockSnapshot(
        outstandingTasks = prefs.getInt(KEY_COUNT, 0),
        blockedPackages = prefs.getStringSet(KEY_PACKAGES, emptySet())!!.toSet(),
    )

    private fun writeCache(s: LockSnapshot) {
        prefs.edit().putInt(KEY_COUNT, s.outstandingTasks).putStringSet(KEY_PACKAGES, s.blockedPackages).apply()
    }

    private companion object {
        const val KEY_COUNT = "outstanding"
        const val KEY_PACKAGES = "packages"
    }
}
