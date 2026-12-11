package com.raulshma.jellyplay.core.data.di

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.raulshma.jellyplay.core.data.worker.AutoDownloadWorker
import com.raulshma.jellyplay.core.data.worker.DownloadWorker
import com.raulshma.jellyplay.core.data.worker.PlaybackOutboxDrainer
import com.raulshma.jellyplay.core.data.worker.PlaybackOutboxDrainerImpl
import com.raulshma.jellyplay.core.data.worker.PlaybackSyncWorker
import com.raulshma.jellyplay.core.data.worker.SettingsSyncWorker
import com.raulshma.jellyplay.core.data.worker.StaleMediaScanWorker
import com.raulshma.jellyplay.core.data.worker.TvWatchNextWorker
import com.raulshma.jellyplay.core.data.worker.UserDataSyncScheduler
import com.raulshma.jellyplay.core.data.worker.UserDataSyncWorker
import com.raulshma.jellyplay.core.data.worker.WatchedMediaScanWorker

/**
 * the seven legacy :core:data workers lost their HiltWorker
 * annotations (Koin owns their deps via [androidCoreDataModule]); this
 * factory constructs them for WorkManager instead of HiltWorkerFactory.
 * Registered in the app's DelegatingWorkerFactory chain in a
 * DelegatingWorkerFactory — the first factory that recognizes the class
 * name wins, unknown names fall through to the next delegate.
 */
class CoreDataWorkerFactory : WorkerFactory() {

    override fun createWorker(
        context: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        // Normalize to the simple name — the marshalled class name is the
        // FQN, but comparing the tail keeps this robust to proguard-prefixed
        // names in release builds.
        val simpleName = workerClassName.substringAfterLast('.')
        return when (simpleName) {
            AutoDownloadWorker::class.simpleName -> AutoDownloadWorker(
                context, workerParameters,
                episodeCatalogue = koin().get(),
                downloadRepository = koin().get(),
                policyStore = koin().get(),
                downloadIntake = koin().get(),
                downloadsStore = koin().get(),
                serverIdentityStore = koin().get(),
                suggestionNotifier = koin().get(),
                arrAutoArmSync = koin().get(),
            )
            UserDataSyncWorker::class.simpleName -> UserDataSyncWorker(
                context, workerParameters,
                homeFeed = koin().get(),
                cacheInvalidator = koin().get(),
                playbackStore = koin().get(),
                serverIdentityStore = koin().get(),
            )
            StaleMediaScanWorker::class.simpleName -> StaleMediaScanWorker(
                context, workerParameters,
                apiClient = koin().get(),
                scanStateDao = koin().get(),
            )
            WatchedMediaScanWorker::class.simpleName -> WatchedMediaScanWorker(
                context, workerParameters,
                authApiClient = koin().get(),
                mediaInfoApiClient = koin().get(),
                scanStateDao = koin().get(),
            )
            TvWatchNextWorker::class.simpleName -> TvWatchNextWorker(
                context, workerParameters,
                homeFeed = koin().get(),
                imageUrlProvider = koin().get(),
                playbackStore = koin().get(),
                timeSource = koin().get(),
            )
            PlaybackSyncWorker::class.simpleName -> PlaybackSyncWorker(
                context, workerParameters,
                // The drainer's notifier is worker-instance-scoped (the worker
                // IS the notifier: setForeground lives on the running
                // CoroutineWorker), so the drainer is constructed per worker
                // over the singleton repositories instead of being a Koin
                // single (desktop binds its own plain single).
                createDrainer = { notifier ->
                    PlaybackOutboxDrainerImpl(
                        outbox = koin().get(),
                        outboxIntentReads = koin().get(),
                        outboxAttemptWrites = koin().get(),
                        outboxReplay = koin().get<com.raulshma.jellyplay.core.data.worker.PlaybackOutboxReplay>(),
                        offlineModeManager = koin().get(),
                        playedStateSync = koin().get(),
                        offlineRepository = koin().get(),
                        offlineWatchedReads = koin().get(),
                        userDataWrites = koin().get(),
                        userDataAnnouncer = koin().get(),
                        cacheInvalidator = koin().get(),
                        userDataSyncTrigger = PlaybackOutboxDrainer.UserDataSyncTrigger {
                            koin().get<UserDataSyncScheduler>().enqueueNow()
                        },
                        notifier = notifier,
                    )
                },
            )
            DownloadWorker::class.simpleName -> DownloadWorker(
                context, workerParameters,
                dao = koin().get(),
                userDao = koin().get(),
                downloadsStore = koin().get(),
                serverIdentityStore = koin().get(),
                tokenCipher = koin().get(),
                concurrencyLimiter = koin().get(),
                transferClient = koin().get(),
            )
            SettingsSyncWorker::class.simpleName -> SettingsSyncWorker(
                context, workerParameters,
                syncRepository = koin().get(),
            )
            else -> null
        }
    }
}
