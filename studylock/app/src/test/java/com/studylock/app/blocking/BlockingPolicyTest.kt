package com.studylock.app.blocking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockingPolicyTest {
    private val own = "com.studylock.app"
    private val yt = "com.google.android.youtube"
    private val locked = LockSnapshot(outstandingTasks = 2, blockedPackages = setOf(yt, "com.instagram.android"))

    @Test fun blocksSelectedAppWhileTasksOutstanding() {
        assertTrue(BlockingPolicy.shouldBlock(yt, locked, own))
    }

    @Test fun doesNotBlockUnselectedApp() {
        assertFalse(BlockingPolicy.shouldBlock("com.android.chrome", locked, own))
    }

    @Test fun unlocksWhenNoTasksOutstanding() {
        assertFalse(BlockingPolicy.shouldBlock(yt, locked.copy(outstandingTasks = 0), own))
    }

    @Test fun neverBlocksItselfOrSystemEvenIfSelected() {
        val snap = locked.copy(blockedPackages = setOf(own, "com.android.systemui", "com.android.settings", "com.android.dialer"))
        listOf(own, "com.android.systemui", "com.android.settings", "com.android.dialer").forEach {
            assertFalse(it, BlockingPolicy.shouldBlock(it, snap, own))
        }
    }

    @Test fun nullOrEmptyPackageIsIgnored() {
        assertFalse(BlockingPolicy.shouldBlock(null, locked, own))
        assertFalse(BlockingPolicy.shouldBlock("", locked, own))
    }

    @Test fun lockedRequiresBothTasksAndApps() {
        assertFalse(LockSnapshot(3, emptySet()).isLocked)
        assertFalse(LockSnapshot(0, setOf(yt)).isLocked)
        assertTrue(LockSnapshot(1, setOf(yt)).isLocked)
    }

    @Test fun launcherIsNotSelectable() {
        assertFalse(BlockingPolicy.isSelectable("com.google.android.apps.nexuslauncher", own, setOf("com.google.android.apps.nexuslauncher")))
        assertTrue(BlockingPolicy.isSelectable(yt, own, emptySet()))
    }
}
