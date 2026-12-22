package com.beatsync.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.beatsync.app.BeatSyncApp
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogTag(val label: String) {
    SYS("SISTEMA"),
    SEARCH("BUSCA"),
    SPOTIFY("SPOTIFY"),
    YTDL("YTDL-NATIVO"),
    CDN("REDE/CDN"),
    FFMPEG("FFMPEG"),
    STORAGE("STORAGE"),
    FALLBACK("YT-DLP-PY"),
    SUMMARY("RESUMO ★"),
    ERROR("ERRO"),
}

data class LogEntry(
    val id: Long,
    val time: String,
    val tag: LogTag,
    val message: String,
) {
    fun formatted(): String = "[$time] [${tag.label}] $message"
}

/**
 * Logger central thread-safe do BeatSync para rastreamento completo (fim a fim)
 * com precisão de milissegundos (HH:mm:ss.SSS) e diagnóstico das ferramentas instaladas.
 */
object BeatSyncLogger {

    private const val MAX_ENTRIES = 2000
    private var nextId = 1L
    private val lock = Any()

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private fun nowTimeMs(): String =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    fun log(tag: LogTag, message: String) {
        val entry = synchronized(lock) {
            val e = LogEntry(
                id = nextId++,
                time = nowTimeMs(),
                tag = tag,
                message = message,
            )
            val current = _entries.value
            val updated = if (current.size >= MAX_ENTRIES) {
                current.drop(current.size - MAX_ENTRIES + 1) + e
            } else {
                current + e
            }
            _entries.value = updated
            e
        }
        android.util.Log.d("BeatSyncDiag", entry.formatted())
    }

    fun clear() {
        synchronized(lock) {
            _entries.value = emptyList()
        }
    }

    fun buildEnvironmentReport(context: Context, settings: AppSettings): String {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        val cores = rt.availableProcessors()
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")

        val ffmpegDir = File(context.noBackupFilesDir, "youtubedl-android/packages/ffmpeg/usr")
        val ffBin1 = File(ffmpegDir, "bin/ffmpeg")
        val ffBin2 = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        val ffStatus = when {
            ffBin1.isFile -> "OK (${ffBin1.absolutePath}, ${ffBin1.length() / 1024} KB)"
            ffBin2.isFile -> "OK (${ffBin2.absolutePath}, ${ffBin2.length() / 1024} KB)"
            else -> "NÃO ENCONTRADO"
        }

        val ytdlpVer = runCatching { YoutubeDL.getInstance().version(context) }.getOrNull() ?: "n/d"
        val pyStatus = when {
            BeatSyncApp.engineError.value != null -> "ERRO (${BeatSyncApp.engineError.value})"
            BeatSyncApp.engineReady.value -> "PRONTO (yt-dlp=$ytdlpVer)"
            else -> "INICIALIZANDO..."
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val netType = when {
            caps == null -> "Sem rede"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Dados Móveis (4G/5G)"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Outra"
        }

        val destFolder = if (settings.customTreeUri.isNotBlank()) {
            "SAF (${settings.customFolderLabel})"
        } else {
            "Padrão (Music/BeatSync)"
        }

        return buildString {
            appendLine("=== BEATSYNC ANDROID — DIAGNÓSTICO DO SISTEMA ===")
            appendLine("Data/Hora     : ${StorageRepo.nowFormatted()}")
            appendLine("Aparelho      : ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
            appendLine("CPU / ABIs    : $cores núcleos | $abis")
            appendLine("Memória JVM   : ${usedMb} MB usados / ${maxMb} MB máx")
            appendLine("Rede Atual    : $netType (Só Wi-Fi=${settings.wifiOnly})")
            appendLine("Motor Kotlin  : BeatSyncYtdl Nativo (IOS_PRODUCER + VISIONOS + 4x Chunk Range)")
            appendLine("FFmpeg Nativo : $ffStatus")
            appendLine("Python yt-dlp : $pyStatus")
            appendLine("Config Áudio  : formato=${settings.format} | bitrate=${settings.bitrate} | simultâneos=${settings.concurrency}x")
            appendLine("Filtros/Flags : capa=${settings.embedCover} | loudnorm=${settings.normalizeAudio} | sponsorBlock=${settings.sponsorBlock} | letras=${settings.downloadLyrics} | cookies=${settings.cookieFilePath.isNotBlank()}")
            appendLine("Pasta Destino : $destFolder")
            appendLine("=================================================")
        }
    }

    fun exportFullText(context: Context, settings: AppSettings, list: List<LogEntry> = _entries.value): String {
        return buildString {
            appendLine(buildEnvironmentReport(context, settings))
            appendLine()
            appendLine("=== LOGS CRONOMETRADOS (${list.size} entradas) ===")
            for (e in list) {
                appendLine(e.formatted())
            }
        }
    }
}
