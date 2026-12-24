package com.beatsync.app.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Atualização automática do BeatSync Android (mesma arquitetura segura com SHA-256 do DeskRemote).
 *
 * Espera em `<baseUrl>/beatsync-version.json`:
 * {
 *   "desktop": { "version": "202612211900", "sha256": "...", "file": "BeatSync.exe" },
 *   "app":     { "versionCode": 2, "version": "2026.12.21.1900", "sha256": "...", "file": "BeatSync-Android.apk", "notes": "..." }
 * }
 */
object AppUpdater {

    data class Release(
        val versionCode: Long,
        val versionName: String,
        val sha256: String,
        val fileName: String = "BeatSync-Android.apk",
        val notes: String = "",
        val sizeBytes: Long = 0L,
    )

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return trimmed
            .replaceFirst("wss://", "https://")
            .replaceFirst("ws://", "http://")
            .let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
    }

    fun installedVersionCode(ctx: Context): Long {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }

    fun installedVersionName(ctx: Context): String {
        return runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0.0"
        }.getOrDefault("1.0.0")
    }

    private fun buildRequest(url: String, token: String, noGzip: Boolean = false): Request {
        val b = Request.Builder().url(url)
        if (noGzip) {
            b.header("Accept-Encoding", "identity")
        }
        val cleanTok = token.trim()
        if (cleanTok.isNotEmpty()) {
            b.header("Authorization", "Bearer $cleanTok")
        }
        return b.build()
    }

    /**
     * Consulta `<baseUrl>/beatsync-version.json` (ou a própria URL se terminar em `.json`).
     * Retorna `Release` apenas se `versionCode > installedVersionCode`.
     */
    fun check(ctx: Context, serverUrl: String, token: String): Pair<Release?, String?> {
        val base = normalizeBaseUrl(serverUrl)
        if (base.isBlank()) return null to "Configure a URL do servidor de atualizações."
        val manifestUrl = if (base.endsWith(".json", ignoreCase = true)) base else "$base/beatsync-version.json"
        return runCatching {
            http.newCall(buildRequest(manifestUrl, token)).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@runCatching null to "Servidor respondeu HTTP ${resp.code}"
                }
                val raw = resp.body?.string().orEmpty()
                val root = JSONObject(raw)
                val appObj = root.optJSONObject("app") ?: root.optJSONObject("android")
                    ?: return@runCatching null to "Manifesto sem bloco 'app'."
                val rel = Release(
                    versionCode = appObj.optLong("versionCode", 0L),
                    versionName = appObj.optString("version", appObj.optString("versionName", "")),
                    sha256 = appObj.optString("sha256", ""),
                    fileName = appObj.optString("file", "BeatSync-Android.apk").ifBlank { "BeatSync-Android.apk" },
                    notes = appObj.optString("notes", ""),
                    sizeBytes = appObj.optLong("size", 0L),
                )
                val curCode = installedVersionCode(ctx)
                if (rel.versionCode > curCode && rel.sha256.isNotBlank()) {
                    rel to null
                } else {
                    null to null
                }
            }
        }.getOrElse { e ->
            null to (e.message ?: "Falha de conexão")
        }
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { inp ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = inp.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun isCachedUpdateReady(ctx: Context, rel: Release): Boolean {
        val file = File(File(ctx.cacheDir, "updates"), "BeatSync-Update.apk")
        if (!file.isFile || file.length() < 100_000L) return false
        if (rel.sizeBytes > 0L && file.length() != rel.sizeBytes) return false
        return runCatching { sha256Of(file).equals(rel.sha256, ignoreCase = true) }.getOrDefault(false)
    }

    /**
     * Baixa o APK para `cacheDir/updates/`, valida SHA-256 e abre o instalador nativo via FileProvider.
     * Se o APK da mesma versão (SHA-256) já estiver baixado em cache, abre o instalador imediatamente.
     */
    fun downloadAndInstall(
        activity: Activity,
        serverUrl: String,
        token: String,
        rel: Release,
        onProgress: (Int) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            runCatching {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}"),
                    )
                )
            }
            onError("Permita 'Instalar apps desconhecidos' para o BeatSync e toque em Atualizar novamente.")
            return
        }

        val base = normalizeBaseUrl(serverUrl)
        val baseDir = if (base.endsWith(".json", ignoreCase = true)) base.substringBeforeLast('/') else base
        val apkUrl = if (rel.fileName.startsWith("http")) rel.fileName else "$baseDir/${rel.fileName}"

        try {
            val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
            val file = File(dir, "BeatSync-Update.apk")
            val partFile = File(dir, "BeatSync-Update.apk.part")

            // Reaproveita APK já baixado se o SHA-256 conferir com a versão atual!
            val alreadyDownloaded = file.isFile &&
                file.length() > 100_000L &&
                runCatching { sha256Of(file).equals(rel.sha256, ignoreCase = true) }.getOrDefault(false)

            if (alreadyDownloaded) {
                onProgress(100)
            } else {
                http.newCall(buildRequest(apkUrl, token, noGzip = true)).execute().use { resp ->
                    if (!resp.isSuccessful) error("Servidor respondeu HTTP ${resp.code}")
                    val body = resp.body ?: error("Resposta vazia")
                    val total = body.contentLength().takeIf { it > 0 }
                        ?: resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
                        ?: rel.sizeBytes.takeIf { it > 0 }
                        ?: -1L
                    val md = MessageDigest.getInstance("SHA-256")
                    body.byteStream().use { inp ->
                        partFile.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var got = 0L
                            var lastPct = -1
                            while (true) {
                                val n = inp.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                md.update(buf, 0, n)
                                got += n
                                if (total > 0) {
                                    val pct = ((got * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress(pct)
                                    }
                                } else {
                                    val estPct = ((got * 100L) / (80L * 1024L * 1024L)).toInt().coerceIn(1, 99)
                                    if (estPct != lastPct) {
                                        lastPct = estPct
                                        onProgress(estPct)
                                    }
                                }
                            }
                            onProgress(100)
                        }
                    }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (!hex.equals(rel.sha256, ignoreCase = true)) {
                        runCatching { partFile.delete() }
                        error("SHA-256 não confere! Download corrompido ou alterado.")
                    }
                    if (file.exists()) runCatching { file.delete() }
                    if (!partFile.renameTo(file)) {
                        partFile.copyTo(file, overwrite = true)
                        runCatching { partFile.delete() }
                    }
                }
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
            activity.runOnUiThread {
                val installIntent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(installIntent)
            }
        } catch (e: Exception) {
            onError(e.message ?: "Falha ao baixar atualização.")
        }
    }
}
