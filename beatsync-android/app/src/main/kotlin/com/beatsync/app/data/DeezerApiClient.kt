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
            subtitle = "Deezer Oficial · 100 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/cec8c04c6e10f69af2702dc1c89b5366/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/1111141961",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Sertanejo",
            subtitle = "Deezer · 106 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/fc975c43c721281bc3dc340050ab862c-5e14d8bfc103ec37434dc8adde38dcc9-475a8a3e555bc016fd663c0c1b2a2443-1d510724ddf0178a9f0125a0b5709dd5/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/7372000084",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Modão Sertanejo",
            subtitle = "Deezer · 113 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/645f2d871f2932b09b5a2305b76336a6/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/14599553981",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Pagode",
            subtitle = "Deezer · 51 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/fd87b22b0243caaf3d2d6f177b33818d/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/15227704043",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Funk Hits",
            subtitle = "Deezer · 63 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/172c0ff4ae12fdd37850c7d9f800d2ce-3e466897f11efdf7facfea51a60232ec-626d78ac437d10eb8580fc3cc3c278f8-5cd9a523bf5592d04e50a97c8aeeceb3/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/5066730264",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Pop Brasil",
            subtitle = "Deezer · 53 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/6784e210c6f31e9345128401284fbd70/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/16021329283",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Gospel Brasil",
            subtitle = "Deezer · 160 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/d11cba8db25f7ada6e638a84c69da4b7/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/14912524883",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Eletrônica Brasil",
            subtitle = "Deezer · 140 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/29ac5420db1e52714fdff44471b7bac4-1a9b762d7e2b40057e4e3a1830b63833-893011bf63d06addc608f8b3453bd7d4-baaf513b65d140007c30b4ed59140d1e/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/13468911123",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Rock Brasil",
            subtitle = "Deezer · 220 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/cover/425adeefd820fe7fa2be7d5a3127dfff-d0f3cc162a53ec048b5500d0d72ad8ec-b8b872b81a0b8b05beeda8b5d084fbb5-9b982127b7cbf5e357285b3ee9783277/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/12576728943",
        ),
        CatalogItem(
            kind = "playlist",
            title = "Top 100 Global",
            subtitle = "Deezer Oficial · 100 músicas",
            coverUrl = "https://cdn-images.dzcdn.net/images/playlist/0b92c2f9e94a1a3650f0de769c4fc07c/500x500-000000-80-0-0.jpg",
            url = "https://www.deezer.com/playlist/3155776842",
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
