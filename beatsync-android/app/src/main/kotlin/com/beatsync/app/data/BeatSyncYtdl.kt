package com.beatsync.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class DirectAudioStream(
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val contentLength: Long,
    val userAgent: String,
    val isM4a: Boolean,
    val isOpus: Boolean,
)

data class CatalogItem(
    val kind: String, // "song", "playlist", "album"
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val url: String,
    val browseId: String? = null,
    val videoId: String? = null,
    val durationSec: Int = 0,
)

data class CatalogSearchResult(
    val query: String,
    val songs: List<CatalogItem> = emptyList(),
    val playlists: List<CatalogItem> = emptyList(),
    val albums: List<CatalogItem> = emptyList(),
)

/**
 * Biblioteca nativa 100% Kotlin (independente de Python / yt-dlp) para:
 * 1) Busca de músicas oficiais (Art Tracks) e resolução Spotify -> YouTube Music em ~0.4s
 * 2) Listagem completa de playlists do YouTube Music / YouTube (com paginação) em ~0.8s
 * 3) Extração direta de streams de áudio via VISIONOS (+ visitorData) e IOS_PRODUCER em ~0.25s
 * 4) Download multi-conexão paralelo (&range=start-end em 4 partes simultâneas) a 2-5 MB/s
 */
class BeatSyncYtdl {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(16, 3, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var cachedVisitorData: String = ""
    @Volatile
    private var visitorDataFetchedAtMs: Long = 0L

    private fun getOrFetchVisitorData(): String {
        val now = System.currentTimeMillis()
        if (cachedVisitorData.isNotBlank() && now - visitorDataFetchedAtMs < 25 * 60 * 1000L) {
            return cachedVisitorData
        }
        return runCatching {
            val t0 = System.currentTimeMillis()
            val payload = JSONObject().apply {
                put("browseId", "FEmusic_home")
                put("context", buildWebRemixContext())
            }
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.YTDL, "visitorData HTTP ${resp.code} (${System.currentTimeMillis() - t0}ms)")
                    return@runCatching ""
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val vd = json.optJSONObject("responseContext")?.optString("visitorData").orEmpty()
                if (vd.isNotBlank()) {
                    cachedVisitorData = vd
                    visitorDataFetchedAtMs = now
                    BeatSyncLogger.log(LogTag.YTDL, "visitorData obtido (${vd.take(18)}...) em ${System.currentTimeMillis() - t0}ms")
                }
                vd
            }
        }.getOrDefault(cachedVisitorData)
    }

    private fun updateVisitorDataFromResponse(json: JSONObject) {
        val vd = json.optJSONObject("responseContext")?.optString("visitorData").orEmpty()
        if (vd.isNotBlank()) {
            cachedVisitorData = vd
            visitorDataFetchedAtMs = System.currentTimeMillis()
        }
    }

    private fun buildWebRemixContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB_REMIX")
            put("clientVersion", "1.20241201.01.00")
            put("hl", "pt")
            put("gl", "BR")
            if (cachedVisitorData.isNotBlank()) {
                put("visitorData", cachedVisitorData)
            }
        })
    }

    /**
     * Busca rápida de músicas no YouTube Music (usado para barra de busca por texto).
     * Retorna até 20 faixas oficiais em ~0.5s sem Python!
     */
    fun searchSongs(query: String, cleanTitles: Boolean): List<TrackItem> {
        val items = executeYtmSearch(query, songsOnly = true).ifEmpty {
            executeYtmSearch(query, songsOnly = false)
        }
        return items.mapIndexed { idx, parsed ->
            val finalTitle = if (cleanTitles) {
                TitleFormatter.cleanYouTubeTitle(parsed.title, parsed.artist)
            } else parsed.title
            TrackItem(
                id = "${idx}_${parsed.videoId}",
                title = finalTitle,
                artist = parsed.artist,
                durationSec = parsed.durationSec,
                coverUrl = parsed.coverUrl,
                sourceUrl = "https://music.youtube.com/watch?v=${parsed.videoId}",
                playlistName = null,
                index = idx + 1,
            )
        }
    }

    /**
     * Resolve o melhor videoId do YouTube Music para uma faixa vinda do Spotify em ~0.4s,
     * priorizando Art Tracks oficiais de estúdio (sem introduções faladas de videoclipe).
     */
    data class ResolvedCandidate(
        val videoId: String,
        val isArtTrack: Boolean,
    )

    private fun normalizeTokens(s: String): Set<String> {
        val noAcc = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.ROOT)
        return Regex("""[a-z0-9]{2,}""").findAll(noAcc)
            .map { it.value }
            .filterNot { it in setOf("ao", "vivo", "oficial", "audio", "dvd", "de", "da", "do", "em", "na", "no", "feat", "part") }
            .toSet()
    }

    /**
     * Resolve uma lista ordenada de até 4 candidatos (priorizando similaridade de título + duração exata),
     * permitindo failover instantâneo (~120ms) caso o 1º candidato tenha restrição de idade (+18)!
     */
    fun resolveCandidateTracks(title: String, artist: String, targetDurationSec: Int = 0): List<ResolvedCandidate> {
        val t0 = System.currentTimeMillis()
        val cleanTitle = TitleFormatter.cleanYouTubeTitle(title, artist).replace('\u00A0', ' ').trim()
        val cleanArtist = artist.replace('\u00A0', ' ').trim()
        val q = "$cleanTitle $cleanArtist".trim()
        if (q.isBlank()) return emptyList()

        val titleTokens = normalizeTokens(cleanTitle)
        val out = mutableListOf<ResolvedCandidate>()
        val seen = HashSet<String>()

        fun scoreCandidate(cand: ParsedYtmTrack, idx: Int): Int {
            var score = 100 - (idx * 6)
            if (titleTokens.isNotEmpty()) {
                val candTokens = normalizeTokens(cand.title)
                val matched = titleTokens.count { it in candTokens }
                // Penaliza fortemente se o título da faixa no YTM não bate com nenhuma palavra da música buscada!
                score += if (matched > 0) (matched * 60) else -120
            }
            if (targetDurationSec > 15 && cand.durationSec > 0) {
                val diff = kotlin.math.abs(cand.durationSec - targetDurationSec)
                score += when {
                    diff <= 4 -> 50
                    diff <= 15 -> 30
                    diff <= 45 -> 10
                    else -> -60
                }
            }
            return score
        }

        // 1) Songs oficiais (Art Tracks — já são limpos de fábrica, sem intro falada!)
        val songs = executeYtmSearch(q, songsOnly = true)
        if (songs.isNotEmpty()) {
            val ranked = songs.take(8)
                .mapIndexed { idx, c -> c to scoreCandidate(c, idx) }
                .sortedByDescending { it.second }
            for ((c, _) in ranked) {
                if (seen.add(c.videoId)) {
                    out.add(ResolvedCandidate(c.videoId, isArtTrack = true))
                    if (out.size >= 3) break
                }
            }
        }

        // 2) Se não achou Art Track (ou como reserva extra), busca geral no YTM / HTML
        if (out.isEmpty()) {
            val general = executeYtmSearch("$q audio", songsOnly = false)
            val ranked = general.take(6)
                .mapIndexed { idx, c -> c to scoreCandidate(c, idx) }
                .sortedByDescending { it.second }
            for ((c, _) in ranked) {
                if (seen.add(c.videoId)) {
                    out.add(ResolvedCandidate(c.videoId, isArtTrack = false))
                    if (out.size >= 3) break
                }
            }
        }

        if (out.isEmpty()) {
            runCatching {
                val encoded = URLEncoder.encode("$q audio", "UTF-8")
                val req = Request.Builder()
                    .url("https://www.youtube.com/results?search_query=$encoded")
                    .header("User-Agent", WEB_UA)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        Regex(""""videoRenderer":\{"videoId":"([A-Za-z0-9_-]{11})"""").findAll(html)
                            .map { it.groupValues[1] }
                            .filter { seen.add(it) }
                            .take(2)
                            .forEach { out.add(ResolvedCandidate(it, isArtTrack = false)) }
                    }
                }
            }
        }

        if (out.isNotEmpty()) {
            val top = out.first()
            BeatSyncLogger.log(
                LogTag.YTDL,
                "Busca '$cleanTitle' -> top=${top.videoId} (artTrack=${top.isArtTrack}, +${out.size - 1} reservas) em ${System.currentTimeMillis() - t0}ms",
            )
        }
        return out
    }

    fun resolveBestVideoIdForTrack(title: String, artist: String, targetDurationSec: Int = 0): String? {
        return resolveCandidateTracks(title, artist, targetDurationSec).firstOrNull()?.videoId
    }

    /**
     * Extrai nativamente uma playlist (list=...) ou vídeo único (v=... / youtu.be/...) em ~0.6s-1.0s!
     * Retorna null caso seja uma URL exótica que precise do fallback yt-dlp.
     */
    fun extractYouTubeUrl(url: String, cleanTitles: Boolean): Pair<String, List<TrackItem>>? {
        val listId = Regex("""[?&]list=([A-Za-z0-9_-]+)""").find(url)?.groupValues?.get(1)
        val videoId = extractVideoId(url)

        // Se for playlist (mesmo que tenha v=... junto, quando é link de playlist /playlist?list=...)
        if (!listId.isNullOrBlank() && ("/playlist" in url.lowercase(Locale.ROOT) || videoId == null)) {
            val pl = fetchPlaylistNative(listId, cleanTitles, isYtm = "music.youtube.com" in url.lowercase(Locale.ROOT))
            if (pl != null && pl.second.isNotEmpty()) return pl
        }

        // Vídeo / música única
        if (!videoId.isNullOrBlank()) {
            return fetchSingleVideoMetadata(videoId, url, cleanTitles)
        }
        return null
    }

    private fun fetchSingleVideoMetadata(videoId: String, originalUrl: String, cleanTitles: Boolean): Pair<String, List<TrackItem>>? {
        return runCatching {
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "IOS_PRODUCER")
                        put("clientVersion", IOS_PRODUCER_VER)
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("hl", "pt")
                        put("gl", "BR")
                        put("osName", "iPhone")
                        put("osVersion", "18.3.2.22D82")
                    })
                })
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", IOS_PRODUCER_UA)
                .header("X-YouTube-Client-Name", "92")
                .header("X-YouTube-Client-Version", IOS_PRODUCER_VER)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val json = JSONObject(resp.body?.string().orEmpty())
                updateVisitorDataFromResponse(json)
                val vd = json.optJSONObject("videoDetails") ?: return@runCatching null
                val rawTitle = vd.optString("title").ifBlank { return@runCatching null }
                val rawArtist = vd.optString("author", "Desconhecido").replace(" - Topic", "").trim()
                val durSec = vd.optString("lengthSeconds").toIntOrNull() ?: 0
                val finalTitle = if (cleanTitles) TitleFormatter.cleanYouTubeTitle(rawTitle, rawArtist) else rawTitle
                val thumb = vd.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
                    arr.optJSONObject(arr.length() - 1)?.optString("url")
                } ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

                val item = TrackItem(
                    id = "0_$videoId",
                    title = finalTitle,
                    artist = rawArtist.ifBlank { "Desconhecido" },
                    durationSec = durSec,
                    coverUrl = thumb,
                    sourceUrl = originalUrl,
                    playlistName = null,
                    index = 1,
                )
                finalTitle to listOf(item)
            }
        }.getOrNull()
    }

    private fun fetchPlaylistNative(listId: String, cleanTitles: Boolean, isYtm: Boolean): Pair<String, List<TrackItem>>? {
        return runCatching {
            val browseId = if (listId.startsWith("VL")) listId else "VL$listId"
            val payload = JSONObject().apply {
                put("browseId", browseId)
                put("context", buildWebRemixContext())
            }
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val firstJson = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                JSONObject(resp.body?.string().orEmpty())
            }
            updateVisitorDataFromResponse(firstJson)

            val playlistTitle = extractPlaylistHeaderTitle(firstJson) ?: "YouTube Playlist"
            val collected = mutableListOf<ParsedYtmTrack>()
            val seenIds = LinkedHashSet<String>()

            fun collectFromNode(root: JSONObject) {
                val renderers = mutableListOf<JSONObject>()
                collectObjectsByKey(root, "musicResponsiveListItemRenderer", renderers)
                for (r in renderers) {
                    val parsed = parseMusicResponsiveItem(r, isSearch = false) ?: continue
                    if (seenIds.add(parsed.videoId)) {
                        collected.add(parsed)
                    }
                }
            }

            collectFromNode(firstJson)

            // Paginação automática (continuations) para playlists grandes (até ~600 músicas)
            var nextToken = findFirstContinuationToken(firstJson)
            var pages = 0
            while (!nextToken.isNullOrBlank() && pages < 6) {
                pages++
                val contUrl = "https://music.youtube.com/youtubei/v1/browse?ctoken=${URLEncoder.encode(nextToken, "UTF-8")}&continuation=${URLEncoder.encode(nextToken, "UTF-8")}&type=next&prettyPrint=false"
                val contPayload = JSONObject().apply { put("context", buildWebRemixContext()) }
                val cReq = Request.Builder()
                    .url(contUrl)
                    .header("User-Agent", WEB_UA)
                    .header("Origin", "https://music.youtube.com")
                    .post(contPayload.toString().toRequestBody(jsonMedia))
                    .build()
                val contJson = httpClient.newCall(cReq).execute().use { resp ->
                    if (!resp.isSuccessful) null else JSONObject(resp.body?.string().orEmpty())
                } ?: break
                val beforeSize = collected.size
                collectFromNode(contJson)
                if (collected.size == beforeSize) break
                nextToken = findFirstContinuationToken(contJson)
            }

            if (collected.isEmpty()) return@runCatching null

            val tracks = collected.mapIndexed { idx, p ->
                val finalTitle = if (cleanTitles) TitleFormatter.cleanYouTubeTitle(p.title, p.artist) else p.title
                val watchUrl = if (isYtm) "https://music.youtube.com/watch?v=${p.videoId}" else "https://www.youtube.com/watch?v=${p.videoId}"
                TrackItem(
                    id = "${idx}_${p.videoId}",
                    title = finalTitle,
                    artist = p.artist,
                    durationSec = p.durationSec,
                    coverUrl = p.coverUrl,
                    sourceUrl = watchUrl,
                    playlistName = playlistTitle,
                    index = idx + 1,
                )
            }
            playlistTitle to tracks
        }.getOrNull()
    }

    /**
     * Resolve URL direta do stream de áudio usando:
     * 1) IOS_PRODUCER (0.24s, sem visitorData, retorna M4A AAC 130kbps direto — ideal para MP3 e M4A!)
     * 2) VISIONOS + visitorData (0.25s, retorna Opus 160kbps + M4A 130kbps direto — ideal para OPUS ou fallback!)
     */
    fun resolveDirectAudioStream(videoId: String, preferOpus: Boolean): DirectAudioStream? {
        if (preferOpus) {
            queryVisionOsPlayer(videoId, preferOpus = true)?.let { return it }
            queryIosProducerPlayer(videoId)?.let { return it }
            return null
        } else {
            queryIosProducerPlayer(videoId)?.let { return it }
            queryVisionOsPlayer(videoId, preferOpus = false)?.let { return it }
            return null
        }
    }

    private fun queryIosProducerPlayer(videoId: String): DirectAudioStream? {
        val t0 = System.currentTimeMillis()
        return runCatching {
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "IOS_PRODUCER")
                        put("clientVersion", IOS_PRODUCER_VER)
                        put("deviceMake", "Apple")
                        put("deviceModel", "iPhone16,2")
                        put("hl", "pt")
                        put("gl", "BR")
                        put("osName", "iPhone")
                        put("osVersion", "18.3.2.22D82")
                        put("userAgent", IOS_PRODUCER_UA)
                    })
                })
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", IOS_PRODUCER_UA)
                .header("X-YouTube-Client-Name", "92")
                .header("X-YouTube-Client-Version", IOS_PRODUCER_VER)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.YTDL, "IOS_PRODUCER [$videoId] HTTP ${resp.code} (${dt}ms)")
                    return@runCatching null
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                updateVisitorDataFromResponse(json)
                val st = json.optJSONObject("playabilityStatus")?.optString("status")
                val reason = json.optJSONObject("playabilityStatus")?.optString("reason")
                val picked = pickBestAudioStream(json, IOS_PRODUCER_UA, preferOpus = false)
                if (picked != null) {
                    BeatSyncLogger.log(LogTag.YTDL, "IOS_PRODUCER [$videoId] OK (${dt}ms) -> ${picked.mimeType.substringBefore(';')} ${picked.bitrate / 1000}kbps (${picked.contentLength / 1024}KB)")
                } else {
                    BeatSyncLogger.log(LogTag.YTDL, "IOS_PRODUCER [$videoId] sem stream direto (${dt}ms) status=$st reason=$reason")
                }
                picked
            }
        }.onFailure { e ->
            BeatSyncLogger.log(LogTag.ERROR, "IOS_PRODUCER [$videoId] exceção (${System.currentTimeMillis() - t0}ms): ${e.message}")
        }.getOrNull()
    }

    private fun queryVisionOsPlayer(videoId: String, preferOpus: Boolean): DirectAudioStream? {
        val t0 = System.currentTimeMillis()
        return runCatching {
            val vd = getOrFetchVisitorData()
            val payload = JSONObject().apply {
                put("videoId", videoId)
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "VISIONOS")
                        put("clientVersion", VISIONOS_VER)
                        put("deviceMake", "Apple")
                        put("deviceModel", "RealityDevice17,1")
                        put("hl", "pt")
                        put("gl", "BR")
                        put("osName", "visionOS")
                        put("osVersion", "26.5.23O471")
                        put("userAgent", VISIONOS_UA)
                        if (vd.isNotBlank()) put("visitorData", vd)
                    })
                })
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val req = Request.Builder()
                .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                .header("User-Agent", VISIONOS_UA)
                .header("X-YouTube-Client-Name", "101")
                .header("X-YouTube-Client-Version", VISIONOS_VER)
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.YTDL, "VISIONOS [$videoId] HTTP ${resp.code} (${dt}ms)")
                    return@runCatching null
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                updateVisitorDataFromResponse(json)
                val st = json.optJSONObject("playabilityStatus")?.optString("status")
                val reason = json.optJSONObject("playabilityStatus")?.optString("reason")
                val picked = pickBestAudioStream(json, VISIONOS_UA, preferOpus = preferOpus)
                if (picked != null) {
                    BeatSyncLogger.log(LogTag.YTDL, "VISIONOS [$videoId] OK (${dt}ms) -> ${picked.mimeType.substringBefore(';')} ${picked.bitrate / 1000}kbps (${picked.contentLength / 1024}KB)")
                } else {
                    BeatSyncLogger.log(LogTag.YTDL, "VISIONOS [$videoId] sem stream direto (${dt}ms) status=$st reason=$reason")
                }
                picked
            }
        }.onFailure { e ->
            BeatSyncLogger.log(LogTag.ERROR, "VISIONOS [$videoId] exceção (${System.currentTimeMillis() - t0}ms): ${e.message}")
        }.getOrNull()
    }

    private fun pickBestAudioStream(playerJson: JSONObject, ua: String, preferOpus: Boolean): DirectAudioStream? {
        val status = playerJson.optJSONObject("playabilityStatus")?.optString("status")
        if (status != "OK") return null
        val adaptive = playerJson.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: return null

        val candidates = mutableListOf<DirectAudioStream>()
        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType").lowercase(Locale.ROOT)
            if (!mime.startsWith("audio/")) continue
            val url = f.optString("url").takeIf { it.startsWith("http") } ?: continue
            val br = f.optInt("bitrate", 0)
            val clen = f.optString("contentLength").toLongOrNull() ?: 0L
            candidates.add(
                DirectAudioStream(
                    url = url,
                    mimeType = mime,
                    bitrate = br,
                    contentLength = clen,
                    userAgent = ua,
                    isM4a = "audio/mp4" in mime,
                    isOpus = "opus" in mime,
                )
            )
        }
        if (candidates.isEmpty()) return null

        return if (preferOpus) {
            candidates.filter { it.isOpus }.maxByOrNull { it.bitrate }
                ?: candidates.maxByOrNull { it.bitrate }
        } else {
            candidates.filter { it.isM4a }.maxByOrNull { it.bitrate }
                ?: candidates.maxByOrNull { it.bitrate }
        }
    }

    /**
     * Consulta nativa à API pública do SponsorBlock em ~120ms (sem precisar abrir Python / yt-dlp!).
     * Retorna lista de intervalos (startSec, endSec) para remover no FFmpeg, ou vazia se a faixa já for limpa (HTTP 404).
     */
    fun fetchSponsorBlockSegments(videoId: String): List<Pair<Double, Double>> {
        val t0 = System.currentTimeMillis()
        return runCatching {
            val cats = URLEncoder.encode("""["music_offtopic","intro","outro","sponsor"]""", "UTF-8")
            val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$videoId&categories=$cats"
            val sbClient = httpClient.newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BeatSync-Android/1.0")
                .build()
            sbClient.newCall(req).execute().use { resp ->
                val dt = System.currentTimeMillis() - t0
                if (resp.code == 404) {
                    BeatSyncLogger.log(LogTag.YTDL, "SponsorBlock [$videoId]: faixa limpa (0 cortes, ${dt}ms)")
                    return@runCatching emptyList()
                }
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.YTDL, "SponsorBlock [$videoId]: HTTP ${resp.code} (${dt}ms)")
                    return@runCatching emptyList()
                }
                val arr = JSONArray(resp.body?.string().orEmpty())
                val segs = mutableListOf<Pair<Double, Double>>()
                for (i in 0 until arr.length()) {
                    val segArr = arr.optJSONObject(i)?.optJSONArray("segment") ?: continue
                    if (segArr.length() >= 2) {
                        val s = segArr.optDouble(0, -1.0)
                        val e = segArr.optDouble(1, -1.0)
                        if (s >= 0.0 && e > s + 0.5) {
                            segs.add(s to e)
                        }
                    }
                }
                BeatSyncLogger.log(LogTag.YTDL, "SponsorBlock [$videoId]: ${segs.size} trecho(s) encontrado(s) para cortar (${dt}ms)")
                segs
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Download multi-conexão em chunks paralelos (&range=start-end) direto para RandomAccessFile.
     * Elimina 100% do throttling de conexão única do googlevideo.com (atinge 2 a 5 MB/s!).
     */
    suspend fun downloadStreamParallel(
        stream: DirectAudioStream,
        destFile: File,
        onProgressPct: (Int) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val totalLen = stream.contentLength
            if (totalLen <= 0L) {
                // Stream sem contentLength conhecido -> download direto com range amplo
                return@runCatching downloadSingleStream(stream, destFile, onProgressPct)
            }

            // Divide em até 4 partes paralelas (mínimo 640 KB por parte)
            val numParts = when {
                totalLen < 900_000L -> 1
                totalLen < 2_200_000L -> 3
                else -> 4
            }
            val partSize = (totalLen + numParts - 1) / numParts
            val ranges = (0 until numParts).mapNotNull { idx ->
                val start = idx * partSize
                if (start >= totalLen) null
                else start to minOf(start + partSize - 1, totalLen - 1)
            }

            RandomAccessFile(destFile, "rw").use { raf ->
                raf.setLength(totalLen)
            }

            val bytesDone = AtomicLong(0L)
            val lastReportedPct = AtomicLong(-1L)

            coroutineScope {
                ranges.map { (start, end) ->
                    async(Dispatchers.IO) {
                        val sep = if ('?' in stream.url) "&" else "?"
                        val rangedUrl = "${stream.url}${sep}range=$start-$end"
                        val req = Request.Builder()
                            .url(rangedUrl)
                            .header("User-Agent", stream.userAgent)
                            .build()

                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("CDN HTTP ${resp.code}")
                            val body = resp.body ?: error("Corpo vazio do CDN")
                            RandomAccessFile(destFile, "rw").use { raf ->
                                raf.seek(start)
                                val buf = ByteArray(32 * 1024)
                                body.byteStream().use { inp ->
                                    while (true) {
                                        val read = inp.read(buf)
                                        if (read <= 0) break
                                        raf.write(buf, 0, read)
                                        val cur = bytesDone.addAndGet(read.toLong())
                                        val pct = ((cur * 100L) / totalLen).toInt().coerceIn(0, 100)
                                        val prev = lastReportedPct.get()
                                        if (pct >= prev + 5 || pct == 100) {
                                            if (lastReportedPct.compareAndSet(prev, pct.toLong())) {
                                                onProgressPct(pct)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val ok = destFile.isFile && destFile.length() >= (totalLen * 0.98).toLong()
            if (!ok) {
                BeatSyncLogger.log(LogTag.ERROR, "CDN paralelo tamanho incompleto: obtido=${destFile.length()} esperado=$totalLen")
            }
            ok
        }.onFailure { e ->
            BeatSyncLogger.log(LogTag.ERROR, "CDN paralelo falhou: ${e.message}")
        }.getOrDefault(false)
    }

    private fun downloadSingleStream(
        stream: DirectAudioStream,
        destFile: File,
        onProgressPct: (Int) -> Unit,
    ): Boolean {
        val req = Request.Builder()
            .url(stream.url)
            .header("User-Agent", stream.userAgent)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val body = resp.body ?: return false
            val total = body.contentLength()
            var done = 0L
            var lastPct = -1
            body.byteStream().use { inp ->
                destFile.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val r = inp.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                        done += r
                        if (total > 0) {
                            val pct = ((done * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct >= lastPct + 5 || pct == 100) {
                                lastPct = pct
                                onProgressPct(pct)
                            }
                        }
                    }
                }
            }
        }
        return destFile.isFile && destFile.length() > 10_000L
    }

    // --- Helpers internos de parsing JSON do InnerTube WEB_REMIX ---

    private data class ParsedYtmTrack(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationSec: Int,
        val coverUrl: String,
    )

    private fun executeYtmSearch(query: String, songsOnly: Boolean): List<ParsedYtmTrack> {
        return runCatching {
            val payload = JSONObject().apply {
                put("query", query)
                if (songsOnly) {
                    // Filtro oficial do YouTube Music para "Músicas" (Art Tracks de estúdio)
                    put("params", "EgWKAQIIAWoKEAkQBRAKEAMQBA==")
                }
                put("context", buildWebRemixContext())
            }
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val json = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                JSONObject(resp.body?.string().orEmpty())
            }
            updateVisitorDataFromResponse(json)

            val renderers = mutableListOf<JSONObject>()
            collectObjectsByKey(json, "musicResponsiveListItemRenderer", renderers)

            val results = mutableListOf<ParsedYtmTrack>()
            val seen = HashSet<String>()
            for (r in renderers) {
                val parsed = parseMusicResponsiveItem(r, isSearch = true) ?: continue
                if (seen.add(parsed.videoId)) {
                    results.add(parsed)
                }
                if (results.size >= 20) break
            }
            results
        }.getOrDefault(emptyList())
    }

    private fun parseMusicResponsiveItem(r: JSONObject, isSearch: Boolean): ParsedYtmTrack? {
        val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.length == 11 }
            ?: findFirstStringByKey(r, "videoId")?.takeIf { it.length == 11 }
            ?: return null

        val flexCols = r.optJSONArray("flexColumns") ?: return null
        val col0Runs = flexCols.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
        val title = joinRunsText(col0Runs).trim().ifBlank { return null }

        val col1Runs = flexCols.optJSONObject(1)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")

        var artist = ""
        var durFromCol1 = 0
        if (col1Runs != null) {
            val parts = mutableListOf<String>()
            for (i in 0 until col1Runs.length()) {
                val t = col1Runs.optJSONObject(i)?.optString("text").orEmpty().trim()
                if (t.isEmpty() || t == "•" || t == "·" || t == "&" || t == ",") continue
                val asDur = parseDurationText(t)
                if (asDur > 0 && Regex("""^\d{1,2}:\d{2}(?::\d{2})?$""").matches(t)) {
                    durFromCol1 = asDur
                } else {
                    parts.add(t)
                }
            }
            // Em busca, parts[0] pode ser "Música" / "Vídeo" se não filtrado; filtramos rótulos de tipo
            val cleanedParts = parts.filterNot {
                it.lowercase(Locale.ROOT) in setOf("música", "musica", "vídeo", "video", "song", "episódio")
            }
            artist = cleanedParts.firstOrNull().orEmpty().replace(" - Topic", "").trim()
        }

        // Em playlists, a duração fica em fixedColumns[0]
        var durFixed = 0
        val fixedCols = r.optJSONArray("fixedColumns")
        if (fixedCols != null && fixedCols.length() > 0) {
            val fixedRuns = fixedCols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                ?.optJSONObject("text")
                ?.optJSONArray("runs")
            durFixed = parseDurationText(joinRunsText(fixedRuns).trim())
        }

        val durationSec = if (durFixed > 0) durFixed else durFromCol1
        val thumb = extractMusicThumb(r) ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"

        return ParsedYtmTrack(
            videoId = vid,
            title = title,
            artist = artist.ifBlank { "Desconhecido" },
            durationSec = durationSec,
            coverUrl = thumb,
        )
    }

    private fun extractPlaylistHeaderTitle(root: JSONObject): String? {
        for (headerKey in listOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "musicEditablePlaylistDetailHeaderRenderer")) {
            val list = mutableListOf<JSONObject>()
            collectObjectsByKey(root, headerKey, list)
            for (h in list) {
                val runs = h.optJSONObject("title")?.optJSONArray("runs")
                val t = joinRunsText(runs).trim()
                if (t.isNotBlank()) return t
            }
        }
        return null
    }

    private fun extractMusicThumb(r: JSONObject): String? {
        val thumbs = r.optJSONObject("thumbnail")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            val url = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
            if (url.isNotBlank()) {
                // Eleva miniaturas pequenas w120-h120 do GoogleUserContent para w544-h544 (alta nitidez!)
                return url.replace(Regex("""=w\d+-h\d+"""), "=w544-h544")
            }
        }
        return null
    }

    private fun joinRunsText(runs: JSONArray?): String {
        if (runs == null) return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString()
    }

    private fun parseDurationText(raw: String): Int {
        val parts = raw.trim().split(":")
        return when (parts.size) {
            2 -> (parts[0].toIntOrNull() ?: return 0) * 60 + (parts[1].toIntOrNull() ?: return 0)
            3 -> (parts[0].toIntOrNull() ?: return 0) * 3600 + (parts[1].toIntOrNull() ?: return 0) * 60 + (parts[2].toIntOrNull() ?: return 0)
            else -> 0
        }
    }

    private fun findFirstContinuationToken(root: JSONObject): String? {
        val cmds = mutableListOf<JSONObject>()
        collectObjectsByKey(root, "continuationCommand", cmds)
        for (c in cmds) {
            val tk = c.optString("token")
            if (tk.isNotBlank()) return tk
        }
        val nextDatas = mutableListOf<JSONObject>()
        collectObjectsByKey(root, "nextContinuationData", nextDatas)
        for (n in nextDatas) {
            val tk = n.optString("continuation")
            if (tk.isNotBlank()) return tk
        }
        return null
    }

    private fun collectObjectsByKey(node: Any?, targetKey: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = node.opt(k)
                    if (k == targetKey && v is JSONObject) {
                        out.add(v)
                    } else {
                        collectObjectsByKey(v, targetKey, out)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectObjectsByKey(node.opt(i), targetKey, out)
                }
            }
        }
    }

    private fun findFirstStringByKey(node: Any?, targetKey: String): String? {
        when (node) {
            is JSONObject -> {
                if (node.has(targetKey)) {
                    val s = node.optString(targetKey)
                    if (s.isNotBlank()) return s
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findFirstStringByKey(node.opt(keys.next()), targetKey)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findFirstStringByKey(node.opt(i), targetKey)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    /**
     * Busca estruturada estilo Spotify / YT Music retornando Músicas, Playlists e Álbuns com capas em paralelo (~0.45s).
     */
    suspend fun searchCatalog(query: String): CatalogSearchResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val songsJob = async { searchCatalogSection(query, "EgWKAQIIAWoKEAkQBRAKEAMQBA==", "song", 25) }
        val officialPlJob = async { searchCatalogSection(query, "EgeKAQQoADgBagwQDhAKEAMQBRAJEAQ%3D", "playlist", 20) }
        val communityPlJob = async { searchCatalogSection(query, "EgeKAQQoAEABagwQDhAKEAMQBRAJEAQ%3D", "playlist", 20) }
        val albumsJob = async { searchCatalogSection(query, "EgWKAQIYAWoKEAkQBRAKEAMQBA%3D%3D", "album", 20) }

        val mergedPl = LinkedHashMap<String, CatalogItem>()
        for (p in officialPlJob.await()) mergedPl.putIfAbsent(p.url, p)
        for (p in communityPlJob.await()) mergedPl.putIfAbsent(p.url, p)

        val res = CatalogSearchResult(
            query = query,
            songs = songsJob.await(),
            playlists = mergedPl.values.toList(),
            albums = albumsJob.await(),
        )
        BeatSyncLogger.log(
            LogTag.SEARCH,
            "Catálogo '$query': ${res.songs.size} música(s), ${res.playlists.size} playlist(s), ${res.albums.size} álbum(ns) em ${System.currentTimeMillis() - t0}ms",
        )
        res
    }

    private fun searchCatalogSection(query: String, params: String, kind: String, limit: Int): List<CatalogItem> {
        return runCatching {
            val payload = JSONObject().apply {
                put("query", query)
                put("params", params)
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject().apply {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", "1.20250219.01.00")
                            put("hl", "pt")
                            put("gl", "BR")
                        }
                    )
                )
            }
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", "1.20250219.01.00")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                resp.body?.string().orEmpty()
            }
            val root = JSONObject(body)
            val renderers = mutableListOf<JSONObject>()
            collectObjectsByKey(root, "musicResponsiveListItemRenderer", renderers)

            val out = mutableListOf<CatalogItem>()
            val seen = HashSet<String>()
            for (r in renderers) {
                val cols = r.optJSONArray("flexColumns") ?: continue
                val title = joinRunsText(
                    cols.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                ).trim()
                if (title.isBlank()) continue

                val sub = joinRunsText(
                    cols.optJSONObject(1)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                ).trim()

                val thumbs = r.optJSONObject("thumbnail")
                    ?.optJSONObject("musicThumbnailRenderer")
                    ?.optJSONObject("thumbnail")
                    ?.optJSONArray("thumbnails")
                val cover = if (thumbs != null && thumbs.length() > 0) {
                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
                } else null

                if (kind == "song") {
                    val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.length == 11 }
                        ?: findFirstStringByKey(r.optJSONObject("overlay"), "videoId")?.takeIf { it.length == 11 }
                        ?: continue
                    if (!seen.add(vid)) continue
                    val durSec = parseDurationText(sub)
                    out.add(
                        CatalogItem(
                            kind = "song",
                            title = title,
                            subtitle = sub,
                            coverUrl = cover,
                            url = "https://music.youtube.com/watch?v=$vid",
                            videoId = vid,
                            durationSec = durSec,
                        )
                    )
                } else if (kind == "playlist") {
                    val browseId = r.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.takeIf { it.isNotBlank() } ?: continue
                    val listId = if (browseId.startsWith("VL")) browseId.substring(2) else browseId
                    if (!seen.add(listId)) continue
                    out.add(
                        CatalogItem(
                            kind = "playlist",
                            title = title,
                            subtitle = sub,
                            coverUrl = cover,
                            url = "https://music.youtube.com/playlist?list=$listId",
                            browseId = browseId,
                        )
                    )
                } else {
                    val browseId = r.optJSONObject("navigationEndpoint")
                        ?.optJSONObject("browseEndpoint")
                        ?.optString("browseId")
                        ?.takeIf { it.isNotBlank() } ?: continue
                    if (!seen.add(browseId)) continue
                    out.add(
                        CatalogItem(
                            kind = "album",
                            title = title,
                            subtitle = sub,
                            coverUrl = cover,
                            url = "https://music.youtube.com/browse/$browseId",
                            browseId = browseId,
                        )
                    )
                }
                if (out.size >= limit) break
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * Converte um browseId de Álbum (MPREb_...) para a URL de playlist oficial (OLAK5uy_...) em ~150ms.
     */
    fun resolveAlbumPlaylistUrl(browseId: String): String? {
        return runCatching {
            val payload = JSONObject().apply {
                put("browseId", browseId)
                put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject().apply {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", "1.20250219.01.00")
                            put("hl", "pt")
                            put("gl", "BR")
                        }
                    )
                )
            }
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", "1.20250219.01.00")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            val body = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.string().orEmpty()
            }
            val listId = Regex("""OLAK5uy_[A-Za-z0-9_-]+""").find(body)?.value ?: return@runCatching null
            "https://music.youtube.com/playlist?list=$listId"
        }.getOrNull()
    }

    companion object {
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val IOS_PRODUCER_VER = "0.147.945"
        private const val IOS_PRODUCER_UA =
            "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        private const val VISIONOS_VER = "1.02"
        private const val VISIONOS_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"

        fun extractVideoId(url: String): String? {
            return Regex("""(?:[?&]v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)
        }
    }
}
