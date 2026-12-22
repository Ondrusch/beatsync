package com.beatsync.app.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Cliente oficial da Spotify Web API (OAuth Client Credentials) — 100% opcional.
 * Permite buscar Playlists, Álbuns e Músicas oficiais do Spotify e listar faixas completas.
 */
object SpotifyApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var cachedToken: String = ""
    @Volatile private var cachedKey: String = ""
    @Volatile private var tokenExpiresAtMs: Long = 0L

    private data class OfficialPlaylistDef(
        val id: String,
        val title: String,
        val tracksCount: Int,
        val coverUrl: String,
        val tags: String,
    )

    private val officialDefs = listOf(
        OfficialPlaylistDef(
            id = "37i9dQZF1DXdSjVZQzv2tl",
            title = "Esquenta Sertanejo",
            tracksCount = 50,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002a989091cbef41bb9724e2a98",
            tags = "sertanejo modao brasil esquenta top universitário",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX0FOF1IUWK1W",
            title = "Top Brasil",
            tracksCount = 50,
            coverUrl = "https://i.scdn.co/image/ab67706f0000000275a8c5bd0f5ef04f9cce00d5",
            tags = "top brasil sertanejo funk pagode pop hits sucesso",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZEVXbMXbN3EUUhlg",
            title = "Top 50 - Brazil",
            tracksCount = 50,
            coverUrl = "https://charts-images.scdn.co/assets/locale_en/regional/daily/region_br_default.jpg",
            tags = "top 50 brasil brazil sertanejo funk viral charts",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZEVXbKzoK95AbRy9",
            title = "Top Songs - Brazil",
            tracksCount = 50,
            coverUrl = "https://charts-images.scdn.co/assets/locale_en/regional/weekly/region_br_default.jpg",
            tags = "top songs brasil semanal charts hits",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DWTkIwO2HDifB",
            title = "Funk Hits",
            tracksCount = 51,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002d572bc9b0f5ad99c4e937f1d",
            tags = "funk hits brasil baile festa pancadao",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX34KNiFQJNVm",
            title = "Novidades da Semana",
            tracksCount = 76,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002b466c8e3a251948c62345672",
            tags = "novidades semana lancamentos brasil sertanejo funk pop",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DWVLcZxJO5zyf",
            title = "Pop Brasil",
            tracksCount = 50,
            coverUrl = "https://i.scdn.co/image/ab67706f000000025f948ff9bfd4b5a944068874",
            tags = "pop brasil hits nacional",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX6aTaZa0K6VA",
            title = "Pop Up",
            tracksCount = 100,
            coverUrl = "https://i.scdn.co/image/ab67706f0000000284ba3e4e078031c24de5c7a8",
            tags = "pop up hits brasil internacional",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX8mWv7JDZ0Ht",
            title = "Pop Leve",
            tracksCount = 80,
            coverUrl = "https://i.scdn.co/image/ab67706f0000000249a707aba93209968aa37997",
            tags = "pop leve mpb acustico relax brasil",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DXcBWIGoYBM5M",
            title = "Today's Top Hits",
            tracksCount = 50,
            coverUrl = "https://i.scdn.co/image/ab67706f0000000221a4937872f1dc81e2f37cd1",
            tags = "top hits pop internacional global",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZEVXbMDoHDwVN2tF",
            title = "Top 50 - Global",
            tracksCount = 50,
            coverUrl = "https://charts-images.scdn.co/assets/locale_en/regional/daily/region_global_default.jpg",
            tags = "top 50 global mundial internacional",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX0BcQWzuB7ZO",
            title = "Dance Hits",
            tracksCount = 50,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002097511a413dcc643ed92cd2d",
            tags = "eletronica dance dj balada festa edm",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DWXRqgorJj26U",
            title = "Rock Classics",
            tracksCount = 100,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002694bf33281695f3b7542a09a",
            tags = "rock classicos classico antigo",
        ),
        OfficialPlaylistDef(
            id = "37i9dQZF1DX4o1oenSJRJd",
            title = "All Out 2000s",
            tracksCount = 100,
            coverUrl = "https://i.scdn.co/image/ab67706f00000002043bfef44142136749fc2917",
            tags = "2000 flashback antigo nostalgico pop rock",
        ),
    )

    val officialBrazilPlaylists: List<CatalogItem> = officialDefs.map { d ->
        CatalogItem(
            kind = "playlist",
            title = d.title,
            subtitle = "Spotify Oficial · ${d.tracksCount} músicas",
            coverUrl = d.coverUrl,
            url = "https://open.spotify.com/playlist/${d.id}",
        )
    }

    val officialYtMusicPlaylists: List<CatalogItem> = listOf(
        CatalogItem(
            kind = "playlist",
            title = "Top 100 músicas — Brasil",
            subtitle = "YouTube Music Oficial · Rankings",
            coverUrl = "https://yt3.googleusercontent.com/MP_qm15MfN1Y2Jpx3sYfw4Fz0w1xvC33JJ9ICVCl7TcJUDmxxTN7IA0q7NXkzLgW7sAq-VXF6-Ot=s1200",
            url = "https://music.youtube.com/playlist?list=PL4fGSI1pDJn7rGBE8kEC0CqTa1nMh9AKB",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Sertanejo 2026",
            subtitle = "YouTube Music Oficial · 83 músicas",
            coverUrl = "https://yt3.googleusercontent.com/PISqrYgdaQ6Z1CbC44kI86qg3zweFuALd-EyWEbyXvCTdFqujYGMLVj1tR_GI7J18VUHimsG8Mpg7fhi=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_nTnqah_CdeOdgJqrTGspJoN7YwiKEtTyU",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Sertanejo anos 90",
            subtitle = "YouTube Music Oficial · 50 músicas",
            coverUrl = "https://yt3.googleusercontent.com/RgJKxHJCkLAIhBCu-jmCEP_X4-5Ne1NzyTDAMYnisaVjfRVN_oJAUbzuRh_C7qaFnCh0hd2Ccszaevw=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_lxq0S7Z2LBePbSsLw0MXBzTl3NHMcOgJI",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Hits Pagode",
            subtitle = "YouTube Music Oficial · 66 músicas",
            coverUrl = "https://yt3.googleusercontent.com/6hS5tPpby4-l4KsgK8QZpFTxR_h1GMsSWG6xxMKwEXE_rFPHtZpo47kEEGQF-jzpzYOjDcMuFowzO5A=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_l3s4Q5jYhWRQvtT6U1lFkX2ruLBLk06Ws",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Funk Hits 2025",
            subtitle = "YouTube Music Oficial · 50 músicas",
            coverUrl = "https://yt3.googleusercontent.com/5hI5s7nysJeKI558hPelANd7_ErWNFzldxG0qBwHikvcM_pGRBnuHyKNJb6OUOsg3ADRD0LnPv-N-Q=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_lXSO3JhjcxNxiEWLDi_ZWNo-vxlkj1rSo",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Hits do Pop",
            subtitle = "YouTube Music Oficial · 82 músicas",
            coverUrl = "https://yt3.googleusercontent.com/p_K-DOkHXwc76Xsbji0PLOJ9vifdcjD5pMTcDNllEXyCHaGm2GsoPwZZt6Ic9kKqNM6RuMludulqzXU=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_lZ32ZkoFX7w5em8lEGCKAB3aTkay7_mJc",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Reino Gospel",
            subtitle = "YouTube Music Oficial · 50 músicas",
            coverUrl = "https://yt3.googleusercontent.com/hL4ePs8XU-BD92M0y9O0rJFdMpn0MtPzSCncEb7NiqZVtq0uWmbz6l5Xl1z4imUK7RTMWbvxWz1wKg=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_mbb-lRkG61B8sWYrEDPd7xWNpkeZSUwDo",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Electronic Euphoria",
            subtitle = "YouTube Music Oficial · 76 músicas",
            coverUrl = "https://yt3.googleusercontent.com/f3DyJkHQuGiWyhCNF_z6ysTHycZ7g_QYTknA7Zc2QdEXBbZTdyggfxu7jRI_ZL1fxNsjitU1ozmYazkk=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_lyoNj0Q6ICbWoFgMJOSjLDhVxJRH6xYu4",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Os maiores clássicos do rock",
            subtitle = "YouTube Music Oficial · 69 músicas",
            coverUrl = "https://yt3.googleusercontent.com/e2bZf8Kkwehg9pS_5gZ5EoMLdfhuS7SV6BRDMhESDMopG2ULcoBY3XYm5CZta-LPr5b-w2eOzr1ezqs=w544-h544-l90-rj",
            url = "https://music.youtube.com/playlist?list=RDCLAK5uy_kyDpruSVKOljBAnZyZgmDammzk9NI9XjI",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Top 100 músicas no mundo",
            subtitle = "YouTube Music Oficial · Global",
            coverUrl = "https://yt3.googleusercontent.com/tJDbaZ7FhnGhgX7dvCWjLKJ9uT2LwMKdQQ13fi5FaNx9FaHA8XByfbOlYDoUr6aOnNioy4HOyfI=s1200",
            url = "https://music.youtube.com/playlist?list=PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i",
        ),
    )

    fun matchOfficialPlaylists(query: String): List<CatalogItem> {
        val terms = query.lowercase()
            .replace("ã", "a").replace("á", "a").replace("â", "a")
            .replace("é", "e").replace("ê", "e").replace("í", "i")
            .replace("ó", "o").replace("ô", "o").replace("õ", "o")
            .replace("ú", "u").replace("ç", "c")
            .split(Regex("\\s+"))
            .filter { it.length >= 3 }
        if (terms.isEmpty()) return emptyList()
        return officialDefs.filter { d ->
            val hay = "${d.title} ${d.tags}".lowercase()
                .replace("ã", "a").replace("á", "a").replace("â", "a")
                .replace("é", "e").replace("ê", "e").replace("í", "i")
                .replace("ó", "o").replace("ô", "o").replace("õ", "o")
                .replace("ú", "u").replace("ç", "c")
            terms.any { hay.contains(it) }
        }.map { d ->
            CatalogItem(
                kind = "playlist",
                title = d.title,
                subtitle = "Spotify Oficial · ${d.tracksCount} músicas",
                coverUrl = d.coverUrl,
                url = "https://open.spotify.com/playlist/${d.id}",
            )
        }
    }

    fun getAccessToken(clientId: String, clientSecret: String): Pair<String?, String?> {
        val id = clientId.trim()
        val secret = clientSecret.trim()
        if (id.isBlank() || secret.isBlank()) {
            return null to "Preencha Client ID e Client Secret."
        }
        val key = "$id:$secret"
        val now = System.currentTimeMillis()
        if (cachedToken.isNotBlank() && cachedKey == key && now < tokenExpiresAtMs - 30_000L) {
            return cachedToken to null
        }
        return runCatching {
            val basic = Base64.encodeToString(key.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val body = FormBody.Builder()
                .add("grant_type", "client_credentials")
                .build()
            val req = Request.Builder()
                .url("https://accounts.spotify.com/api/token")
                .header("Authorization", "Basic $basic")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { JSONObject(raw).optString("error_description") }.getOrDefault("")
                    return@runCatching null to "Spotify recusou as credenciais (HTTP ${resp.code}${if (err.isNotBlank()) ": $err" else ""})"
                }
                val json = JSONObject(raw)
                val tok = json.optString("access_token")
                val exp = json.optLong("expires_in", 3600L)
                if (tok.isBlank()) return@runCatching null to "Token vazio retornado pelo Spotify."
                cachedToken = tok
                cachedKey = key
                tokenExpiresAtMs = System.currentTimeMillis() + exp * 1000L
                tok to null
            }
        }.getOrElse { e ->
            null to "Erro de rede: ${e.message}"
        }
    }

    suspend fun testCredentials(clientId: String, clientSecret: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            cachedToken = ""
            val (tok, err) = getAccessToken(clientId, clientSecret)
            if (!tok.isNullOrBlank()) {
                true to "Conectado à API oficial do Spotify!"
            } else {
                false to (err ?: "Falha ao autenticar no Spotify.")
            }
        }

    private fun serverOrigin(serverUrl: String): String {
        val norm = AppUpdater.normalizeBaseUrl(serverUrl)
        if (norm.isBlank()) return ""
        return norm.removeSuffix("/dl").trimEnd('/')
    }

    suspend fun checkProxyAvailable(serverUrl: String): Boolean = withContext(Dispatchers.IO) {
        val origin = serverOrigin(serverUrl)
        if (origin.isBlank()) return@withContext false
        runCatching {
            val req = Request.Builder().url("$origin/api/spotify/status").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching false
                val raw = resp.body?.string().orEmpty()
                JSONObject(raw).optBoolean("enabled", false)
            }
        }.getOrDefault(false)
    }

    suspend fun searchCatalogViaProxy(
        query: String,
        serverUrl: String,
    ): CatalogSearchResult? = withContext(Dispatchers.IO) {
        val origin = serverOrigin(serverUrl)
        if (origin.isBlank()) return@withContext null
        val t0 = System.currentTimeMillis()
        runCatching {
            val encQ = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "$origin/api/spotify/search?q=$encQ&type=track,playlist,album&market=BR&limit=50"
            val req = Request.Builder().url(url).build()
            val raw = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.ERROR, "Spotify Proxy HTTP ${resp.code}")
                    return@runCatching null
                }
                resp.body?.string().orEmpty()
            }
            parseSearchJson(query, raw, t0, "Spotify Proxy")
        }.getOrNull()
    }

    suspend fun searchCatalog(
        query: String,
        clientId: String,
        clientSecret: String,
    ): CatalogSearchResult? = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val (tok, err) = getAccessToken(clientId, clientSecret)
        if (tok.isNullOrBlank()) {
            BeatSyncLogger.log(LogTag.ERROR, "Spotify API token falhou: $err")
            return@withContext null
        }
        runCatching {
            val encQ = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://api.spotify.com/v1/search?q=$encQ&type=track,playlist,album&market=BR&limit=50"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $tok")
                .build()
            val raw = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    BeatSyncLogger.log(LogTag.ERROR, "Spotify search HTTP ${resp.code}")
                    return@runCatching null
                }
                resp.body?.string().orEmpty()
            }
            parseSearchJson(query, raw, t0, "Spotify API")
        }.getOrNull()
    }

    private fun parseSearchJson(query: String, raw: String, t0: Long, sourceLabel: String): CatalogSearchResult {
            val root = JSONObject(raw)

            val songs = mutableListOf<CatalogItem>()
            val trItems = root.optJSONObject("tracks")?.optJSONArray("items")
            if (trItems != null) {
                for (i in 0 until trItems.length()) {
                    val o = trItems.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val artistsArr = o.optJSONArray("artists")
                    val artists = buildList {
                        if (artistsArr != null) {
                            for (j in 0 until artistsArr.length()) {
                                artistsArr.optJSONObject(j)?.optString("name")?.takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }.joinToString(", ").ifBlank { "Spotify" }
                    val durSec = (o.optLong("duration_ms", 0L) / 1000L).toInt()
                    val durStr = if (durSec > 0) " · ${TitleFormatter.formatDuration(durSec)}" else ""
                    val imgs = o.optJSONObject("album")?.optJSONArray("images")
                    val cover = imgs?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
                    songs.add(
                        CatalogItem(
                            kind = "song",
                            title = name,
                            subtitle = "$artists$durStr",
                            coverUrl = cover,
                            url = "https://open.spotify.com/track/$id",
                            durationSec = durSec,
                        )
                    )
                }
            }

            val playlists = mutableListOf<CatalogItem>()
            val seenPlUrls = HashSet<String>()
            for (off in matchOfficialPlaylists(query)) {
                if (seenPlUrls.add(off.url)) playlists.add(off)
            }
            val plItems = root.optJSONObject("playlists")?.optJSONArray("items")
            if (plItems != null) {
                for (i in 0 until plItems.length()) {
                    val o = plItems.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val plUrl = "https://open.spotify.com/playlist/$id"
                    if (!seenPlUrls.add(plUrl)) continue
                    val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val owner = o.optJSONObject("owner")?.optString("display_name").orEmpty().ifBlank { "Spotify" }
                    val totalTracks = o.optJSONObject("tracks")?.optInt("total", 0) ?: 0
                    val sub = if (totalTracks > 0) "$owner · $totalTracks músicas" else owner
                    val imgs = o.optJSONArray("images")
                    val cover = imgs?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
                    playlists.add(
                        CatalogItem(
                            kind = "playlist",
                            title = name,
                            subtitle = sub,
                            coverUrl = cover,
                            url = plUrl,
                        )
                    )
                }
            }

            val albums = mutableListOf<CatalogItem>()
            val albItems = root.optJSONObject("albums")?.optJSONArray("items")
            if (albItems != null) {
                for (i in 0 until albItems.length()) {
                    val o = albItems.optJSONObject(i) ?: continue
                    val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = o.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val artistsArr = o.optJSONArray("artists")
                    val artist = artistsArr?.optJSONObject(0)?.optString("name").orEmpty().ifBlank { "Spotify" }
                    val year = o.optString("release_date").take(4)
                    val sub = if (year.isNotBlank()) "$artist · $year" else artist
                    val imgs = o.optJSONArray("images")
                    val cover = imgs?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
                    albums.add(
                        CatalogItem(
                            kind = "album",
                            title = name,
                            subtitle = sub,
                            coverUrl = cover,
                            url = "https://open.spotify.com/album/$id",
                        )
                    )
                }
            }

            BeatSyncLogger.log(
                LogTag.SEARCH,
                "$sourceLabel '$query': ${songs.size} música(s), ${playlists.size} playlist(s), ${albums.size} álbum(ns) em ${System.currentTimeMillis() - t0}ms",
            )
            return CatalogSearchResult(query = query, songs = songs, playlists = playlists, albums = albums)
    }
}
