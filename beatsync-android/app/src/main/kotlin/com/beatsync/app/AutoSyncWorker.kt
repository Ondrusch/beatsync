package com.beatsync.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.beatsync.app.data.BeatSyncEngine
import com.beatsync.app.data.StorageRepo
import com.beatsync.app.data.TrackStatus
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.TimeUnit

/**
 * Worker periódico que sincroniza automaticamente todas as playlists salvas na aba Sync
 * apenas quando o celular está conectado ao Wi-Fi, baixando somente faixas novas.
 */
class AutoSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val repo = StorageRepo(applicationContext)
        val settings = repo.loadSettings()
        if (!settings.autoSyncEnabled) return Result.success()

        val playlists = repo.loadSavedPlaylists()
        if (playlists.isEmpty()) return Result.success()

        runCatching {
            YoutubeDL.getInstance().init(applicationContext)
            FFmpeg.getInstance().init(applicationContext)
        }

        val engine = BeatSyncEngine(applicationContext)
        var totalNewDownloaded = 0
        var totalErrors = 0
        val updatedPlaylistNames = mutableListOf<String>()

        for (pl in playlists) {
            runCatching {
                val (plTitle, tracks) = engine.search(pl.url, settings)
                val newTracks = tracks.filter { it.status != TrackStatus.EXISTS && it.status != TrackStatus.SAVED }
                if (newTracks.isNotEmpty()) {
                    var plOk = 0
                    for (tr in newTracks) {
                        runCatching {
                            engine.downloadTrack(
                                track = tr,
                                settings = settings,
                                processId = "autosync_${tr.id}_${System.currentTimeMillis()}",
                                onProgress = { _, _ -> },
                            )
                            plOk++
                            totalNewDownloaded++
                        }.onFailure {
                            totalErrors++
                        }
                    }
                    if (plOk > 0) updatedPlaylistNames.add(plTitle)
                }
                repo.updateSavedPlaylistTimestamp(pl.url, tracks.size)
            }
        }

        if (totalNewDownloaded > 0) {
            val summary = if (updatedPlaylistNames.size == 1) {
                "$totalNewDownloaded música(s) nova(s) em ${updatedPlaylistNames.first()}"
            } else {
                "$totalNewDownloaded música(s) nova(s) em ${updatedPlaylistNames.size} playlists"
            }
            DownloadForegroundService.notifyCompleted(
                applicationContext,
                "BeatSync Auto-Sync",
                summary + if (totalErrors > 0) " ($totalErrors falha(s))" else "",
            )
        }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "beatsync_periodic_auto_sync"

        fun schedule(context: Context, enabled: Boolean, intervalHours: Int) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED) // Sempre apenas no Wi-Fi
                .setRequiresBatteryNotLow(true)
                .build()

            val hours = intervalHours.coerceIn(12, 24).toLong()
            val req = PeriodicWorkRequestBuilder<AutoSyncWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }
    }
}
