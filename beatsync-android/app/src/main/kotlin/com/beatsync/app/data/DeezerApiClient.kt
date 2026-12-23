package com.beatsync.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Cliente nativo da API pública do Deezer (100% gratuita, sem login, sem chave e sem Premium).
 * Permite buscar Músicas, Playlists e Álbuns, listar todas as faixas e baixar/tocar via BeatSyncYtdl.
 */
object DeezerApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val PLAYLIST_RE = Regex("""deezer\.com/(?:[a-z]{2}/)?playlist/(\d+)""", RegexOption.IGNORE_CASE)
    private val ALBUM_RE = Regex("""deezer\.com/(?:[a-z]{2}/)?album/(\d+)""", RegexOption.IGNORE_CASE)
    private val TRACK_RE = Regex("""deezer\.com/(?:[a-z]{2}/)?track/(\d+)""", RegexOption.IGNORE_CASE)

    fun isDeezerUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        return u.contains("deezer.com/") || u.contains("dzr.page.link/") || u.contains("link.deezer.com/")
    }

    val officialBrazilPlaylists: List<CatalogItem> = listOf(
        CatalogItem(
            kind = "playlist",
            title = "Top Brasil",
            subtitle = "Deezer Oficial · Ranking Brasil",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/723c1b2999b5333d9d14046e48800547/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/1111141961",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Sertanejo Universitário",
            subtitle = "Deezer Oficial · Hits Sertanejos",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/4c25e1b61d14b3e5e5e7a4a4e26f2b31/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/1184266191",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Top 100 Global",
            subtitle = "Deezer Oficial · Mundiais",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/090624c8b136c1f1a098007e3d4206a2/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/3155776842",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Funk Hits Brasil",
            subtitle = "Deezer Oficial · Baile & Hits",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/b8868724e4b52748b2d5a4854784d786/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/1362526495",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Pagodeando",
            subtitle = "Deezer Oficial · Pagode & Samba",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/3e6e485c3726c4f9206a6bc268b1031f/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/1282483245",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Modão Sertanejo",
            subtitle = "Deezer Oficial · Raiz & Clássicos",
            coverUrl = "https://e-cdns-images.dzcdn.net/images/playlist/5f6789213a4084c96d83516e24f4e4bc/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/2178306802",
        ),
    )

    private fun getJson(url: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "BeatSync/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val raw = resp.body?.string().orEmpty()
            if (raw.isBlank()) null else JSONObject(raw)
        }
    }.getOrNull()

    private fun resolveShortUrl(url: String): String {
        val u = url.trim()
        if (!u.contains("dzr.page.link") && !u.contains("link.deezer.com")) return u
        return runCatching {
            val req = Request.Builder().url(u).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use { resp -> resp.request.url.toString() }
        }.getOrDefault(u)
    }

    suspend fun searchCatalog(query: String): CatalogSearchResult? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext null
        val t0 = System.currentTimeMillis()
        val enc = URLEncoder.encode(q, "UTF-8")

        val (tracksJson, playlistsJson, albumsJson) = coroutineScope {
            val dTracks = async { getJson("https://api.deezer.com/search/track?q=$enc&limit=35") }
            val dPlaylists = async { getJson("https://api.deezer.com/search/playlist?q=$enc&limit=25") }
            val dAlbums = async { getJson("https://api.deezer.com/search/album?q=$enc&limit=25") }
            Triple(dTracks.await(), dPlaylists.await(), dAlbums.await())
        }

        if (tracksJson == null && playlistsJson == null && albumsJson == null) {
            return@withContext null
        }

        val songs = mutableListOf<CatalogItem>()
        val trArr = tracksJson?.optJSONArray("data")
        if (trArr != null) {
            for (i in 0 until trArr.length()) {
                val o = trArr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                if (id <= 0L) continue
                val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
                val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { "Deezer" }
                val durSec = o.optInt("duration", 0)
                val durStr = if (durSec > 0) " · ${TitleFormatter.formatDuration(durSec)}" else ""
                val alb = o.optJSONObject("album")
                val cover = alb?.optString("cover_big")?.takeIf { it.isNotBlank() }
                    ?: alb?.optString("cover_medium")?.takeIf { it.isNotBlank() }
                songs.add(
                    CatalogItem(
                        kind = "song",
                        title = title,
                        subtitle = "$artist$durStr",
                        coverUrl = cover,
                        url = "https://www.deezer.com/track/$id",
                        durationSec = durSec,
                    )
                )
            }
        }

        val playlists = mutableListOf<CatalogItem>()
        val plArr = playlistsJson?.optJSONArray("data")
        if (plArr != null) {
            for (i in 0 until plArr.length()) {
                val o = plArr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                if (id <= 0L) continue
                val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
                val user = o.optJSONObject("user")?.optString("name").orEmpty().ifBlank { "Deezer" }
                val nb = o.optInt("nb_tracks", 0)
                val sub = if (nb > 0) "$user · $nb músicas" else user
                val cover = o.optString("picture_big").takeIf { it.isNotBlank() }
                    ?: o.optString("picture_medium").takeIf { it.isNotBlank() }
                playlists.add(
                    CatalogItem(
                        kind = "playlist",
                        title = title,
                        subtitle = sub,
                        coverUrl = cover,
                        url = "https://www.deezer.com/playlist/$id",
                    )
                )
            }
        }

        val albums = mutableListOf<CatalogItem>()
        val albArr = albumsJson?.optJSONArray("data")
        if (albArr != null) {
            for (i in 0 until albArr.length()) {
                val o = albArr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                if (id <= 0L) continue
                val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
                val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { "Deezer" }
                val nb = o.optInt("nb_tracks", 0)
                val sub = if (nb > 0) "$artist · $nb faixas" else artist
                val cover = o.optString("cover_big").takeIf { it.isNotBlank() }
                    ?: o.optString("cover_medium").takeIf { it.isNotBlank() }
                albums.add(
                    CatalogItem(
                        kind = "album",
                        title = title,
                        subtitle = sub,
                        coverUrl = cover,
                        url = "https://www.deezer.com/album/$id",
                    )
                )
            }
        }

        BeatSyncLogger.log(
            LogTag.SEARCH,
            "Deezer '$q': ${songs.size} música(s), ${playlists.size} playlist(s), ${albums.size} álbum(ns) em ${System.currentTimeMillis() - t0}ms",
        )
        CatalogSearchResult(query = q, songs = songs, playlists = playlists, albums = albums)
    }

    /**
     * Carrega título da coleção e todas as faixas de uma playlist, álbum ou música do Deezer.
     * Deve ser chamado em thread de IO.
     */
    fun fetchTracksFromUrl(rawUrl: String): Pair<String, List<TrackItem>>? {
        val url = resolveShortUrl(rawUrl)
        val plMatch = PLAYLIST_RE.find(url)
        if (plMatch != null) {
            val id = plMatch.groupValues[1]
            val meta = getJson("https://api.deezer.com/playlist/$id") ?: return null
            val colTitle = meta.optString("title").ifBlank { "Playlist Deezer" }
            val plCover = meta.optString("picture_xl").ifBlank { meta.optString("picture_big") }
            val tracks = mutableListOf<TrackItem>()
            var nextUrl: String? = "https://api.deezer.com/playlist/$id/tracks?limit=100"
            var page = 0
            while (!nextUrl.isNullOrBlank() && page < 5) {
                val json = getJson(nextUrl) ?: break
                val arr = json.optJSONArray("data") ?: break
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val tid = o.optLong("id", 0L)
                    val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
                    val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { "Deezer" }
                    val alb = o.optJSONObject("album")
                    val albumName = alb?.optString("title").orEmpty().ifBlank { colTitle }
                    val cover = alb?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                        ?: alb?.optString("cover_big")?.takeIf { it.isNotBlank() }
                        ?: plCover.takeIf { it.isNotBlank() }
                    val dur = o.optInt("duration", 0)
                    tracks.add(
                        TrackItem(
                            id = "dz_${tid}_${tracks.size}",
                            index = tracks.size + 1,
                            title = title,
                            artist = artist,
                            durationSec = dur,
                            coverUrl = cover,
                            playlistName = colTitle,
                            sourceUrl = "https://www.deezer.com/track/$tid",
                            searchQuery = "$title $artist",
                            selected = true,
                        )
                    )
                }
                nextUrl = json.optString("next").takeIf { it.isNotBlank() }
                page++
            }
            return colTitle to tracks
        }

        val albMatch = ALBUM_RE.find(url)
        if (albMatch != null) {
            val id = albMatch.groupValues[1]
            val meta = getJson("https://api.deezer.com/album/$id") ?: return null
            val colTitle = meta.optString("title").ifBlank { "Álbum Deezer" }
            val albCover = meta.optString("cover_xl").ifBlank { meta.optString("cover_big") }
            val albArtist = meta.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { "Deezer" }
            val arr = meta.optJSONObject("tracks")?.optJSONArray("data") ?: return colTitle to emptyList()
            val tracks = mutableListOf<TrackItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tid = o.optLong("id", 0L)
                val title = o.optString("title").takeIf { it.isNotBlank() } ?: continue
                val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { albArtist }
                val dur = o.optInt("duration", 0)
                tracks.add(
                    TrackItem(
                        id = "dz_${tid}_${tracks.size}",
                        index = tracks.size + 1,
                        title = title,
                        artist = artist,
                        durationSec = dur,
                        coverUrl = albCover.takeIf { it.isNotBlank() },
                        playlistName = colTitle,
                        sourceUrl = "https://www.deezer.com/track/$tid",
                        searchQuery = "$title $artist",
                        selected = true,
                    )
                )
            }
            return colTitle to tracks
        }

        val trMatch = TRACK_RE.find(url)
        if (trMatch != null) {
            val id = trMatch.groupValues[1]
            val o = getJson("https://api.deezer.com/track/$id") ?: return null
            val title = o.optString("title").takeIf { it.isNotBlank() } ?: return null
            val artist = o.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { "Deezer" }
            val alb = o.optJSONObject("album")
            val albumName = alb?.optString("title").orEmpty().ifBlank { title }
            val cover = alb?.optString("cover_xl")?.takeIf { it.isNotBlank() }
                ?: alb?.optString("cover_big")?.takeIf { it.isNotBlank() }
            val dur = o.optInt("duration", 0)
            val tr = TrackItem(
                id = "dz_$id",
                index = 1,
                title = title,
                artist = artist,
                durationSec = dur,
                coverUrl = cover,
                sourceUrl = "https://www.deezer.com/track/$id",
                searchQuery = "$title $artist",
                selected = true,
            )
            return title to listOf(tr)
        }

        return null
    }
}
