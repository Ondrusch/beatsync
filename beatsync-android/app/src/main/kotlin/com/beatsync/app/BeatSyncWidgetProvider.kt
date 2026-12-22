package com.beatsync.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.widget.RemoteViews
import com.beatsync.app.data.ArtworkHelper
import com.beatsync.app.data.LibraryScanner
import com.beatsync.app.data.StorageRepo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BeatSyncWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds, lastTitle, lastArtist, lastPlaying, lastArt)
        // Se nenhuma música foi carregada ainda, já pré-carrega a biblioteca offline no widget!
        if (lastTitle == "BeatSync" && !lastPlaying) {
            widgetScope.launch {
                runCatching {
                    val repo = StorageRepo(context.applicationContext)
                    val list = LibraryScanner(context.applicationContext).scan(repo.loadSettings())
                    if (list.isNotEmpty()) {
                        val lastUri = repo.getLastPlayedUri()
                        val picked = list.firstOrNull { it.uri == lastUri } ?: list.first()
                        val bmp = ArtworkHelper.loadEmbeddedArt(context.applicationContext, picked.uri, maxDim = 192)
                        updateAll(
                            context = context.applicationContext,
                            title = picked.title,
                            artist = "${picked.artist} · ${list.size} offline",
                            isPlaying = false,
                            art = bmp,
                        )
                    }
                }
            }
        }
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile private var lastTitle: String = "BeatSync"
        @Volatile private var lastArtist: String = "Toque ▶ para ouvir suas músicas"
        @Volatile private var lastPlaying: Boolean = false
        @Volatile private var lastArt: Bitmap? = null

        fun updateAll(context: Context, title: String, artist: String, isPlaying: Boolean, art: Bitmap? = null) {
            lastTitle = title.ifBlank { "BeatSync" }
            lastArtist = artist.ifBlank { "BeatSync Player" }
            lastPlaying = isPlaying
            lastArt = art
            runCatching {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, BeatSyncWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    updateWidgets(context, mgr, ids, lastTitle, lastArtist, lastPlaying, lastArt)
                }
            }
        }

        private fun updateWidgets(
            context: Context,
            mgr: AppWidgetManager,
            ids: IntArray,
            title: String,
            artist: String,
            isPlaying: Boolean,
            art: Bitmap?,
        ) {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                30,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val prevPi = servicePi(context, "com.beatsync.app.MEDIA_PREV", 31)
            val togglePi = servicePi(context, "com.beatsync.app.MEDIA_TOGGLE", 32)
            val nextPi = servicePi(context, "com.beatsync.app.MEDIA_NEXT", 33)

            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_beatsync).apply {
                    setTextViewText(R.id.widget_title, title)
                    setTextViewText(R.id.widget_artist, artist)
                    if (art != null) {
                        setImageViewBitmap(R.id.widget_logo, art)
                    } else {
                        setImageViewResource(R.id.widget_logo, R.drawable.ic_beatsync_logo)
                    }
                    setImageViewResource(
                        R.id.widget_play_pause,
                        if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    )
                    setOnClickPendingIntent(R.id.widget_root, openPi)
                    setOnClickPendingIntent(R.id.widget_prev, prevPi)
                    setOnClickPendingIntent(R.id.widget_play_pause, togglePi)
                    setOnClickPendingIntent(R.id.widget_next, nextPi)
                }
                mgr.updateAppWidget(id, views)
            }
        }

        private fun servicePi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, MediaPlaybackService::class.java).apply { this.action = action }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(context, reqCode, intent, flags)
            } else {
                PendingIntent.getService(context, reqCode, intent, flags)
            }
        }
    }
}
