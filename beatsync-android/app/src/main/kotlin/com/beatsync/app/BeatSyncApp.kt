package com.beatsync.app

import android.app.Application
import android.util.Log
import com.beatsync.app.data.BeatSyncLogger
import com.beatsync.app.data.LogTag
import com.beatsync.app.data.MiniPlayerManager
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BeatSyncApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private val _engineReady = MutableStateFlow(false)
        val engineReady: StateFlow<Boolean> = _engineReady

        private val _engineError = MutableStateFlow<String?>(null)
        val engineError: StateFlow<String?> = _engineError

        @Volatile
        lateinit var sharedPlayer: MiniPlayerManager
            private set
    }

    override fun onCreate() {
        super.onCreate()
        sharedPlayer = MiniPlayerManager(applicationContext)
        BeatSyncLogger.log(LogTag.SYS, "BeatSyncApp iniciado. Inicializando binários nativos em background...")
        appScope.launch {
            val t0 = System.currentTimeMillis()
            try {
                val tYt = System.currentTimeMillis()
                YoutubeDL.getInstance().init(this@BeatSyncApp)
                val dtYt = System.currentTimeMillis() - tYt
                BeatSyncLogger.log(LogTag.SYS, "YoutubeDL init concluído em ${dtYt}ms")

                val tFf = System.currentTimeMillis()
                FFmpeg.getInstance().init(this@BeatSyncApp)
                val dtFf = System.currentTimeMillis() - tFf
                BeatSyncLogger.log(LogTag.SYS, "FFmpeg init concluído em ${dtFf}ms")

                _engineReady.value = true
                _engineError.value = null
                BeatSyncLogger.log(LogTag.SYS, "✓ Todos os binários prontos em ${System.currentTimeMillis() - t0}ms totais")
            } catch (e: Exception) {
                Log.e("BeatSyncApp", "Erro ao inicializar YoutubeDL/FFmpeg", e)
                val msg = e.message ?: "Falha ao inicializar motor de áudio"
                _engineError.value = msg
                BeatSyncLogger.log(LogTag.ERROR, "Falha na inicialização dos binários (${System.currentTimeMillis() - t0}ms): $msg")
            }
        }
    }
}
