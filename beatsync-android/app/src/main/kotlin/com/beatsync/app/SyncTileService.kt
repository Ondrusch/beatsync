package com.beatsync.app

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.beatsync.app.data.StorageRepo

/**
 * Atalho na barra de Configurações Rápidas do Android (Quick Settings Tile)
 * para disparar o Sync das playlists salvas com 1 toque sem abrir o app.
 */
class SyncTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = "BeatSync Sync"
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val saved = StorageRepo(applicationContext).loadSavedPlaylists()
        if (saved.isEmpty()) {
            Toast.makeText(applicationContext, "Nenhuma playlist salva no Sync ainda.", Toast.LENGTH_SHORT).show()
            return
        }
        val req = OneTimeWorkRequestBuilder<AutoSyncWorker>().build()
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            "beatsync_quick_tile_sync",
            ExistingWorkPolicy.KEEP,
            req,
        )
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Sincronizando..."
            updateTile()
        }
        Toast.makeText(
            applicationContext,
            "BeatSync: sincronizando ${saved.size} playlist(s) em segundo plano!",
            Toast.LENGTH_SHORT,
        ).show()
    }
}
