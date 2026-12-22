package com.beatsync.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.beatsync.app.data.ArtworkHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Serviço de mídia com MediaSessionCompat para exibir controles do player
 * na tela de bloqueio, barra de notificações, fone Bluetooth e som do carro.
 */
class MediaPlaybackService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSessionCompat(this, "BeatSyncMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    onPlayPauseCallback?.invoke()
                }

                override fun onPause() {
                    onPlayPauseCallback?.invoke()
                }

                override fun onSkipToNext() {
                    onNextCallback?.invoke()
                }

                override fun onSkipToPrevious() {
                    onPrevCallback?.invoke()
                }

                override fun onStop() {
                    onStopCallback?.invoke()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> {
                updateSessionAndNotification("BeatSync", "Carregando música...", true, 0L, 0L, null)
                onPlayPauseCallback?.invoke()
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                updateSessionAndNotification("BeatSync", "Próxima faixa...", true, 0L, 0L, null)
                onNextCallback?.invoke()
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                updateSessionAndNotification("BeatSync", "Faixa anterior...", true, 0L, 0L, null)
                onPrevCallback?.invoke()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                onStopCallback?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "BeatSync"
                val artist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
                val isPlaying = intent.getBooleanExtra(EXTRA_PLAYING, false)
                val durationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L)
                val positionMs = intent.getLongExtra(EXTRA_POSITION_MS, 0L)
                val savedUri = intent.getStringExtra(EXTRA_SAVED_URI)
                updateSessionAndNotification(title, artist, isPlaying, durationMs, positionMs, null)
                if (!savedUri.isNullOrBlank()) {
                    serviceScope.launch {
                        val bmp = ArtworkHelper.loadEmbeddedArt(applicationContext, savedUri, maxDim = 256)
                        if (bmp != null) {
                            updateSessionAndNotification(title, artist, isPlaying, durationMs, positionMs, bmp)
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateSessionAndNotification(
        title: String,
        artist: String,
        isPlaying: Boolean,
        durationMs: Long,
        positionMs: Long,
        art: Bitmap? = null,
    ) {
        val session = mediaSession ?: return

        val metaBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
        if (art != null) {
            metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
        }
        session.setMetadata(metaBuilder.build())

        val stateCode = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_STOP

        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(stateCode, positionMs, if (isPlaying) 1.0f else 0f)
                .build()
        )

        val notification = buildMediaNotification(title, artist, isPlaying, art)
        BeatSyncWidgetProvider.updateAll(this, title, artist, isPlaying, art)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildMediaNotification(title: String, artist: String, isPlaying: Boolean, art: Bitmap? = null): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevPi = serviceActionPi(ACTION_PREV, 11)
        val togglePi = serviceActionPi(ACTION_TOGGLE, 12)
        val nextPi = serviceActionPi(ACTION_NEXT, 13)
        val stopPi = serviceActionPi(ACTION_STOP, 14)

        val playPauseIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (isPlaying) "Pausar" else "Tocar"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setLargeIcon(art)
            .setContentTitle(title)
            .setContentText(artist.ifBlank { "BeatSync Player" })
            .setContentIntent(contentPi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(isPlaying)
            .setSilent(true)
            .addAction(android.R.drawable.ic_media_previous, "Anterior", prevPi)
            .addAction(playPauseIcon, playPauseLabel, togglePi)
            .addAction(android.R.drawable.ic_media_next, "Próxima", nextPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Fechar", stopPi)
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun serviceActionPi(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, MediaPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "BeatSync Player",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controles do player na tela de bloqueio e Bluetooth"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "beatsync_media_player"
        private const val NOTIFICATION_ID = 4202
        private const val ACTION_UPDATE = "com.beatsync.app.MEDIA_UPDATE"
        private const val ACTION_TOGGLE = "com.beatsync.app.MEDIA_TOGGLE"
        private const val ACTION_NEXT = "com.beatsync.app.MEDIA_NEXT"
        private const val ACTION_PREV = "com.beatsync.app.MEDIA_PREV"
        private const val ACTION_STOP = "com.beatsync.app.MEDIA_STOP"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_DURATION_MS = "durationMs"
        private const val EXTRA_POSITION_MS = "positionMs"
        private const val EXTRA_SAVED_URI = "savedUri"

        @Volatile var onPlayPauseCallback: (() -> Unit)? = null
        @Volatile var onNextCallback: (() -> Unit)? = null
        @Volatile var onPrevCallback: (() -> Unit)? = null
        @Volatile var onStopCallback: (() -> Unit)? = null

        fun updateNotification(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            durationMs: Long,
            positionMs: Long,
            savedUri: String? = null,
        ) {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_PLAYING, isPlaying)
                putExtra(EXTRA_DURATION_MS, durationMs)
                putExtra(EXTRA_POSITION_MS, positionMs)
                if (!savedUri.isNullOrBlank()) putExtra(EXTRA_SAVED_URI, savedUri)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            BeatSyncWidgetProvider.updateAll(context, "BeatSync", "Toque para abrir suas músicas", false)
            runCatching { context.stopService(Intent(context, MediaPlaybackService::class.java)) }
        }
    }
}
