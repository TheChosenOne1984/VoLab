package de.volab.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.HiltAndroidApp
import de.volab.app.data.repo.CacheCleanup
import de.volab.app.data.repo.ReviewRepository
import de.volab.app.data.secure.PinManager
import de.volab.app.domain.sync.SyncScheduler
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltAndroidApp
class VoLabApp : Application() {
    @Inject lateinit var pinManager: PinManager

    @Inject lateinit var sync: SyncScheduler

    @Inject lateinit var reviews: ReviewRepository

    private var backgroundSince = 0L

    override fun onCreate() {
        super.onCreate()
        // Rounds left before the end in an earlier run of the app count for nothing: remove them (audit L21).
        ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
            reviews.purgeUnfinishedSessions(System.currentTimeMillis() - UNFINISHED_AFTER_MS)
            // Shared pictures from earlier runs (audit L10).
            runCatching { CacheCleanup.removeOld(cacheDir, System.currentTimeMillis()) }
        }
        // Lock the parent area when the app was in the background for a while. A short grace
        // period keeps it unlocked while the system file picker (export/import) is open.
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    backgroundSince = System.currentTimeMillis()
                    // Hand over what was learned before the app may be closed (learners with sync only).
                    if (Features.SYNC) sync.requestAll()
                }

                override fun onStart(owner: LifecycleOwner) {
                    if (backgroundSince > 0 && System.currentTimeMillis() - backgroundSince > LOCK_AFTER_MS) pinManager.lock()
                    backgroundSince = 0
                }
            },
        )
    }

    private companion object {
        const val LOCK_AFTER_MS = 60_000L

        /** No round runs this long; younger unfinished rounds may still be on screen. */
        const val UNFINISHED_AFTER_MS = 6 * 60 * 60_000L
    }
}
