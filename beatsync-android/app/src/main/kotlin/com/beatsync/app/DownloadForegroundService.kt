package com.beatsync.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.beatsync.app.data.AppSettings
import com.beatsync.app.data.BeatSyncEngine
import com.beatsync.app.data.StorageRepo
import com.beatsync.app.data.TrackItem
import com.beatsync.app.data.TrackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class DownloadBatchCallbacks(
    val onTrackUpdate: (trackId: String, status: TrackStatus, progress: Float, message: String, savedPath: String?, savedUri: String?) -> Unit,
    val onOverallUpdate: (progress: Float, banner: String) -> Unit,
    val onLiveLog: (String) -> Unit,
    val onErrorLog: (String) -> Unit,
    val onFinished: (okCount: Int, errCount: Int, cancelled: Boolean) -> Unit,
)

private data class PendingBatch(
    val targets: List<TrackItem>,
    val settings: AppSettings,
    val callbacks: DownloadBatchCallbacks,
)

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var engine: BeatSyncEngine
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private var batchJob: Job? = null
    private val activeProcessIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var cancelRequested = false

    override fun onCreate() {
        super.onCreate()
        engine = BeatSyncEngine(applicationContext)
        ensureChannels(this)
        acquireLocks()
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BeatSync::DownloadWakeLock").apply {
                setReferenceCounted(false)
            }
        }
        runCatching {
            if (wakeLock?.isHeld != true) wakeLock?.acquire(2 * 60 * 60 * 1000L)
        }

        if (wifiLock == null) {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = runCatching {
                    wm.createWifiLock(lockMode, "BeatSync::DownloadWifiLock").apply {
                        setReferenceCounted(false)
                    }
                }.getOrNull()
            }
        }
        runCatching {
            if (wifiLock?.isHeld != true) wifiLock?.acquire()
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cancelActiveBatch(notifyFinish = false)
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_DOWNLOAD -> {
                cancelActiveBatch(notifyFinish = true)
                onCancelCallback?.invoke()
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_START_BATCH -> {
                val batch = pendingBatch
                pendingBatch = null
                if (batch == null || batch.targets.isEmpty()) {
                    stopSelfCleanly()
                    return START_NOT_STICKY
                }
                acquireLocks()
                val concurrency = batch.settings.concurrency.coerceIn(1, 6)
                val initialNotif = buildProgressNotification(
                    this,
                    "BeatSync — Baixando (${concurrency}x)",
                    "0/${batch.targets.size} · Preparando...",
                    0,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                } else {
                    startForeground(NOTIF_ID, initialNotif)
                }
                isRunning = true
                runBatchInService(batch)
                return START_STICKY
            }
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "BeatSync — Baixando músicas"
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Download em andamento..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        val notif = buildProgressNotification(this, title, text, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        isRunning = true
        return START_STICKY
    }

    private fun isBatteryCriticallyLow(): Boolean {
        return runCatching {
            val statusIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return false
            val level = statusIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = statusIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val plugged = statusIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            if (level < 0 || scale <= 0 || plugged != 0) return false
            val pct = (level * 100) / scale
            pct < 20
        }.getOrDefault(false)
    }

    private fun runBatchInService(batch: PendingBatch) {
        batchJob?.cancel()
        cancelRequested = false
        activeProcessIds.clear()

        val targets = batch.targets
        val settings = batch.settings
        val cb = batch.callbacks
        val concurrency = settings.concurrency.coerceIn(1, 6)

        batchJob = serviceScope.launch {
            val batchStartMs = System.currentTimeMillis()
            val okCounter = AtomicInteger(0)
            val errCounter = AtomicInteger(0)
            val doneCounter = AtomicInteger(0)
            val lastNotifMs = AtomicLong(0L)

            try {
                val sem = Semaphore(concurrency)
                coroutineScope {
                    val jobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
                    for (track in targets) {
                        if (cancelRequested) break
                        if (settings.pauseLowBattery && isBatteryCriticallyLow()) {
                            cancelRequested = true
                            cb.onLiveLog("⚠ Bateria abaixo de 20% (fora da tomada) — downloads pausados para economizar energia.")
                            updateProgressNotificationNow(
                                "BeatSync — Pausado (Bateria < 20%)",
                                "Conecte o carregador para continuar os downloads",
                                ((doneCounter.get().toFloat() / targets.size) * 100f).toInt(),
                            )
                            break
                        }
                        // Adquire permissão na ordem exata da lista (#01, #02, #03...) antes de disparar o worker!
                        sem.acquire()
                        if (cancelRequested) {
                            sem.release()
                            break
                        }
                        jobs.add(
                            async(Dispatchers.IO) {
                                try {
                                    val procId = "beatsync_${track.id}_${System.currentTimeMillis()}"
                                    activeProcessIds.add(procId)

                                    cb.onTrackUpdate(track.id, TrackStatus.DOWNLOADING, 0.05f, "Iniciando...", null, null)
                                    updateProgressNotificationNow(
                                        "BeatSync (${doneCounter.get()}/${targets.size})",
                                        "${track.title.take(26)} · Iniciando...",
                                        ((doneCounter.get().toFloat() / targets.size) * 100f).toInt(),
                                    )

                                    try {
                                        val (savedPath, savedUri) = engine.downloadTrack(
                                            track = track,
                                            settings = settings,
                                            processId = procId,
                                            onLog = { line -> cb.onLiveLog(line) },
                                        ) { pct, msg ->
                                            cb.onTrackUpdate(track.id, TrackStatus.DOWNLOADING, pct, msg, null, null)
                                            val now = System.currentTimeMillis()
                                            val prev = lastNotifMs.get()
                                            if (now - prev >= 1200L && lastNotifMs.compareAndSet(prev, now)) {
                                                val doneNow = doneCounter.get()
                                                val globalPct = (((doneNow + pct) / targets.size) * 100f).toInt().coerceIn(0, 99)
                                                updateProgressNotificationNow(
                                                    "BeatSync ($doneNow/${targets.size})",
                                                    "${track.title.take(26)} · $msg",
                                                    globalPct,
                                                )
                                            }
                                        }
                                        okCounter.incrementAndGet()
                                        cb.onTrackUpdate(track.id, TrackStatus.SAVED, 1f, "Salvo ✓", savedPath, savedUri)
                                    } catch (e: Exception) {
                                        if (!cancelRequested) {
                                            errCounter.incrementAndGet()
                                            val errMsg = e.message?.lines()?.lastOrNull { it.isNotBlank() } ?: "Falha no download"
                                            cb.onLiveLog("ERRO [${track.title}]: $errMsg")
                                            cb.onTrackUpdate(track.id, TrackStatus.ERROR, 1f, "Erro", null, null)
                                            cb.onErrorLog("[${track.title}] $errMsg")
                                        }
                                    } finally {
                                        activeProcessIds.remove(procId)
                                    }

                                    val done = doneCounter.incrementAndGet()
                                    val pctInt = ((done.toFloat() / targets.size) * 100f).toInt().coerceIn(0, 100)
                                    val ok = okCounter.get()
                                    val err = errCounter.get()
                                    updateProgressNotificationNow(
                                        "BeatSync ($done/${targets.size})",
                                        "$ok OK · $err falha(s)",
                                        pctInt,
                                    )
                                    cb.onOverallUpdate(
                                        done.toFloat() / targets.size.toFloat(),
                                        "Baixando $done/${targets.size} ($ok OK · $err erro)",
                                    )
                                } finally {
                                    sem.release()
                                }
                            }
                        )
                    }
                    jobs.awaitAll()
                }
            } finally {
                val okCount = okCounter.get()
                val errCount = errCounter.get()
                val wasCancelled = cancelRequested
                val elapsedMs = (System.currentTimeMillis() - batchStartMs).coerceAtLeast(100L)
                val sec = elapsedMs / 1000.0
                val elapsedStr = if (sec >= 60.0) {
                    val m = (sec / 60).toInt()
                    val s = (sec % 60).toInt()
                    "${m}m ${s.toString().padStart(2, '0')}s"
                } else {
                    String.format(java.util.Locale.US, "%.1fs", sec)
                }

                if (!wasCancelled && (okCount > 0 || errCount > 0)) {
                    val destLabel = settings.customFolderLabel.ifBlank { "Music/BeatSync" }
                    notifyCompleted(
                        applicationContext,
                        "BeatSync — Download concluído ($elapsedStr)",
                        "$okCount música(s) salvas em $destLabel" + if (errCount > 0) " ($errCount falha(s))" else "",
                    )
                }
                cb.onFinished(okCount, errCount, wasCancelled)
                stopSelfCleanly()
            }
        }
    }

    private fun cancelActiveBatch(notifyFinish: Boolean) {
        cancelRequested = true
        activeProcessIds.forEach { engine.cancelProcess(it) }
        activeProcessIds.clear()
        batchJob?.cancel()
        batchJob = null
        if (!notifyFinish) {
            pendingBatch = null
        }
    }

    private fun updateProgressNotificationNow(title: String, text: String, progress: Int) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildProgressNotification(this, title, text, progress))
        }
    }

    private fun stopSelfCleanly() {
        isRunning = false
        releaseLocks()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        cancelActiveBatch(notifyFinish = false)
        releaseLocks()
        isRunning = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "beatsync_downloads"
        private const val DONE_CHANNEL_ID = "beatsync_done"
        private const val NOTIF_ID = 4201
        private const val DONE_NOTIF_ID = 4203
        private const val ACTION_START_BATCH = "com.beatsync.app.START_BATCH"
        private const val ACTION_STOP = "com.beatsync.app.STOP_FG"
        private const val ACTION_CANCEL_DOWNLOAD = "com.beatsync.app.CANCEL_DL"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_PROGRESS = "progress"

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var onCancelCallback: (() -> Unit)? = null

        @Volatile
        private var pendingBatch: PendingBatch? = null

        fun enqueueBatch(
            context: Context,
            targets: List<TrackItem>,
            settings: AppSettings,
            callbacks: DownloadBatchCallbacks,
        ) {
            pendingBatch = PendingBatch(targets, settings, callbacks)
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START_BATCH
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun requestCancel(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
            }
            runCatching { context.startService(intent) }
        }

        private fun buildProgressNotification(context: Context, title: String, text: String, progress: Int): Notification {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val cancelIntent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
            }
            val cancelPi = PendingIntent.getService(
                context,
                1,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, "Parar", cancelPi)

            if (progress in 0..100) {
                builder.setProgress(100, progress, false)
            } else {
                builder.setProgress(0, 0, true)
            }
            return builder.build()
        }

        private fun ensureChannels(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val progressCh = NotificationChannel(
                CHANNEL_ID,
                "Downloads do BeatSync",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Mantém os downloads ativos mesmo com a tela apagada"
            }
            val doneCh = NotificationChannel(
                DONE_CHANNEL_ID,
                "Downloads Concluídos",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Avisa quando uma playlist termina de baixar"
            }
            nm.createNotificationChannel(progressCh)
            nm.createNotificationChannel(doneCh)
        }

        fun notifyCompleted(context: Context, title: String, text: String) {
            runCatching {
                ensureChannels(context)
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    context,
                    2,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val notif = NotificationCompat.Builder(context, DONE_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(DONE_NOTIF_ID, notif)
            }
        }
    }
}
