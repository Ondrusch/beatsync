package com.beatsync.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.Locale

class BeatSyncEngine(private val context: Context) {

    private val nativeYtdl = BeatSyncYtdl()
    private val httpClient get() = nativeYtdl.httpClient

    fun isSpotifyUrl(query: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        return q.startsWith("http") && ("open.spotify.com/" in q || "spotify.link/" in q || "spoti.fi/" in q)
    }

    fun isYouTubeUrl(query: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        return q.startsWith("http") && ("youtube.com/" in q || "youtu.be/" in q)
    }

    private fun getWorkDir(): File {
        val dir = File(context.cacheDir, "beatsync_work")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getYtDlpCacheDir(): File {
        val dir = File(context.cacheDir, "ytdlp_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun buildRelativeFolder(track: TrackItem, settings: AppSettings): String {
        return if (settings.folderByPlaylist && !track.playlistName.isNullOrBlank()) {
            val safeFolder = TitleFormatter.sanitizeFileName(
                TitleFormatter.standardizeTitle(track.playlistName, settings.titleCaseMode)
            )
            "${Environment.DIRECTORY_MUSIC}/BeatSync/$safeFolder"
        } else {
            "${Environment.DIRECTORY_MUSIC}/BeatSync"
        }
    }

    private fun buildOutputFileName(track: TrackItem, settings: AppSettings): String {
        val prefix = if (settings.playlistNumbering) String.format(Locale.US, "%02d. ", track.index) else ""
        val cleanTitle = TitleFormatter.standardizeTitle(track.title, settings.titleCaseMode)
        val cleanArtist = TitleFormatter.standardizeTitle(track.artist, settings.titleCaseMode)
        val safeName = TitleFormatter.sanitizeFileName("$prefix$cleanTitle - $cleanArtist")
        return "$safeName.${settings.format}"
    }

    private fun mimeTypeFor(format: String): String = when (format.lowercase(Locale.ROOT)) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "flac" -> "audio/flac"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "audio/mpeg"
    }

    /**
     * Carrega em 1 única consulta (15ms) todos os arquivos já salvos em BeatSync,
     * evitando fazer 100 queries separadas no MediaStore / DocumentFile para playlists grandes!
     */
    private fun buildExistingFilesIndex(tracks: List<TrackItem>, settings: AppSettings): Map<String, Pair<String, String>> {
        val map = HashMap<String, Pair<String, String>>()
        if (tracks.isEmpty()) return map

        if (settings.customTreeUri.isNotBlank()) {
            runCatching {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri)) ?: return map
                val label = settings.customFolderLabel.ifBlank { "Pasta personalizada" }
                val samplePl = tracks.firstOrNull()?.playlistName
                val targetDir = if (settings.folderByPlaylist && !samplePl.isNullOrBlank()) {
                    val safeFolder = TitleFormatter.sanitizeFileName(
                        TitleFormatter.standardizeTitle(samplePl, settings.titleCaseMode)
                    )
                    rootDoc.findFile(safeFolder)
                } else {
                    rootDoc
                }
                targetDir?.listFiles()?.forEach { doc ->
                    val name = doc.name
                    if (!name.isNullOrBlank() && doc.isFile && doc.length() > 10_000L) {
                        map[name] = "$label/$name" to doc.uri.toString()
                    }
                }
            }
            return map
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH,
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%BeatSync%")
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    null,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: continue
                        val rel = cursor.getString(pathCol).orEmpty().trimEnd('/')
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        map["$rel/$name"] = "$rel/$name" to uri.toString()
                    }
                }
            }
        }
        return map
    }

    private fun checkAlreadyExists(track: TrackItem, settings: AppSettings): Pair<String, String>? {
        val fileName = buildOutputFileName(track, settings)

        if (settings.customTreeUri.isNotBlank()) {
            runCatching {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri))
                if (rootDoc != null && rootDoc.isDirectory) {
                    val targetDir = if (settings.folderByPlaylist && !track.playlistName.isNullOrBlank()) {
                        val safeFolder = TitleFormatter.sanitizeFileName(
                            TitleFormatter.standardizeTitle(track.playlistName, settings.titleCaseMode)
                        )
                        rootDoc.findFile(safeFolder)
                    } else {
                        rootDoc
                    }
                    val existing = targetDir?.findFile(fileName)
                    if (existing != null && existing.isFile && existing.length() > 10_000L) {
                        val label = settings.customFolderLabel.ifBlank { "Pasta personalizada" }
                        return "$label/$fileName" to existing.uri.toString()
                    }
                }
            }
            return null
        }

        val relFolder = buildRelativeFolder(track, settings)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME)
            val selection = "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf(fileName, "$relFolder%")
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID))
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        return "$relFolder/$fileName" to uri.toString()
                    }
                }
            }
            return null
        } else {
            val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val sub = relFolder.removePrefix("${Environment.DIRECTORY_MUSIC}/")
            val f = File(File(publicMusic, sub), fileName)
            return if (f.isFile && f.length() > 10_000L) f.absolutePath to Uri.fromFile(f).toString() else null
        }
    }

    private fun exportToPublicMusic(tempFile: File, track: TrackItem, settings: AppSettings): Pair<String, String> {
        val fileName = buildOutputFileName(track, settings)

        if (settings.customTreeUri.isNotBlank()) {
            val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri))
                ?: throw IllegalStateException("Pasta personalizada inacessível. Selecione novamente em Config.")
            val targetDir = if (settings.folderByPlaylist && !track.playlistName.isNullOrBlank()) {
                val safeFolder = TitleFormatter.sanitizeFileName(
                    TitleFormatter.standardizeTitle(track.playlistName, settings.titleCaseMode)
                )
                rootDoc.findFile(safeFolder) ?: rootDoc.createDirectory(safeFolder) ?: rootDoc
            } else {
                rootDoc
            }
            targetDir.findFile(fileName)?.delete()
            val outDoc = targetDir.createFile(mimeTypeFor(settings.format), fileName)
                ?: throw IllegalStateException("Não foi possível criar '$fileName' na pasta escolhida.")
            context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
                tempFile.inputStream().buffered(64 * 1024).use { inp -> inp.copyTo(out, 64 * 1024) }
            } ?: throw IllegalStateException("Falha ao gravar na pasta escolhida.")
            val label = settings.customFolderLabel.ifBlank { "Pasta personalizada" }
            return "$label/$fileName" to outDoc.uri.toString()
        }

        val relFolder = buildRelativeFolder(track, settings)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            runCatching {
                resolver.delete(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
                    arrayOf(fileName, "$relFolder%"),
                )
            }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.TITLE, TitleFormatter.standardizeTitle(track.title, settings.titleCaseMode))
                put(MediaStore.Audio.Media.ARTIST, TitleFormatter.standardizeTitle(track.artist, settings.titleCaseMode))
                put(MediaStore.Audio.Media.MIME_TYPE, mimeTypeFor(settings.format))
                put(MediaStore.Audio.Media.RELATIVE_PATH, relFolder)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Não foi possível salvar no MediaStore ($relFolder/$fileName).")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().buffered(64 * 1024).use { inp -> inp.copyTo(out, 64 * 1024) }
                } ?: throw IllegalStateException("Falha ao abrir fluxo de saída no MediaStore.")
                val doneValues = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
                resolver.update(uri, doneValues, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return "$relFolder/$fileName" to uri.toString()
        } else {
            val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val sub = relFolder.removePrefix("${Environment.DIRECTORY_MUSIC}/")
            val targetDir = File(publicMusic, sub)
            if (!targetDir.exists()) targetDir.mkdirs()
            val destFile = File(targetDir, fileName)
            tempFile.copyTo(destFile, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), null, null)
            return destFile.absolutePath to Uri.fromFile(destFile).toString()
        }
    }

    /**
     * Busca 100% nativa em Kotlin (< 1s):
     * 1) URL do Spotify -> embed público (OkHttp)
     * 2) URL do YouTube Music / YouTube -> BeatSyncYtdl nativo (InnerTube WEB_REMIX + paginação, fallback yt-dlp)
     * 3) Texto livre -> BeatSyncYtdl.searchSongs nativo (20 faixas oficiais em ~0.5s, fallback yt-dlp)
     */
    fun search(query: String, settings: AppSettings): Pair<String, List<TrackItem>> {
        val tTotal = System.currentTimeMillis()
        val trimmed = query.trim()
        val kind = when {
            isSpotifyUrl(trimmed) -> "Spotify"
            DeezerApiClient.isDeezerUrl(trimmed) -> "Deezer"
            isYouTubeUrl(trimmed) -> "YouTube/YTM"
            else -> "Texto Livre"
        }
        BeatSyncLogger.log(LogTag.SEARCH, ">>> Iniciando busca ($kind): '$trimmed'")

        val tExtract = System.currentTimeMillis()
        val (rawTitle, rawTracks) = when {
            isSpotifyUrl(trimmed) -> fetchSpotifyPublic(trimmed)
            DeezerApiClient.isDeezerUrl(trimmed) -> {
                DeezerApiClient.fetchTracksFromUrl(trimmed)
                    ?: throw IllegalStateException("Não foi possível carregar este link do Deezer.")
            }
            isYouTubeUrl(trimmed) -> {
                val nativeRes = nativeYtdl.extractYouTubeUrl(trimmed, settings.cleanYouTubeTitles)
                if (nativeRes != null) {
                    BeatSyncLogger.log(LogTag.YTDL, "Playlist/vídeo extraído nativamente (${nativeRes.second.size} faixas) em ${System.currentTimeMillis() - tExtract}ms")
                    nativeRes
                } else {
                    BeatSyncLogger.log(LogTag.FALLBACK, "Extraindo URL YouTube via fallback yt-dlp Python...")
                    fetchYouTubeFlatFallback(trimmed, settings)
                }
            }
            else -> {
                val nativeSongs = nativeYtdl.searchSongs(trimmed, settings.cleanYouTubeTitles)
                if (nativeSongs.isNotEmpty()) {
                    BeatSyncLogger.log(LogTag.YTDL, "Busca por texto nativa retornou ${nativeSongs.size} músicas em ${System.currentTimeMillis() - tExtract}ms")
                    "Busca: $trimmed" to nativeSongs
                } else {
                    BeatSyncLogger.log(LogTag.FALLBACK, "Busca por texto via fallback yt-dlp Python...")
                    searchYouTubeTextFallback(trimmed, settings)
                }
            }
        }
        val dtExtract = System.currentTimeMillis() - tExtract

        val tIdx = System.currentTimeMillis()
        val indexMap = buildExistingFilesIndex(rawTracks, settings)
        val withExisting = rawTracks.map { tr ->
            val fileName = buildOutputFileName(tr, settings)
            val key = if (settings.customTreeUri.isNotBlank()) fileName else "${buildRelativeFolder(tr, settings)}/$fileName"
            val existing = indexMap[key] ?: if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) checkAlreadyExists(tr, settings) else null
            if (existing != null) {
                tr.copy(
                    status = TrackStatus.EXISTS,
                    statusMessage = "Já existe ✓",
                    savedFilePath = existing.first,
                    savedUri = existing.second,
                )
            } else {
                tr
            }
        }
        val dtIdx = System.currentTimeMillis() - tIdx
        val existsCount = withExisting.count { it.status == TrackStatus.EXISTS }
        val finalTitle = TitleFormatter.standardizeTitle(rawTitle, settings.titleCaseMode)
        val dtTotal = System.currentTimeMillis() - tTotal

        BeatSyncLogger.log(
            LogTag.SUMMARY,
            "BUSCA '$finalTitle' concluída em ${dtTotal}ms (Extração=${dtExtract}ms | ChecagemStorage=${dtIdx}ms [${indexMap.size} no índice] | Total=${withExisting.size} faixas, $existsCount já baixadas)",
        )
        return finalTitle to withExisting
    }

    private fun fetchSpotifyPublic(rawUrl: String): Pair<String, List<TrackItem>> {
        val t0 = System.currentTimeMillis()
        var resolvedUrl = StorageRepo.normalizeUrl(rawUrl)

        if ("spotify.link/" in resolvedUrl.lowercase(Locale.ROOT) || "spoti.fi/" in resolvedUrl.lowercase(Locale.ROOT)) {
            val tShort = System.currentTimeMillis()
            val headReq = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .build()
            httpClient.newCall(headReq).execute().use { resp ->
                resolvedUrl = resp.request.url.toString()
            }
            BeatSyncLogger.log(LogTag.SPOTIFY, "Link curto resolvido em ${System.currentTimeMillis() - tShort}ms -> $resolvedUrl")
        }

        val idMatch = Regex(
            """open\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(?:embed/)?(track|playlist|album|artist)/([A-Za-z0-9]+)""",
            RegexOption.IGNORE_CASE,
        ).find(resolvedUrl)
            ?: throw IllegalStateException("Link do Spotify inválido ou não suportado.")

        val entityType = idMatch.groupValues[1].lowercase(Locale.ROOT)
        val entityId = idMatch.groupValues[2]
        val cleanUrl = "https://open.spotify.com/$entityType/$entityId"
        val embedUrl = "https://open.spotify.com/embed/$entityType/$entityId"

        val req = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .build()

        val html = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Spotify retornou HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }

        val match = Regex("""<script\s+id="__NEXT_DATA__"\s+type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)
            ?: throw IllegalStateException("Não foi possível ler os dados públicos do Spotify para este link.")

        val root = JSONObject(match.groupValues[1])
        val entity = root
            .optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: throw IllegalStateException("Playlist ou música do Spotify não encontrada (verifique se é pública).")

        val entityTitle = entity.optString("name").ifBlank { entity.optString("title", "Spotify") }
        val entityCover = entity.optJSONObject("visualIdentity")
            ?.optJSONArray("image")
            ?.optJSONObject(0)
            ?.optString("url")
            ?: entity.optJSONObject("coverArt")
                ?.optJSONArray("sources")
                ?.optJSONObject(0)
                ?.optString("url")

        val trackList = entity.optJSONArray("trackList")
        val tracks = mutableListOf<TrackItem>()

        if (trackList != null && trackList.length() > 0) {
            for (i in 0 until trackList.length()) {
                val item = trackList.getJSONObject(i)
                val tTitle = item.optString("title").ifBlank { continue }
                val tArtist = item.optString("subtitle", "Desconhecido").ifBlank { "Desconhecido" }
                val durMs = item.optLong("duration", 0L)
                val uri = item.optString("uri", "sp_$i")
                tracks.add(
                    TrackItem(
                        id = "${i}_$uri",
                        title = tTitle,
                        artist = tArtist,
                        durationSec = (durMs / 1000L).toInt(),
                        coverUrl = entityCover,
                        sourceUrl = cleanUrl,
                        searchQuery = "ytsearch1:$tTitle $tArtist audio",
                        playlistName = entityTitle,
                        index = i + 1,
                    )
                )
            }
        } else {
            val artistsArr = entity.optJSONArray("artists")
            val artistNames = mutableListOf<String>()
            if (artistsArr != null) {
                for (i in 0 until artistsArr.length()) {
                    val name = artistsArr.optJSONObject(i)?.optString("name").orEmpty()
                    if (name.isNotBlank()) artistNames.add(name)
                }
            }
            val artistStr = artistNames.joinToString(", ").ifBlank { "Desconhecido" }
            val durMs = entity.optLong("duration", 0L)
            tracks.add(
                TrackItem(
                    id = "0_$cleanUrl",
                    title = entityTitle,
                    artist = artistStr,
                    durationSec = (durMs / 1000L).toInt(),
                    coverUrl = entityCover,
                    sourceUrl = cleanUrl,
                    searchQuery = "ytsearch1:$entityTitle $artistStr audio",
                    playlistName = null,
                    index = 1,
                )
            )
        }

        BeatSyncLogger.log(LogTag.SPOTIFY, "Embed Spotify '$entityTitle' (${tracks.size} faixas) carregado em ${System.currentTimeMillis() - t0}ms")
        return entityTitle to tracks
    }

    private fun fetchYouTubeFlatFallback(url: String, settings: AppSettings): Pair<String, List<TrackItem>> {
        val request = YoutubeDLRequest(url).apply {
            addOption("--force-ipv4")
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--ignore-errors")
            addOption("--cache-dir", getYtDlpCacheDir().absolutePath)
            if (settings.cookieFilePath.isNotBlank() && File(settings.cookieFilePath).isFile) {
                addOption("--cookies", settings.cookieFilePath)
            }
        }
        val response = YoutubeDL.getInstance().execute(request)
        val out = response.out.trim()
        if (out.isEmpty()) throw IllegalStateException("Nenhum resultado retornado pelo YouTube.")

        val json = JSONObject(out)
        val isYtm = url.lowercase(Locale.ROOT).contains("music.youtube.com")
        val entries = json.optJSONArray("entries")
        val tracks = mutableListOf<TrackItem>()

        if (entries != null && entries.length() > 0) {
            val playlistTitle = json.optString("title", "YouTube Playlist")
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val vid = entry.optString("id").ifBlank { continue }
                val rawArtist = entry.optString("artist")
                    .ifBlank { entry.optString("channel") }
                    .ifBlank { entry.optString("uploader", "Desconhecido") }
                    .replace(" - Topic", "")
                    .trim()
                val rawTitle = entry.optString("title", "Faixa ${i + 1}")
                val finalTitle = if (settings.cleanYouTubeTitles) {
                    TitleFormatter.cleanYouTubeTitle(rawTitle, rawArtist)
                } else rawTitle

                val thumb = extractBestThumb(entry) ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
                val watchUrl = if (isYtm) "https://music.youtube.com/watch?v=$vid" else "https://www.youtube.com/watch?v=$vid"
                tracks.add(
                    TrackItem(
                        id = "${i}_$vid",
                        title = finalTitle,
                        artist = rawArtist.ifBlank { "Desconhecido" },
                        durationSec = entry.optInt("duration", 0),
                        coverUrl = thumb,
                        sourceUrl = watchUrl,
                        playlistName = playlistTitle,
                        index = i + 1,
                    )
                )
            }
            return playlistTitle to tracks
        } else {
            val vid = json.optString("id")
            val rawArtist = json.optString("artist")
                .ifBlank { json.optString("channel") }
                .ifBlank { json.optString("uploader", "Desconhecido") }
                .replace(" - Topic", "")
                .trim()
            val rawTitle = json.optString("title", "Sem título")
            val finalTitle = if (settings.cleanYouTubeTitles) {
                TitleFormatter.cleanYouTubeTitle(rawTitle, rawArtist)
            } else rawTitle
            val thumb = extractBestThumb(json) ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            tracks.add(
                TrackItem(
                    id = "0_$vid",
                    title = finalTitle,
                    artist = rawArtist.ifBlank { "Desconhecido" },
                    durationSec = json.optInt("duration", 0),
                    coverUrl = thumb,
                    sourceUrl = url,
                    playlistName = null,
                    index = 1,
                )
            )
            return finalTitle to tracks
        }
    }

    private fun searchYouTubeTextFallback(query: String, settings: AppSettings): Pair<String, List<TrackItem>> {
        val request = YoutubeDLRequest("ytsearch15:$query").apply {
            addOption("--force-ipv4")
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--ignore-errors")
            addOption("--cache-dir", getYtDlpCacheDir().absolutePath)
            if (settings.cookieFilePath.isNotBlank() && File(settings.cookieFilePath).isFile) {
                addOption("--cookies", settings.cookieFilePath)
            }
        }
        val response = YoutubeDL.getInstance().execute(request)
        val out = response.out.trim()
        if (out.isEmpty()) return query to emptyList()

        val json = JSONObject(out)
        val entries = json.optJSONArray("entries") ?: return query to emptyList()
        val tracks = mutableListOf<TrackItem>()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val vid = entry.optString("id").ifBlank { continue }
            val rawArtist = entry.optString("artist")
                .ifBlank { entry.optString("channel") }
                .ifBlank { entry.optString("uploader", "Desconhecido") }
                .replace(" - Topic", "")
                .trim()
            val rawTitle = entry.optString("title", "Faixa ${i + 1}")
            val finalTitle = if (settings.cleanYouTubeTitles) {
                TitleFormatter.cleanYouTubeTitle(rawTitle, rawArtist)
            } else rawTitle
            val thumb = extractBestThumb(entry) ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            tracks.add(
                TrackItem(
                    id = "${i}_$vid",
                    title = finalTitle,
                    artist = rawArtist.ifBlank { "Desconhecido" },
                    durationSec = entry.optInt("duration", 0),
                    coverUrl = thumb,
                    sourceUrl = "https://music.youtube.com/watch?v=$vid",
                    playlistName = null,
                    index = i + 1,
                )
            )
        }
        return "Busca: $query" to tracks
    }

    private fun extractBestThumb(obj: JSONObject): String? {
        val arr = obj.optJSONArray("thumbnails")
        if (arr != null && arr.length() > 0) {
            val last = arr.optJSONObject(arr.length() - 1)?.optString("url")
            if (!last.isNullOrBlank()) return last
        }
        return obj.optString("thumbnail").takeIf { it.isNotBlank() }
    }

    private data class FfmpegEnv(
        val binary: File,
        val ldLibraryPath: String,
        val binDirPath: String,
    )

    private fun findFfmpegBinary(): FfmpegEnv? {
        val packagesDir = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val ffmpegUsr = File(packagesDir, "ffmpeg/usr")
        val pythonUsr = File(packagesDir, "python/usr")
        val aria2cUsr = File(packagesDir, "aria2c/usr")
        val nativeLibDir = File(context.applicationInfo.nativeLibraryDir)

        val bin = listOf(
            File(nativeLibDir, "libffmpeg.so"),
            File(ffmpegUsr, "bin/ffmpeg"),
        ).firstOrNull { it.isFile } ?: return null

        val ldDirs = listOf(
            File(pythonUsr, "lib"),
            File(ffmpegUsr, "lib"),
            File(aria2cUsr, "lib"),
            nativeLibDir,
        ).filter { it.isDirectory }.joinToString(":") { it.absolutePath }

        return FfmpegEnv(
            binary = bin,
            ldLibraryPath = ldDirs,
            binDirPath = nativeLibDir.absolutePath,
        )
    }

    private fun configureFfmpegProcess(pb: ProcessBuilder, env: FfmpegEnv) {
        if (env.ldLibraryPath.isNotBlank()) {
            val curLd = pb.environment()["LD_LIBRARY_PATH"].orEmpty()
            pb.environment()["LD_LIBRARY_PATH"] =
                if (curLd.isBlank()) env.ldLibraryPath else "${env.ldLibraryPath}:$curLd"
        }
        val curPath = pb.environment()["PATH"].orEmpty()
        pb.environment()["PATH"] =
            if (curPath.isBlank()) env.binDirPath else "${env.binDirPath}:$curPath"
    }

    private fun lameVbrQualityFor(bitrate: String): String = when (bitrate.trim().lowercase(Locale.ROOT)) {
        "320k" -> "1"
        "256k" -> "2"
        "128k" -> "6"
        else -> "4" // ~175-195kbps VBR Fast (motor vbr_mtrh: ~2.5x mais rápido em CPU ARM!)
    }

    private data class NativePipelineResult(
        val file: File,
        val streamResolveMs: Long,
        val cdnDownloadMs: Long,
        val ffmpegMs: Long,
        val kbPerSec: Int,
    )

    /**
     * Pipeline 100% nativo usando BeatSyncYtdl (IOS_PRODUCER / VISIONOS + 4 conexões paralelas &range= + capa paralela + FFmpeg VBR-Fast / Stream-Copy).
     */
    private suspend fun tryBeatSyncNativePipeline(
        candidates: List<BeatSyncYtdl.ResolvedCandidate>,
        track: TrackItem,
        settings: AppSettings,
        workDir: File,
        jobToken: String,
        onLog: (String) -> Unit,
        onProgress: (Float, String) -> Unit,
    ): NativePipelineResult? {
        val fmt = settings.format.lowercase(Locale.ROOT)
        if (fmt !in listOf("mp3", "m4a", "opus")) return null
        if (candidates.isEmpty()) return null

        val preferOpus = (fmt == "opus")
        onProgress(0.10f, "Extraindo stream...")
        val tStream = System.currentTimeMillis()

        var chosenCandidate: BeatSyncYtdl.ResolvedCandidate? = null
        var stream: DirectAudioStream? = null
        for ((idx, cand) in candidates.withIndex()) {
            val s = nativeYtdl.resolveDirectAudioStream(cand.videoId, preferOpus = preferOpus)
            if (s != null) {
                chosenCandidate = cand
                stream = s
                if (idx > 0) {
                    BeatSyncLogger.log(LogTag.YTDL, "[#${track.index}] ✓ Failover automático para candidato #${idx + 1} (${cand.videoId}) funcionou!")
                }
                break
            } else if (idx + 1 < candidates.size) {
                BeatSyncLogger.log(LogTag.YTDL, "[#${track.index}] Candidato #${idx + 1} (${cand.videoId}) restrito -> tentando candidato #${idx + 2}...")
            }
        }
        val activeStream = stream ?: return null
        val activeCand = chosenCandidate ?: return null
        val videoId = activeCand.videoId
        val dtStream = System.currentTimeMillis() - tStream

        val rawExt = if (activeStream.isM4a) "m4a" else "webm"
        val rawFile = File(workDir, "${jobToken}_raw.$rawExt")
        val wantCover = settings.embedCover && fmt in listOf("mp3", "m4a")
        val coverUrl = track.coverUrl ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val tStart = System.currentTimeMillis()
        // Executa em paralelo: (1) 4 chunks do áudio, (2) capa do álbum, (3) SponsorBlock (apenas se não for Art Track oficial de estúdio!)
        var sbSegments: List<Pair<Double, Double>> = emptyList()
        val (audioOk, coverFile) = coroutineScope {
            val audioDeferred = async(Dispatchers.IO) {
                nativeYtdl.downloadStreamParallel(activeStream, rawFile) { pct ->
                    val norm = (pct / 100f * 0.78f + 0.10f).coerceIn(0.10f, 0.88f)
                    onProgress(norm, "Turbo $pct%")
                }
            }
            val coverDeferred = async(Dispatchers.IO) {
                if (!wantCover) return@async null
                val tCov = System.currentTimeMillis()
                runCatching {
                    val cReq = Request.Builder().url(coverUrl).build()
                    httpClient.newCall(cReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val cf = File(workDir, "${jobToken}_cover.jpg")
                        resp.body?.byteStream()?.use { inp -> cf.outputStream().use { out -> inp.copyTo(out) } }
                        cf.takeIf { it.isFile && it.length() > 800L }?.also {
                            BeatSyncLogger.log(LogTag.CDN, "[#${track.index}] Capa baixada (${it.length() / 1024}KB) em ${System.currentTimeMillis() - tCov}ms")
                        }
                    }
                }.getOrNull()
            }
            val sbDeferred = async(Dispatchers.IO) {
                if (settings.sponsorBlock && !activeCand.isArtTrack) {
                    nativeYtdl.fetchSponsorBlockSegments(videoId)
                } else {
                    emptyList()
                }
            }
            sbSegments = sbDeferred.await()
            audioDeferred.await() to coverDeferred.await()
        }

        if (!audioOk || !rawFile.isFile || rawFile.length() < 10_000L) return null
        val dlMs = (System.currentTimeMillis() - tStart).coerceAtLeast(1L)
        val kbPerSec = ((rawFile.length() / 1024.0) / (dlMs / 1000.0)).toInt()
        val dlMsg = "⚡ [#${track.index}] CDN 4x Range: ${rawFile.length() / 1024} KB em ${dlMs}ms ($kbPerSec KB/s)"
        onLog(dlMsg)
        BeatSyncLogger.log(LogTag.CDN, dlMsg)

        val outFile = File(workDir, "$jobToken.$fmt")
        val ffEnv = findFfmpegBinary()
        val needAudioFilter = settings.normalizeAudio || sbSegments.isNotEmpty()

        val canDirectCopyNoFfmpeg = fmt == "m4a" && activeStream.isM4a && !needAudioFilter && (coverFile == null || ffEnv == null)
        if (canDirectCopyNoFfmpeg) {
            rawFile.copyTo(outFile, overwrite = true)
            BeatSyncLogger.log(LogTag.FFMPEG, "[#${track.index}] Cópia M4A direta (0ms FFmpeg)")
            return NativePipelineResult(outFile, dtStream, dlMs, 0L, kbPerSec)
        }
        if (ffEnv == null) {
            BeatSyncLogger.log(LogTag.ERROR, "[#${track.index}] Binário FFmpeg não encontrado! Aguardando init ou fallback...")
            return null
        }

        val isFastRemux = !needAudioFilter && ((fmt == "m4a" && activeStream.isM4a) || (fmt == "opus" && activeStream.isOpus))
        onProgress(0.90f, if (isFastRemux) "Empacotando ${fmt.uppercase()}..." else "Convertendo ${fmt.uppercase()}...")

        val cleanTitle = TitleFormatter.standardizeTitle(track.title, settings.titleCaseMode)
        val cleanArtist = TitleFormatter.standardizeTitle(track.artist, settings.titleCaseMode)

        // Monta cadeia de filtros de áudio (SponsorBlock + Normalização rápida 44.1kHz dynaudnorm)
        val afFilters = mutableListOf<String>()
        if (sbSegments.isNotEmpty()) {
            val expr = sbSegments.joinToString("+") { (s, e) ->
                String.format(Locale.US, "between(t,%.2f,%.2f)", s, e)
            }
            afFilters.add("aselect='not($expr)',asetpts=N/SR/TB")
        }
        if (settings.normalizeAudio) {
            // dynaudnorm nivela volume em 44.1kHz sem o oversampling de 192kHz do loudnorm (5x mais rápido em ARM!)
            afFilters.add("dynaudnorm=f=200:g=15:p=0.92")
        }

        val cmd = mutableListOf(
            ffEnv.binary.absolutePath,
            "-nostdin",
            "-hide_banner",
            "-loglevel", "error",
            "-y",
            "-i", rawFile.absolutePath,
        )
        if (coverFile != null && fmt in listOf("mp3", "m4a")) {
            cmd.addAll(listOf("-i", coverFile.absolutePath))
            cmd.addAll(listOf("-map", "0:a:0", "-map", "1:v:0", "-c:v", "mjpeg", "-disposition:v:0", "attached_pic"))
        } else {
            cmd.addAll(listOf("-map", "0:a:0", "-vn"))
        }

        if (!isFastRemux && afFilters.isNotEmpty()) {
            cmd.addAll(listOf("-af", afFilters.joinToString(",")))
        }

        when {
            isFastRemux -> {
                cmd.addAll(listOf("-c:a", "copy"))
            }
            fmt == "mp3" -> {
                cmd.addAll(listOf("-c:a", "libmp3lame", "-q:a", lameVbrQualityFor(settings.bitrate), "-id3v2_version", "3"))
            }
            fmt == "m4a" -> {
                cmd.addAll(listOf("-c:a", "aac", "-b:a", settings.bitrate.ifBlank { "192k" }))
            }
            else -> {
                cmd.addAll(listOf("-c:a", "libopus", "-b:a", settings.bitrate.ifBlank { "192k" }))
            }
        }
        cmd.addAll(listOf("-metadata", "title=$cleanTitle", "-metadata", "artist=$cleanArtist"))
        if (!track.playlistName.isNullOrBlank()) {
            cmd.addAll(listOf("-metadata", "album=${TitleFormatter.standardizeTitle(track.playlistName, settings.titleCaseMode)}"))
        }
        cmd.add(outFile.absolutePath)

        val tFf = System.currentTimeMillis()
        val modeLabel = if (isFastRemux) "remux -c:a copy" else "encode $fmt (vbr_q=${lameVbrQualityFor(settings.bitrate)}, norm=${settings.normalizeAudio}, sbCortes=${sbSegments.size})"
        BeatSyncLogger.log(LogTag.FFMPEG, "[#${track.index}] Iniciando FFmpeg ($modeLabel)...")

        return runCatching {
            val pb = ProcessBuilder(cmd)
            configureFfmpegProcess(pb, ffEnv)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val errOut = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            val dtFf = System.currentTimeMillis() - tFf
            if (code == 0 && outFile.isFile && outFile.length() > 10_000L) {
                BeatSyncLogger.log(LogTag.FFMPEG, "[#${track.index}] ✓ FFmpeg concluído em ${dtFf}ms -> ${outFile.length() / 1024}KB")
                NativePipelineResult(outFile, dtStream, dlMs, dtFf, kbPerSec)
            } else {
                BeatSyncLogger.log(LogTag.ERROR, "[#${track.index}] FFmpeg falhou (exit=$code, ${dtFf}ms): ${errOut.take(300)}")
                if (errOut.isNotBlank()) onLog("Aviso FFmpeg: ${errOut.take(140)}")
                null
            }
        }.onFailure { e ->
            BeatSyncLogger.log(LogTag.ERROR, "[#${track.index}] Exceção FFmpeg: ${e.message}")
        }.getOrNull()
    }

    suspend fun downloadTrack(
        track: TrackItem,
        settings: AppSettings,
        processId: String,
        onLog: (String) -> Unit = {},
        onProgress: (Float, String) -> Unit,
    ): Pair<String, String> {
        val tTrackTotal = System.currentTimeMillis()
        if (track.status == TrackStatus.EXISTS && !track.savedFilePath.isNullOrBlank() && !track.savedUri.isNullOrBlank()) {
            onLog("Já existe: ${track.savedFilePath}")
            onProgress(1f, "Já existe ✓")
            return track.savedFilePath to track.savedUri
        }
        val tExist = System.currentTimeMillis()
        val existing = checkAlreadyExists(track, settings)
        val dtExist = System.currentTimeMillis() - tExist
        if (existing != null) {
            BeatSyncLogger.log(LogTag.STORAGE, "[#${track.index}] Já existe (${dtExist}ms): ${existing.first}")
            onLog("Já existe: ${existing.first}")
            onProgress(1f, "Já existe ✓")
            return existing
        }

        val tResolveId = System.currentTimeMillis()
        val candidates: List<BeatSyncYtdl.ResolvedCandidate>
        val targetUrl = if (track.searchQuery != null) {
            onProgress(0.05f, "Localizando áudio oficial...")
            candidates = nativeYtdl.resolveCandidateTracks(track.title, track.artist, track.durationSec)
            val topVid = candidates.firstOrNull()?.videoId
            if (topVid != null) {
                onLog("✓ Faixa oficial localizada (id=$topVid)")
                "https://www.youtube.com/watch?v=$topVid"
            } else {
                track.searchQuery
            }
        } else {
            val directVid = BeatSyncYtdl.extractVideoId(track.sourceUrl)
            candidates = if (directVid != null) {
                listOf(BeatSyncYtdl.ResolvedCandidate(directVid, isArtTrack = false))
            } else emptyList()
            track.sourceUrl
        }
        val resolvedVid = candidates.firstOrNull()?.videoId
        val dtResolveId = System.currentTimeMillis() - tResolveId

        val workDir = getWorkDir()
        val jobToken = "track_${track.index}_${System.currentTimeMillis()}"
        val tempStem = File(workDir, jobToken).absolutePath
        val expectedTemp = File("$tempStem.${settings.format}")

        onLog("Iniciando: ${track.title}")
        BeatSyncLogger.log(
            LogTag.SYS,
            "[#${track.index}] Iniciando '${track.title} - ${track.artist}' (vid=$resolvedVid, fmt=${settings.format}, br=${settings.bitrate})",
        )

        // 1) Motor Principal: BeatSyncYtdl 100% Nativo em Kotlin (com failover automático entre candidatos!)
        if (candidates.isNotEmpty()) {
            try {
                val res = tryBeatSyncNativePipeline(
                    candidates = candidates,
                    track = track,
                    settings = settings,
                    workDir = workDir,
                    jobToken = jobToken,
                    onLog = onLog,
                    onProgress = onProgress,
                )
                if (res != null) {
                    onProgress(0.96f, "Salvando...")
                    val tSave = System.currentTimeMillis()
                    val savedPair = exportToPublicMusic(res.file, track, settings)
                    val dtSave = System.currentTimeMillis() - tSave
                    BeatSyncLogger.log(LogTag.STORAGE, "[#${track.index}] Gravado no armazenamento em ${dtSave}ms -> ${savedPair.first}")

                    var dtLrc = 0L
                    if (settings.downloadLyrics) {
                        val tLrc = System.currentTimeMillis()
                        onProgress(0.98f, "Buscando letra...")
                        if (fetchAndSaveLyrics(track, settings)) onLog("♪ Letra (.lrc) salva!")
                        dtLrc = System.currentTimeMillis() - tLrc
                    }
                    val totalMs = System.currentTimeMillis() - tTrackTotal
                    BeatSyncLogger.log(
                        LogTag.SUMMARY,
                        "[#${track.index}] '${track.title}' CONCLUÍDA (TURBO KOTLIN) em ${totalMs}ms | BuscaID=${dtResolveId}ms | Stream=${res.streamResolveMs}ms | CDN=${res.cdnDownloadMs}ms (${res.kbPerSec} KB/s) | FFmpeg=${res.ffmpegMs}ms | Salvar=${dtSave}ms" +
                            if (dtLrc > 0) " | Letra=${dtLrc}ms" else "",
                    )
                    onLog("⚡ Salvo em ${String.format(Locale.US, "%.1f", totalMs / 1000.0)}s: ${savedPair.first}")
                    onProgress(1f, "Salvo ✓")
                    return savedPair
                } else {
                    BeatSyncLogger.log(LogTag.FALLBACK, "[#${track.index}] Motor nativo retornou nulo -> acionando fallback yt-dlp Python!")
                    onLog("Usando fallback yt-dlp...")
                }
            } finally {
                workDir.listFiles()?.filter { it.name.startsWith(jobToken) }?.forEach {
                    runCatching { it.delete() }
                }
            }
        } else {
            BeatSyncLogger.log(LogTag.FALLBACK, "[#${track.index}] videoId não resolvido previamente -> usando yt-dlp Python")
        }

        // 2) Fallback (para SponsorBlock, cookies privados ou vídeos restritos): yt-dlp com cache habilitado
        val fmt = settings.format.lowercase(Locale.ROOT)
        val formatSelector = when (fmt) {
            "m4a" -> "bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]/bestaudio/best"
            "opus" -> "bestaudio[acodec=opus]/bestaudio/best"
            else -> "bestaudio[ext=m4a]/bestaudio/best"
        }
        val canStreamCopy = (fmt == "m4a" || fmt == "opus") && !settings.normalizeAudio

        val request = YoutubeDLRequest(targetUrl).apply {
            addOption("--force-ipv4")
            addOption("--no-check-certificates")
            addOption("--no-part")
            addOption("--no-mtime")
            addOption("--cache-dir", getYtDlpCacheDir().absolutePath)
            addOption("--concurrent-fragments", "4")
            addOption("--buffer-size", "16K")
            addOption("--socket-timeout", "15")
            addOption("-f", formatSelector)
            addOption("-x")
            addOption("--audio-format", fmt)
            if (!canStreamCopy) {
                addOption("--audio-quality", settings.bitrate.ifBlank { "192k" })
            }
            addOption("--add-metadata")
            if (settings.sponsorBlock) {
                addOption("--sponsorblock-remove", "music_offtopic,intro,outro,sponsor")
            }

            val ffArgs = mutableListOf<String>()
            if (!canStreamCopy && fmt == "mp3") {
                ffArgs.add("-q:a")
                ffArgs.add(lameVbrQualityFor(settings.bitrate))
            }
            if (settings.normalizeAudio) {
                ffArgs.add("-af")
                ffArgs.add("dynaudnorm=f=200:g=15:p=0.92")
            }
            if (ffArgs.isNotEmpty()) {
                addOption("--postprocessor-args", "ExtractAudio:${ffArgs.joinToString(" ")}")
            }

            if (settings.embedCover && fmt in listOf("mp3", "m4a", "flac", "opus")) {
                addOption("--embed-thumbnail")
            }
            addOption("--no-playlist")
            addOption("--retries", "3")
            addOption("--fragment-retries", "3")
            addOption("-o", "$tempStem.%(ext)s")
            if (settings.cookieFilePath.isNotBlank() && File(settings.cookieFilePath).isFile) {
                addOption("--cookies", settings.cookieFilePath)
            }
        }

        try {
            var lastLoggedPct = -10
            YoutubeDL.getInstance().execute(request, processId) { progress, _, line ->
                val cleanLine = line.trim()
                if (cleanLine.isNotEmpty()) {
                    val isProgressLine = cleanLine.startsWith("[download]") && "%" in cleanLine
                    if (!isProgressLine) {
                        onLog(cleanLine)
                    } else {
                        val pInt = progress.toInt()
                        if (pInt >= lastLoggedPct + 20 || pInt >= 100) {
                            lastLoggedPct = pInt
                            onLog(cleanLine)
                        }
                    }

                    val lower = cleanLine.lowercase(Locale.ROOT)
                    when {
                        "[extractaudio]" in lower || "converting" in lower -> {
                            onProgress(0.91f, "Convertendo ${settings.format.uppercase()}...")
                        }
                        "[embedthumbnail]" in lower || "thumbnail" in lower -> {
                            onProgress(0.94f, "Embutindo capa...")
                        }
                        "[metadata]" in lower -> {
                            onProgress(0.93f, "Gravando tags...")
                        }
                        progress >= 100f -> {
                            onProgress(0.90f, "Convertendo ${settings.format.uppercase()}...")
                        }
                        progress >= 0f -> {
                            val norm = (progress / 100f * 0.88f).coerceIn(0f, 0.88f)
                            onProgress(norm, "Baixando ${progress.toInt()}%")
                        }
                    }
                } else if (progress >= 0f) {
                    if (progress >= 100f) {
                        onProgress(0.90f, "Convertendo ${settings.format.uppercase()}...")
                    } else {
                        val norm = (progress / 100f * 0.88f).coerceIn(0f, 0.88f)
                        onProgress(norm, "Baixando ${progress.toInt()}%")
                    }
                }
            }

            val producedFile = if (expectedTemp.isFile) {
                expectedTemp
            } else {
                workDir.listFiles()?.firstOrNull {
                    it.isFile && it.name.startsWith(jobToken) && it.extension.equals(settings.format, ignoreCase = true)
                }
            } ?: throw IllegalStateException("Arquivo convertido não encontrado após o processamento.")

            onLog("Salvando (${producedFile.length() / (1024 * 1024)} MB)...")
            onProgress(0.96f, "Salvando...")
            val tSave = System.currentTimeMillis()
            val savedPair = exportToPublicMusic(producedFile, track, settings)
            val dtSave = System.currentTimeMillis() - tSave
            if (settings.downloadLyrics) {
                onProgress(0.98f, "Buscando letra...")
                val lrcSaved = fetchAndSaveLyrics(track, settings)
                if (lrcSaved) onLog("♪ Letra sincronizada (.lrc) salva!")
            }
            val totalMs = System.currentTimeMillis() - tTrackTotal
            BeatSyncLogger.log(
                LogTag.SUMMARY,
                "[#${track.index}] '${track.title}' CONCLUÍDA (FALLBACK YT-DLP PYTHON) em ${totalMs}ms (Salvar=${dtSave}ms)",
            )
            onLog("✓ Concluído: ${savedPair.first}")
            onProgress(1f, "Salvo ✓")
            return savedPair
        } finally {
            workDir.listFiles()?.filter { it.name.startsWith(jobToken) }?.forEach {
                runCatching { it.delete() }
            }
        }
    }

    private fun fetchAndSaveLyrics(track: TrackItem, settings: AppSettings): Boolean {
        return runCatching {
            val cleanTitle = TitleFormatter.cleanYouTubeTitle(track.title, track.artist).trim()
            val cleanArtist = track.artist.trim()
            if (cleanTitle.isBlank()) return@runCatching false

            val qTrack = URLEncoder.encode(cleanTitle, "UTF-8")
            val qArtist = URLEncoder.encode(cleanArtist, "UTF-8")
            val url = "https://lrclib.net/api/get?track_name=$qTrack&artist_name=$qArtist"

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BeatSync-Android/1.0")
                .build()

            val lrcText = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@runCatching false
                val json = JSONObject(body)
                json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    ?: json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            } ?: return@runCatching false

            val audioName = buildOutputFileName(track, settings)
            val lrcFileName = audioName.substringBeforeLast('.') + ".lrc"

            if (settings.customTreeUri.isNotBlank()) {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(settings.customTreeUri)) ?: return@runCatching false
                val targetDir = if (settings.folderByPlaylist && !track.playlistName.isNullOrBlank()) {
                    val safeFolder = TitleFormatter.sanitizeFileName(
                        TitleFormatter.standardizeTitle(track.playlistName, settings.titleCaseMode)
                    )
                    rootDoc.findFile(safeFolder) ?: rootDoc.createDirectory(safeFolder) ?: rootDoc
                } else {
                    rootDoc
                }
                targetDir.findFile(lrcFileName)?.delete()
                val outDoc = targetDir.createFile("application/octet-stream", lrcFileName) ?: return@runCatching false
                context.contentResolver.openOutputStream(outDoc.uri)?.use { out ->
                    out.write(lrcText.toByteArray(Charsets.UTF_8))
                }
                return@runCatching true
            }

            val relFolder = buildRelativeFolder(track, settings)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val filesUri = MediaStore.Files.getContentUri("external")
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, lrcFileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relFolder)
                }
                val uri = resolver.insert(filesUri, values) ?: return@runCatching false
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(lrcText.toByteArray(Charsets.UTF_8))
                }
                true
            } else {
                val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val sub = relFolder.removePrefix("${Environment.DIRECTORY_MUSIC}/")
                val targetDir = File(publicMusic, sub)
                if (!targetDir.exists()) targetDir.mkdirs()
                File(targetDir, lrcFileName).writeText(lrcText, Charsets.UTF_8)
                true
            }
        }.getOrDefault(false)
    }

    fun fetchSyncedLyricsLines(title: String, artist: String): List<LyricLine> {
        return runCatching {
            val cleanTitle = TitleFormatter.cleanYouTubeTitle(title, artist).trim()
            val cleanArtist = artist.trim()
            if (cleanTitle.isBlank()) return@runCatching emptyList()

            val qTrack = URLEncoder.encode(cleanTitle, "UTF-8")
            val qArtist = URLEncoder.encode(cleanArtist, "UTF-8")
            val req = Request.Builder()
                .url("https://lrclib.net/api/get?track_name=$qTrack&artist_name=$qArtist")
                .header("User-Agent", "BeatSync-Android/1.0")
                .build()

            val rawLrc = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    ?: json.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            } ?: return@runCatching emptyList()

            parseLrc(rawLrc)
        }.getOrDefault(emptyList())
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val tsRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]\s*(.*)""")
        val out = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val m = tsRegex.matchEntire(trimmed)
            if (m != null) {
                val min = m.groupValues[1].toIntOrNull() ?: 0
                val sec = m.groupValues[2].toIntOrNull() ?: 0
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toIntOrNull() ?: 0) * 100
                    2 -> (fracRaw.toIntOrNull() ?: 0) * 10
                    3 -> fracRaw.toIntOrNull() ?: 0
                    else -> 0
                }
                val text = m.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    out.add(LyricLine(timeMs = (min * 60 + sec) * 1000 + ms, text = text))
                }
            } else if (!trimmed.startsWith("[")) {
                out.add(LyricLine(timeMs = 0, text = trimmed))
            }
        }
        return out
    }

    fun trimAudioTrack(
        sourceUri: String,
        title: String,
        artist: String,
        startSec: Int,
        endSec: Int,
        settings: AppSettings,
    ): Pair<String, String> {
        require(endSec > startSec) { "O tempo final deve ser maior que o inicial." }

        val workDir = getWorkDir()
        val token = "trim_${System.currentTimeMillis()}"
        val inputTmp = File(workDir, "${token}_in.audio")
        val outputTmp = File(workDir, "${token}_out.mp3")

        try {
            val uri = Uri.parse(sourceUri)
            val path = uri.path
            if (uri.scheme == "file" && path != null) {
                File(path).copyTo(inputTmp, overwrite = true)
            } else {
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    inputTmp.outputStream().use { out -> inp.copyTo(out) }
                } ?: throw IllegalStateException("Não foi possível ler o arquivo de áudio.")
            }

            val ffEnv = findFfmpegBinary()
                ?: throw IllegalStateException("FFmpeg nativo ainda não foi inicializado.")

            val pb = ProcessBuilder(
                ffEnv.binary.absolutePath,
                "-nostdin",
                "-hide_banner",
                "-loglevel", "error",
                "-y",
                "-ss", startSec.toString(),
                "-to", endSec.toString(),
                "-i", inputTmp.absolutePath,
                "-vn",
                "-c:a", "libmp3lame",
                "-q:a", "3",
                outputTmp.absolutePath,
            )
            configureFfmpegProcess(pb, ffEnv)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val outText = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            if (code != 0 || !outputTmp.isFile || outputTmp.length() < 1024L) {
                throw IllegalStateException("Falha no recorte FFmpeg: ${outText.lines().lastOrNull().orEmpty()}")
            }

            val trimTrack = TrackItem(
                id = token,
                title = "Recorte - $title",
                artist = artist,
                sourceUrl = sourceUri,
                playlistName = "Recortes",
                index = 1,
            )
            return exportToPublicMusic(outputTmp, trimTrack, settings.copy(format = "mp3", playlistNumbering = false))
        } finally {
            runCatching { inputTmp.delete() }
            runCatching { outputTmp.delete() }
        }
    }

    /**
     * Autoteste de diagnóstico completo (sem salvar música na biblioteca):
     * Testa busca YTM, extração IOS_PRODUCER, velocidade CDN 4x Range e conversão FFmpeg no aparelho!
     */
    suspend fun runDiagnosticBenchmark(settings: AppSettings) {
        val tAll = System.currentTimeMillis()
        BeatSyncLogger.log(LogTag.SUMMARY, "=== INICIANDO AUTOTESTE DE BENCHMARK COMPLETO ===")

        // 1) Teste de busca Art Track no YouTube Music
        val t1 = System.currentTimeMillis()
        val vid = nativeYtdl.resolveBestVideoIdForTrack("Evidências", "Chitãozinho & Xororó", 279)
        val dt1 = System.currentTimeMillis() - t1
        if (vid == null) {
            BeatSyncLogger.log(LogTag.ERROR, "BENCHMARK [1/4] Falha ao buscar videoId no YouTube Music (${dt1}ms)")
            return
        }
        BeatSyncLogger.log(LogTag.SUMMARY, "BENCHMARK [1/4] Busca YTM OK -> vid=$vid em ${dt1}ms")

        // 2) Teste de extração de stream direto
        val t2 = System.currentTimeMillis()
        val stream = nativeYtdl.resolveDirectAudioStream(vid, preferOpus = settings.format == "opus")
        val dt2 = System.currentTimeMillis() - t2
        if (stream == null) {
            BeatSyncLogger.log(LogTag.ERROR, "BENCHMARK [2/4] Falha ao extrair stream direto em ${dt2}ms")
            return
        }
        BeatSyncLogger.log(LogTag.SUMMARY, "BENCHMARK [2/4] Stream direto OK (${stream.mimeType.substringBefore(';')} ${stream.bitrate / 1000}k, ${stream.contentLength / 1024}KB) em ${dt2}ms")

        // 3) Teste de download CDN paralelo real + conversão FFmpeg em arquivo temporário
        val workDir = getWorkDir()
        val tmpRaw = File(workDir, "bench_raw.m4a")
        val tmpOut = File(workDir, "bench_out.${settings.format}")
        try {
            val t3 = System.currentTimeMillis()
            val dlOk = nativeYtdl.downloadStreamParallel(stream, tmpRaw) {}
            val dt3 = (System.currentTimeMillis() - t3).coerceAtLeast(1L)
            if (!dlOk) {
                BeatSyncLogger.log(LogTag.ERROR, "BENCHMARK [3/4] Falha no download paralelo CDN (${dt3}ms)")
                return
            }
            val kbps = ((tmpRaw.length() / 1024.0) / (dt3 / 1000.0)).toInt()
            BeatSyncLogger.log(LogTag.SUMMARY, "BENCHMARK [3/4] Download CDN 4x Range OK: ${tmpRaw.length() / 1024}KB em ${dt3}ms ($kbps KB/s)")

            val ffEnv = findFfmpegBinary()
            if (ffEnv == null) {
                BeatSyncLogger.log(LogTag.ERROR, "BENCHMARK [4/4] Binário FFmpeg não encontrado!")
                return
            }
            val t4 = System.currentTimeMillis()
            val fmt = settings.format.lowercase(Locale.ROOT)
            val isCopy = (fmt == "m4a" && stream.isM4a && !settings.normalizeAudio)
            val cmd = mutableListOf(
                ffEnv.binary.absolutePath, "-nostdin", "-hide_banner", "-loglevel", "error", "-y",
                "-i", tmpRaw.absolutePath, "-vn",
            )
            if (isCopy) {
                cmd.addAll(listOf("-c:a", "copy"))
            } else {
                if (settings.normalizeAudio) cmd.addAll(listOf("-af", "dynaudnorm=f=200:g=15:p=0.92"))
                if (fmt == "mp3") cmd.addAll(listOf("-c:a", "libmp3lame", "-q:a", lameVbrQualityFor(settings.bitrate)))
                else if (fmt == "m4a") cmd.addAll(listOf("-c:a", "aac", "-b:a", "192k"))
                else cmd.addAll(listOf("-c:a", "libopus", "-b:a", "192k"))
            }
            cmd.add(tmpOut.absolutePath)
            val pb = ProcessBuilder(cmd)
            configureFfmpegProcess(pb, ffEnv)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            val err = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            val dt4 = System.currentTimeMillis() - t4
            if (code == 0 && tmpOut.isFile) {
                BeatSyncLogger.log(LogTag.SUMMARY, "BENCHMARK [4/4] FFmpeg ($fmt, copy=$isCopy, loudnorm=${settings.normalizeAudio}) OK -> ${tmpOut.length() / 1024}KB em ${dt4}ms")
            } else {
                BeatSyncLogger.log(LogTag.ERROR, "BENCHMARK [4/4] FFmpeg falhou (exit=$code, ${dt4}ms): $err")
            }

            val totalMs = System.currentTimeMillis() - tAll
            BeatSyncLogger.log(
                LogTag.SUMMARY,
                "=== BENCHMARK FINALIZADO em ${totalMs}ms (Busca=${dt1}ms | Stream=${dt2}ms | CDN=${dt3}ms [$kbps KB/s] | FFmpeg=${dt4}ms) ===",
            )
        } finally {
            runCatching { tmpRaw.delete() }
            runCatching { tmpOut.delete() }
        }
    }

    /**
     * Resolve em ~0.3s uma URL direta de streaming para ouvir prévia da música antes de baixar!
     */
    fun resolvePreviewStream(track: TrackItem, preferLowBandwidth: Boolean = false): DirectAudioStream? {
        val directVid = BeatSyncYtdl.extractVideoId(track.sourceUrl)
        if (directVid != null && track.searchQuery == null) {
            val directStream = nativeYtdl.resolveDirectAudioStream(directVid, preferOpus = preferLowBandwidth)
            if (directStream != null) return directStream
        }
        val candidates = nativeYtdl.resolveCandidateTracks(track.title, track.artist, track.durationSec)
        for (c in candidates) {
            if (c.videoId == directVid) continue
            val stream = nativeYtdl.resolveDirectAudioStream(c.videoId, preferOpus = preferLowBandwidth)
            if (stream != null) return stream
        }
        return null
    }

    fun cancelProcess(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    fun updateYtDlp(): String {
        val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
        return when (status) {
            YoutubeDL.UpdateStatus.DONE -> "yt-dlp atualizado com sucesso!"
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp já está na versão mais recente."
            else -> "Não foi possível verificar atualizações agora."
        }
    }

    companion object {
        fun estimateSizeMb(tracks: List<TrackItem>, format: String, bitrate: String): Double {
            val totalSec = tracks.sumOf { if (it.durationSec > 0) it.durationSec else 210 }
            val kbps = when (format.lowercase(Locale.ROOT)) {
                "flac" -> 900.0
                "wav" -> 1411.0
                else -> bitrate.removeSuffix("k").toDoubleOrNull() ?: 192.0
            }
            return (totalSec * kbps) / (8.0 * 1024.0) + (tracks.size * 0.15)
        }
    }
}
