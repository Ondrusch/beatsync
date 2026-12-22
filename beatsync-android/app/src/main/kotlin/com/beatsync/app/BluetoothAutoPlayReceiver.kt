package com.beatsync.app

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.beatsync.app.data.StorageRepo

/**
 * Retoma/inicia reprodução offline ao conectar no Bluetooth do carro ou fone (quando ativado)
 * e pausa automaticamente se o áudio desconectar (ACTION_AUDIO_BECOMING_NOISY).
 */
class BluetoothAutoPlayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val repo = StorageRepo(context.applicationContext)
        val settings = repo.loadSettings()
        when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (settings.bluetoothAutoPlay) {
                    runCatching { BeatSyncApp.sharedPlayer.resumeOrPlayOffline() }
                }
            }
            AudioManager.ACTION_AUDIO_BECOMING_NOISY,
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                runCatching { BeatSyncApp.sharedPlayer.pauseIfPlaying() }
            }
        }
    }
}
