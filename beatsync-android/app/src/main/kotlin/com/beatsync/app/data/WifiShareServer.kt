package com.beatsync.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Servidor HTTP local embutido (BeatSync Wi-Fi Share + Sync Direto PC <-> Celular) em Kotlin puro.
 * - Interface Web moderna estilo Spotify (assets/wifi_share.html)
 * - Streaming com HTTP Range 206, capas embutidas, .zip, .m3u
 * - Descoberta automática UDP (porta 8766) para o BeatSync Desktop encontrar o celular sem digitar IP
 * - Sync bidirecional: GET /api/info, GET /api/tracks, GET /file?idx= e POST /api/upload?folder=&filename=
 */
class WifiShareServer(
    private val context: Context,
    private val tracksProvider: () -> List<LibraryTrack>,
    private val onLibraryChanged: (() -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private var acceptJob: Job? = null
    private var discoveryJob: Job? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var boundUrl: String? = null
        private set

    fun start(preferredPort: Int = 8765): String? {
        if (isRunning && boundUrl != null) return boundUrl
        stop()
        val ip = detectLocalWifiIp() ?: return null
        val ss = runCatching { ServerSocket(preferredPort) }.getOrElse {
            runCatching { ServerSocket(0) }.getOrNull()
        } ?: return null

        serverSocket = ss
        val port = ss.localPort
        val url = "http://$ip:$port"
        boundUrl = url
        isRunning = true

        acceptJob = scope.launch {
            while (isActive && isRunning) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }

        // Responder UDP broadcast para descoberta automática pelo BeatSync Desktop
        discoveryJob = scope.launch {
            runCatching {
                val ds = DatagramSocket(DISCOVERY_PORT).apply {
                    broadcast = true
                    reuseAddress = true
                }
                discoverySocket = ds
                val buf = ByteArray(256)
                while (isActive && isRunning) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (msg == "BEATSYNC_DISCOVER") {
                        val info = buildInfoJson(tracksProvider()).toByteArray(Charsets.UTF_8)
                        val resp = DatagramPacket(info, info.size, pkt.address, pkt.port)
                        runCatching { ds.send(resp) }
                    }
                }
            }
        }
        return url
    }

    fun stop() {
        isRunning = false
        boundUrl = null
        acceptJob?.cancel()
        acceptJob = null
        discoveryJob?.cancel()
        discoveryJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { discoverySocket?.close() }
        discoverySocket = null
    }

    private fun readHttpLine(inp: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream(128)
        var prev = -1
        while (true) {
            val b = inp.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString("UTF-8")
            }
            if (b == '\n'.code) {
                val bytes = baos.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            baos.write(b)
            prev = b
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 60_000
                val inp = BufferedInputStream(s.getInputStream(), 32 * 1024)
                val requestLine = readHttpLine(inp) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullPath = parts[1]

                var rangeHeader: String? = null
                var contentLength = 0L
                while (true) {
                    val line = readHttpLine(inp)
                    if (line.isNullOrEmpty()) break
                    when {
                        line.startsWith("Range:", ignoreCase = true) ->
                            rangeHeader = line.substringAfter(":").trim()
                        line.startsWith("Content-Length:", ignoreCase = true) ->
                            contentLength = line.substringAfter(":").trim().toLongOrNull() ?: 0L
                    }
                }

                val out = BufferedOutputStream(s.getOutputStream())
                val tracks = tracksProvider()

                when {
                    method == "POST" && fullPath.startsWith("/api/upload") -> {
                        handleUpload(inp, out, fullPath, contentLength)
                    }
                    method == "GET" && fullPath.startsWith("/api/sync_state") -> {
                        handleGetSyncState(out)
                    }
                    method == "POST" && fullPath.startsWith("/api/sync_state") -> {
                        handlePostSyncState(inp, out, contentLength)
                    }
                    fullPath == "/" || fullPath.startsWith("/?") -> {
                        val html = buildSpaHtml()
                        val bytes = html.toByteArray(Charsets.UTF_8)
                        writeHeaders(out, "200 OK", "text/html; charset=utf-8", bytes.size.toLong())
                        out.write(bytes)
                        out.flush()
                    }
                    fullPath.startsWith("/api/info") -> {
                        val bytes = buildInfoJson(tracks).toByteArray(Charsets.UTF_8)
                        writeHeaders(out, "200 OK", "application/json; charset=utf-8", bytes.size.toLong())
                        out.write(bytes)
                        out.flush()
                    }
                    fullPath.startsWith("/api/tracks") -> {
                        val bytes = buildTracksJson(tracks).toByteArray(Charsets.UTF_8)
                        writeHeaders(out, "200 OK", "application/json; charset=utf-8", bytes.size.toLong())
                        out.write(bytes)
                        out.flush()
                    }
                    fullPath.startsWith("/file?idx=") -> {
                        val idx = fullPath.substringAfter("idx=").substringBefore("&").toIntOrNull()
                        val track = if (idx != null && idx in tracks.indices) tracks[idx] else null
                        if (track == null) writeNotFound(out) else streamSingleTrack(out, track, asAttachment = true, rangeHeader = null)
                    }
                    fullPath.startsWith("/stream?idx=") -> {
                        val idx = fullPath.substringAfter("idx=").substringBefore("&").toIntOrNull()
                        val track = if (idx != null && idx in tracks.indices) tracks[idx] else null
                        if (track == null) writeNotFound(out) else streamSingleTrack(out, track, asAttachment = false, rangeHeader = rangeHeader)
                    }
                    fullPath.startsWith("/art?idx=") -> {
                        val idx = fullPath.substringAfter("idx=").substringBefore("&").toIntOrNull()
                        val track = if (idx != null && idx in tracks.indices) tracks[idx] else null
                        val art = track?.let { extractEmbeddedArt(it) }
                        if (art == null || art.isEmpty()) {
                            writeNotFound(out)
                        } else {
                            val header = buildString {
                                append("HTTP/1.1 200 OK\r\n")
                                append("Content-Type: image/jpeg\r\n")
                                append("Content-Length: ${art.size}\r\n")
                                append("Cache-Control: public, max-age=3600\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            out.write(header.toByteArray(Charsets.UTF_8))
                            out.write(art)
                            out.flush()
                        }
                    }
                    fullPath.startsWith("/zip?ids=") -> {
                        val rawIds = fullPath.substringAfter("ids=").substringBefore("&")
                        val list = rawIds.split(",")
                            .mapNotNull { it.trim().toIntOrNull() }
                            .distinct()
                            .filter { it in tracks.indices }
                            .map { tracks[it] }
                        if (list.isEmpty()) writeNotFound(out) else streamFolderZip(out, "BeatSync_Selecionadas_${list.size}", list)
                    }
                    fullPath.startsWith("/zip?folder=") -> {
                        val rawFolder = fullPath.substringAfter("folder=").substringBefore("&")
                        val folder = URLDecoder.decode(rawFolder, "UTF-8")
                        val list = if (folder == "__ALL__") tracks else tracks.filter { it.folderName == folder }
                        if (list.isEmpty()) writeNotFound(out) else streamFolderZip(out, if (folder == "__ALL__") "BeatSync_Todas" else folder, list)
                    }
                    fullPath.startsWith("/m3u?folder=") -> {
                        val rawFolder = fullPath.substringAfter("folder=").substringBefore("&")
                        val folder = URLDecoder.decode(rawFolder, "UTF-8")
                        val list = if (folder == "__ALL__") tracks else tracks.filter { it.folderName == folder }
                        if (list.isEmpty()) {
                            writeNotFound(out)
                        } else {
                            val name = if (folder == "__ALL__") "BeatSync_Todas" else folder
                            val m3u = buildString {
                                append("#EXTM3U\n")
                                append("#PLAYLIST:$name\n")
                                for (tr in list) {
                                    val fn = tr.displayPath.substringAfterLast('/').ifBlank { "${tr.title}.mp3" }
                                    append("#EXTINF:${tr.durationSec},${tr.artist} - ${tr.title}\n")
                                    append("$fn\n")
                                }
                            }
                            val bytes = m3u.toByteArray(Charsets.UTF_8)
                            val safeName = TitleFormatter.sanitizeFileName(name) + ".m3u"
                            val header = buildString {
                                append("HTTP/1.1 200 OK\r\n")
                                append("Content-Type: audio/x-mpegurl; charset=utf-8\r\n")
                                append("Content-Length: ${bytes.size}\r\n")
                                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                                append("Connection: close\r\n\r\n")
                            }
                            out.write(header.toByteArray(Charsets.UTF_8))
                            out.write(bytes)
                            out.flush()
                        }
                    }
                    else -> writeNotFound(out)
                }
            }
        }
    }

    private fun parseQueryParam(fullPath: String, key: String): String {
        val qs = fullPath.substringAfter("?", "")
        if (qs.isEmpty()) return ""
        for (pair in qs.split("&")) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            if (pair.substring(0, idx) == key) {
                return runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault("")
            }
        }
        return ""
    }

    private fun handleUpload(
        inp: BufferedInputStream,
        out: BufferedOutputStream,
        fullPath: String,
        contentLength: Long,
    ) {
        if (contentLength <= 0L) {
            writeJsonError(out, "400 Bad Request", "Content-Length inválido")
            return
        }
        val rawFolder = parseQueryParam(fullPath, "folder").ifBlank { "PC Sync" }
        val rawName = parseQueryParam(fullPath, "filename").ifBlank { "faixa_${System.currentTimeMillis()}.mp3" }
        val safeFolder = TitleFormatter.sanitizeFileName(rawFolder).ifBlank { "PC Sync" }
        val ext = rawName.substringAfterLast('.', "mp3").lowercase().ifBlank { "mp3" }
        val stem = TitleFormatter.sanitizeFileName(rawName.substringBeforeLast('.', rawName)).ifBlank { "faixa" }
        val finalName = "$stem.$ext"
        val mime = when (ext) {
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            else -> "audio/mpeg"
        }

        val ok = runCatching {
            val settings = StorageRepo(context.applicationContext).loadSettings()
            val buf = ByteArray(32 * 1024)
            fun copyExact(dest: java.io.OutputStream) {
                var rem = contentLength
                while (rem > 0) {
                    val toRead = minOf(buf.size.toLong(), rem).toInt()
                    val r = inp.read(buf, 0, toRead)
                    if (r <= 0) break
                    dest.write(buf, 0, r)
                    rem -= r
                }
                dest.flush()
            }

            if (settings.customTreeUri.isNotBlank()) {
                val root = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri))
                    ?: error("Pasta SAF indisponível")
                val dir = root.findFile(safeFolder)?.takeIf { it.isDirectory }
                    ?: root.createDirectory(safeFolder)
                    ?: root
                dir.findFile(finalName)?.delete()
                val doc = dir.createFile(mime, finalName) ?: error("Falha ao criar arquivo SAF")
                context.contentResolver.openOutputStream(doc.uri)?.use { copyExact(it) }
                    ?: error("Sem saída SAF")
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relPath = "${Environment.DIRECTORY_MUSIC}/BeatSync/$safeFolder"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Falha ao criar item MediaStore")
                context.contentResolver.openOutputStream(uri)?.use { copyExact(it) }
                    ?: error("Sem saída MediaStore")
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "BeatSync/$safeFolder",
                ).apply { mkdirs() }
                File(dir, finalName).outputStream().use { copyExact(it) }
            }
            true
        }.getOrElse { e ->
            writeJsonError(out, "500 Internal Server Error", e.message ?: "Erro ao salvar arquivo")
            return
        }

        if (ok) {
            onLibraryChanged?.invoke()
            val resp = JSONObject().apply {
                put("ok", true)
                put("folder", safeFolder)
                put("filename", finalName)
            }.toString().toByteArray(Charsets.UTF_8)
            writeHeaders(out, "200 OK", "application/json; charset=utf-8", resp.size.toLong())
            out.write(resp)
            out.flush()
        }
    }

    private fun writeJsonError(out: BufferedOutputStream, status: String, error: String) {
        val bytes = JSONObject().apply {
            put("ok", false)
            put("error", error)
        }.toString().toByteArray(Charsets.UTF_8)
        writeHeaders(out, status, "application/json; charset=utf-8", bytes.size.toLong())
        out.write(bytes)
        out.flush()
    }

    private fun buildInfoJson(tracks: List<LibraryTrack>): String {
        val foldersCount = tracks.map { it.folderName }.distinct().size
        return JSONObject().apply {
            put("app", "BeatSync Android")
            put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("url", boundUrl ?: "")
            put("tracks", tracks.size)
            put("folders", foldersCount)
        }.toString()
    }

    private fun cleanMojibake(raw: String): String {
        if (raw.isEmpty()) return raw
        var s = raw
        // Recupera sequências UTF-8 interpretadas como Latin-1 (ex: "â ¤ï¸" ou "Ã©")
        if (s.contains("Ã") || s.contains("â") || s.contains("ð")) {
            val fixed = runCatching {
                String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
            }.getOrNull()
            if (fixed != null && !fixed.contains('\uFFFD')) {
                s = fixed
            }
        }
        // Remove caracteres de controle / replacement quebrados
        return s.replace('\uFFFD', ' ')
            .replace(Regex("[\\p{Cc}]"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun handleGetSyncState(out: BufferedOutputStream) {
        val repo = StorageRepo(context.applicationContext)
        val settings = repo.loadSettings()
        val playlists = repo.loadSavedPlaylists()
        val obj = JSONObject().apply {
            put("spotify_api_enabled", settings.spotifyApiEnabled)
            put("spotify_client_id", settings.spotifyClientId)
            put("spotify_client_secret", settings.spotifyClientSecret)
            val arr = JSONArray()
            for (pl in playlists) {
                arr.put(
                    JSONObject().apply {
                        put("url", pl.url)
                        put("title", pl.title)
                        put("last_count", pl.songCount)
                    }
                )
            }
            put("saved_playlists", arr)
        }
        val bytes = obj.toString().toByteArray(Charsets.UTF_8)
        writeHeaders(out, "200 OK", "application/json; charset=utf-8", bytes.size.toLong())
        out.write(bytes)
        out.flush()
    }

    private fun handlePostSyncState(inp: BufferedInputStream, out: BufferedOutputStream, contentLength: Long) {
        if (contentLength <= 0L || contentLength > 512 * 1024L) {
            writeJsonError(out, "400 Bad Request", "Payload inválido")
            return
        }
        val raw = ByteArray(contentLength.toInt())
        var read = 0
        while (read < raw.size) {
            val n = inp.read(raw, read, raw.size - read)
            if (n <= 0) break
            read += n
        }
        val ok = runCatching {
            val obj = JSONObject(String(raw, 0, read, Charsets.UTF_8))
            val repo = StorageRepo(context.applicationContext)
            val curSettings = repo.loadSettings()
            val cid = obj.optString("spotify_client_id", "").trim()
            val csec = obj.optString("spotify_client_secret", "").trim()
            val spEnabled = obj.optBoolean("spotify_api_enabled", curSettings.spotifyApiEnabled)
            if (cid.isNotBlank() && csec.isNotBlank()) {
                repo.saveSettings(
                    curSettings.copy(
                        spotifyApiEnabled = spEnabled,
                        spotifyClientId = cid,
                        spotifyClientSecret = csec,
                    )
                )
            }
            val arr = obj.optJSONArray("saved_playlists")
            if (arr != null) {
                val existingUrls = repo.loadSavedPlaylists().map { it.url.trim().lowercase() }.toHashSet()
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val u = p.optString("url").trim()
                    val t = p.optString("title").trim().ifBlank { u }
                    val c = p.optInt("last_count", 0)
                    if (u.isNotBlank() && existingUrls.add(u.lowercase())) {
                        repo.toggleSavedPlaylist(url = u, title = t, songCount = c)
                    }
                }
            }
            onLibraryChanged?.invoke()
            true
        }.getOrDefault(false)
        if (ok) {
            val resp = """{"ok":true}""".toByteArray(Charsets.UTF_8)
            writeHeaders(out, "200 OK", "application/json; charset=utf-8", resp.size.toLong())
            out.write(resp)
            out.flush()
        } else {
            writeJsonError(out, "500 Internal Server Error", "Falha ao aplicar sincronização")
        }
    }

    private fun buildTracksJson(tracks: List<LibraryTrack>): String {
        val arr = JSONArray()
        tracks.forEachIndexed { idx, tr ->
            val obj = JSONObject()
            val fileName = cleanMojibake(tr.displayPath.substringAfterLast('/').ifBlank { "${tr.title}.mp3" })
            obj.put("idx", idx)
            obj.put("title", cleanMojibake(tr.title))
            obj.put("artist", cleanMojibake(tr.artist))
            obj.put("folder", cleanMojibake(tr.folderName))
            obj.put("filename", fileName)
            obj.put("dur", tr.durationSec)
            obj.put("size", tr.sizeBytes)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun extractEmbeddedArt(track: LibraryTrack): ByteArray? {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(track.uri)
                if (uri.scheme == "file" && uri.path != null) {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                retriever.embeddedPicture
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    private fun openTrackStream(track: LibraryTrack): InputStream? {
        val uri = Uri.parse(track.uri)
        return if (uri.scheme == "file" && uri.path != null) {
            File(uri.path!!).takeIf { it.isFile }?.inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

    private fun streamSingleTrack(
        out: BufferedOutputStream,
        track: LibraryTrack,
        asAttachment: Boolean,
        rangeHeader: String?,
    ) {
        val inp = openTrackStream(track)
        if (inp == null) {
            writeNotFound(out)
            return
        }
        val fileName = track.displayPath.substringAfterLast('/').ifBlank { "${track.title}.mp3" }
        val safeAscii = fileName.replace("\"", "").replace("\r", "").replace("\n", "")
        val mime = when (fileName.substringAfterLast('.', "mp3").lowercase()) {
            "m4a" -> "audio/mp4"
            "opus" -> "audio/opus"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            else -> "audio/mpeg"
        }

        val totalSize = track.sizeBytes
        var start = 0L
        var end = if (totalSize > 0) totalSize - 1 else -1L
        var isPartial = false

        if (!asAttachment && rangeHeader != null && rangeHeader.startsWith("bytes=") && totalSize > 0) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
            val rangeParts = spec.split("-")
            val s = rangeParts.getOrNull(0)?.toLongOrNull()
            val e = rangeParts.getOrNull(1)?.toLongOrNull()
            if (s != null && s in 0 until totalSize) {
                start = s
                end = if (e != null && e in start until totalSize) e else totalSize - 1
                isPartial = true
            }
        }

        val contentLength = if (totalSize > 0 && end >= start) (end - start + 1) else -1L
        val header = buildString {
            append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (contentLength > 0) append("Content-Length: $contentLength\r\n")
            if (isPartial && totalSize > 0) {
                append("Content-Range: bytes $start-$end/$totalSize\r\n")
            }
            if (asAttachment) {
                append("Content-Disposition: attachment; filename=\"$safeAscii\"\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))

        inp.use { stream ->
            if (start > 0) {
                var toSkip = start
                val skipBuf = ByteArray(16 * 1024)
                while (toSkip > 0) {
                    val skipped = stream.skip(toSkip)
                    if (skipped > 0) {
                        toSkip -= skipped
                    } else {
                        val r = stream.read(skipBuf, 0, minOf(skipBuf.size.toLong(), toSkip).toInt())
                        if (r <= 0) break
                        toSkip -= r
                    }
                }
            }
            val buf = ByteArray(32 * 1024)
            var remaining = if (contentLength > 0) contentLength else Long.MAX_VALUE
            while (remaining > 0) {
                val maxRead = minOf(buf.size.toLong(), remaining).toInt()
                val r = stream.read(buf, 0, maxRead)
                if (r <= 0) break
                out.write(buf, 0, r)
                if (remaining != Long.MAX_VALUE) remaining -= r
            }
        }
        out.flush()
    }

    private fun streamFolderZip(out: BufferedOutputStream, folderName: String, list: List<LibraryTrack>) {
        val safeZip = TitleFormatter.sanitizeFileName(folderName) + ".zip"
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/zip\r\n")
            append("Content-Disposition: attachment; filename=\"$safeZip\"\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        ZipOutputStream(out).use { zos ->
            val usedNames = HashSet<String>()
            val buf = ByteArray(32 * 1024)
            for (tr in list) {
                val inp = openTrackStream(tr) ?: continue
                var entryName = tr.displayPath.substringAfterLast('/').ifBlank { "${tr.title}.mp3" }
                if (!usedNames.add(entryName)) {
                    entryName = "${tr.id}_$entryName"
                }
                runCatching {
                    zos.putNextEntry(ZipEntry(entryName))
                    inp.use { stream ->
                        while (true) {
                            val r = stream.read(buf)
                            if (r <= 0) break
                            zos.write(buf, 0, r)
                        }
                    }
                    zos.closeEntry()
                }
            }
        }
        out.flush()
    }

    private fun writeHeaders(out: BufferedOutputStream, status: String, contentType: String, length: Long) {
        val h = "HTTP/1.1 $status\r\nContent-Type: $contentType\r\nContent-Length: $length\r\nConnection: close\r\n\r\n"
        out.write(h.toByteArray(Charsets.UTF_8))
    }

    private fun writeNotFound(out: BufferedOutputStream) {
        val msg = "404 Not Found".toByteArray(Charsets.UTF_8)
        writeHeaders(out, "404 Not Found", "text/plain", msg.size.toLong())
        out.write(msg)
        out.flush()
    }

    private val cachedHtml: String by lazy {
        runCatching {
            context.assets.open("wifi_share.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse {
            "<!doctype html><html><body style='background:#121212;color:#fff;font-family:sans-serif;padding:24px'><h2>BeatSync Wi-Fi</h2><p>Erro ao carregar interface web.</p></body></html>"
        }
    }

    private fun buildSpaHtml(): String = cachedHtml

    companion object {
        const val DISCOVERY_PORT = 8766

        private val IGNORED_IFACE_PREFIXES = listOf("rmnet", "ccmni", "pdp", "tun", "tap", "ppp", "dummy", "lo", "v4-rmnet")
        private val PREFERRED_IFACE_PREFIXES = listOf("swlan", "ap", "wlan", "p2p", "rndis", "usb", "eth")

        fun detectLocalWifiIp(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>() // (prioridade menor = melhor, ip)
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    val name = (ni.name ?: "").lowercase()
                    if (IGNORED_IFACE_PREFIXES.any { name.startsWith(it) }) continue
                    val ifaceRank = PREFERRED_IFACE_PREFIXES.indexOfFirst { name.startsWith(it) }.let {
                        if (it >= 0) it else 50
                    }
                    for (addr in ni.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress ?: continue
                            val ipRank = when {
                                host.startsWith("192.168.") -> 0
                                host.startsWith("172.") -> 1
                                host.startsWith("10.") -> 2
                                else -> continue
                            }
                            candidates.add((ifaceRank * 10 + ipRank) to host)
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second
            }.getOrNull()
        }
    }
}
