package com.beatsync.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StorageRepo(context: Context) {

    private val prefs = context.getSharedPreferences("beatsync_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        return AppSettings(
            format = prefs.getString("format", "mp3") ?: "mp3",
            bitrate = prefs.getString("bitrate", "192k") ?: "192k",
            concurrency = prefs.getInt("concurrency", 4).coerceIn(1, 6),
            embedCover = prefs.getBoolean("embedCover", true),
            cleanYouTubeTitles = prefs.getBoolean("cleanYouTubeTitles", true),
            playlistNumbering = prefs.getBoolean("playlistNumbering", true),
            folderByPlaylist = prefs.getBoolean("folderByPlaylist", true),
            sponsorBlock = prefs.getBoolean("sponsorBlock", false),
            normalizeAudio = prefs.getBoolean("normalizeAudio", false),
            downloadLyrics = prefs.getBoolean("downloadLyrics", false),
            wifiOnly = prefs.getBoolean("wifiOnly", false),
            autoSyncEnabled = prefs.getBoolean("autoSyncEnabled", false),
            autoSyncIntervalHours = prefs.getInt("autoSyncIntervalHours", 24).coerceIn(12, 24),
            crossfadeSec = prefs.getInt("crossfadeSec", 0).coerceIn(0, 8),
            bluetoothAutoPlay = prefs.getBoolean("bluetoothAutoPlay", false),
            pauseLowBattery = prefs.getBoolean("pauseLowBattery", true),
            themeMode = prefs.getString("themeMode", "Escuro") ?: "Escuro",
            onboardingCompleted = prefs.getBoolean("onboardingCompleted", false),
            coachTourCompleted = prefs.getBoolean("coachTourCompleted", false),
            titleCaseMode = prefs.getString("titleCaseMode", "Modo Título") ?: "Modo Título",
            cookieFilePath = prefs.getString("cookieFilePath", "") ?: "",
            customTreeUri = prefs.getString("customTreeUri", "") ?: "",
            customFolderLabel = prefs.getString("customFolderLabel", "") ?: "",
            spotifyApiEnabled = prefs.getBoolean("spotifyApiEnabled", false),
            spotifyClientId = prefs.getString("spotifyClientId", "") ?: "",
            spotifyClientSecret = prefs.getString("spotifyClientSecret", "") ?: "",
            streamDataSaverOnCellular = prefs.getBoolean("streamDataSaverOnCellular", true),
            updateServerUrl = prefs.getString("updateServerUrl", DEFAULT_OTA_SERVER_URL)?.ifBlank { DEFAULT_OTA_SERVER_URL } ?: DEFAULT_OTA_SERVER_URL,
            updateAuthToken = prefs.getString("updateAuthToken", "") ?: "",
        )
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("format", s.format)
            .putString("bitrate", s.bitrate)
            .putInt("concurrency", s.concurrency.coerceIn(1, 6))
            .putBoolean("embedCover", s.embedCover)
            .putBoolean("cleanYouTubeTitles", s.cleanYouTubeTitles)
            .putBoolean("playlistNumbering", s.playlistNumbering)
            .putBoolean("folderByPlaylist", s.folderByPlaylist)
            .putBoolean("sponsorBlock", s.sponsorBlock)
            .putBoolean("normalizeAudio", s.normalizeAudio)
            .putBoolean("downloadLyrics", s.downloadLyrics)
            .putBoolean("wifiOnly", s.wifiOnly)
            .putBoolean("autoSyncEnabled", s.autoSyncEnabled)
            .putInt("autoSyncIntervalHours", s.autoSyncIntervalHours.coerceIn(12, 24))
            .putInt("crossfadeSec", s.crossfadeSec.coerceIn(0, 8))
            .putBoolean("bluetoothAutoPlay", s.bluetoothAutoPlay)
            .putBoolean("pauseLowBattery", s.pauseLowBattery)
            .putString("themeMode", s.themeMode)
            .putBoolean("onboardingCompleted", s.onboardingCompleted)
            .putBoolean("coachTourCompleted", s.coachTourCompleted)
            .putString("titleCaseMode", s.titleCaseMode)
            .putString("cookieFilePath", s.cookieFilePath)
            .putString("customTreeUri", s.customTreeUri)
            .putString("customFolderLabel", s.customFolderLabel)
            .putBoolean("spotifyApiEnabled", s.spotifyApiEnabled)
            .putString("spotifyClientId", s.spotifyClientId)
            .putString("spotifyClientSecret", s.spotifyClientSecret)
            .putBoolean("streamDataSaverOnCellular", s.streamDataSaverOnCellular)
            .putString("updateServerUrl", s.updateServerUrl)
            .putString("updateAuthToken", s.updateAuthToken)
            .apply()
    }

    fun loadHistory(): List<HistoryEntry> {
        val raw = prefs.getString("history_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val tracksArr = obj.optJSONArray("tracks")
                val tracks = if (tracksArr != null) {
                    List(tracksArr.length()) { j ->
                        val t = tracksArr.getJSONObject(j)
                        HistoryTrackRecord(
                            title = t.optString("title"),
                            artist = t.optString("artist"),
                            durationSec = t.optInt("durationSec", 0),
                            downloaded = t.optBoolean("downloaded", false),
                        )
                    }
                } else emptyList()
                HistoryEntry(
                    query = obj.optString("query"),
                    title = obj.optString("title"),
                    date = obj.optString("date"),
                    songCount = obj.optInt("songCount", tracks.size),
                    tracks = tracks,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistoryEntry(entry: HistoryEntry): List<HistoryEntry> {
        val norm = normalizeUrl(entry.query)
        val current = loadHistory().filter { normalizeUrl(it.query) != norm }.toMutableList()
        val now = entry.date.ifBlank { nowFormatted() }
        current.add(0, entry.copy(query = norm, date = now))
        val trimmed = current.take(40)
        persistHistory(trimmed)
        return trimmed
    }

    fun deleteHistory(query: String): List<HistoryEntry> {
        val norm = normalizeUrl(query)
        val updated = loadHistory().filter { normalizeUrl(it.query) != norm }
        persistHistory(updated)
        return updated
    }

    fun loadFavoriteUris(): Set<String> {
        return prefs.getStringSet("favorite_uris", emptySet())?.toSet() ?: emptySet()
    }

    fun getLastPlayedUri(): String = prefs.getString("last_played_uri", "") ?: ""

    fun saveLastPlayedUri(uri: String) {
        if (uri.isNotBlank()) prefs.edit().putString("last_played_uri", uri).apply()
    }

    fun loadStats(): AppStats = AppStats(
        totalListenSec = prefs.getLong("stats_listen_sec", 0L),
        totalDownloadedCount = prefs.getInt("stats_dl_count", 0),
    )

    fun addListenSeconds(deltaSec: Long) {
        if (deltaSec <= 0) return
        val cur = prefs.getLong("stats_listen_sec", 0L)
        prefs.edit().putLong("stats_listen_sec", cur + deltaSec).apply()
    }

    fun incrementDownloadedCount(delta: Int = 1) {
        if (delta <= 0) return
        val cur = prefs.getInt("stats_dl_count", 0)
        prefs.edit().putInt("stats_dl_count", cur + delta).apply()
    }

    fun toggleFavoriteUri(uri: String): Set<String> {
        val current = loadFavoriteUris().toMutableSet()
        if (uri in current) current.remove(uri) else current.add(uri)
        prefs.edit().putStringSet("favorite_uris", current).apply()
        return current
    }

    // --- Playlists Offline Personalizadas + Contadores de Mais Tocadas / Recentes ---

    fun loadCustomPlaylists(): List<CustomOfflinePlaylist> {
        val raw = prefs.getString("custom_playlists_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val uArr = o.optJSONArray("uris")
                val uris = if (uArr != null) List(uArr.length()) { j -> uArr.getString(j) } else emptyList()
                CustomOfflinePlaylist(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    trackUris = uris,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPlaylists(list: List<CustomOfflinePlaylist>) {
        val arr = JSONArray()
        for (pl in list) {
            val o = JSONObject()
            o.put("id", pl.id)
            o.put("name", pl.name)
            val uArr = JSONArray()
            pl.trackUris.forEach { uArr.put(it) }
            o.put("uris", uArr)
            arr.put(o)
        }
        prefs.edit().putString("custom_playlists_json", arr.toString()).apply()
    }

    fun loadPlayCounts(): Map<String, Int> {
        val raw = prefs.getString("play_counts_json", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            val map = HashMap<String, Int>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = o.optInt(k, 0)
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun recordTrackPlayed(uri: String): Pair<Map<String, Int>, List<String>> {
        val counts = loadPlayCounts().toMutableMap()
        counts[uri] = (counts[uri] ?: 0) + 1
        val cObj = JSONObject()
        counts.forEach { (k, v) -> cObj.put(k, v) }

        val recents = loadRecentUris().filter { it != uri }.toMutableList()
        recents.add(0, uri)
        val trimmedRecents = recents.take(40)
        val rArr = JSONArray()
        trimmedRecents.forEach { rArr.put(it) }

        prefs.edit()
            .putString("play_counts_json", cObj.toString())
            .putString("recent_uris_json", rArr.toString())
            .apply()
        return counts to trimmedRecents
    }

    fun loadRecentUris(): List<String> {
        val raw = prefs.getString("recent_uris_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getString(i) }
        }.getOrDefault(emptyList())
    }

    fun clearHistory() {
        persistHistory(emptyList())
    }

    private fun persistHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("query", item.query)
            obj.put("title", item.title)
            obj.put("date", item.date)
            obj.put("songCount", item.songCount)
            val tArr = JSONArray()
            for (t in item.tracks) {
                val to = JSONObject()
                to.put("title", t.title)
                to.put("artist", t.artist)
                to.put("durationSec", t.durationSec)
                to.put("downloaded", t.downloaded)
                tArr.put(to)
            }
            obj.put("tracks", tArr)
            arr.put(obj)
        }
        prefs.edit().putString("history_json", arr.toString()).apply()
    }

    fun loadSavedPlaylists(): List<SavedPlaylist> {
        val raw = prefs.getString("sync_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                SavedPlaylist(
                    url = obj.optString("url"),
                    title = obj.optString("title"),
                    songCount = obj.optInt("songCount", 0),
                    lastSync = obj.optString("lastSync"),
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun toggleSavedPlaylist(url: String, title: String, songCount: Int): Pair<Boolean, List<SavedPlaylist>> {
        val norm = normalizeUrl(url)
        val current = loadSavedPlaylists().toMutableList()
        val existingIdx = current.indexOfFirst { normalizeUrl(it.url) == norm }
        val savedNow: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            savedNow = false
        } else {
            current.add(0, SavedPlaylist(url = norm, title = title.ifBlank { norm }, songCount = songCount, lastSync = nowFormatted()))
            savedNow = true
        }
        persistSavedPlaylists(current)
        return savedNow to current
    }

    fun updateSavedPlaylistTimestamp(url: String, songCount: Int) {
        val norm = normalizeUrl(url)
        val updated = loadSavedPlaylists().map {
            if (normalizeUrl(it.url) == norm) it.copy(songCount = songCount, lastSync = nowFormatted())
            else it
        }
        persistSavedPlaylists(updated)
    }

    fun deleteSavedPlaylist(url: String): List<SavedPlaylist> {
        val norm = normalizeUrl(url)
        val updated = loadSavedPlaylists().filter { normalizeUrl(it.url) != norm }
        persistSavedPlaylists(updated)
        return updated
    }

    private fun persistSavedPlaylists(list: List<SavedPlaylist>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("url", item.url)
            obj.put("title", item.title)
            obj.put("songCount", item.songCount)
            obj.put("lastSync", item.lastSync)
            arr.put(obj)
        }
        prefs.edit().putString("sync_json", arr.toString()).apply()
    }

    /**
     * Exporta playlists do Sync e configurações em JSON compatível com o BeatSync Desktop e Android.
     */
    fun exportBackupJson(): String {
        val s = loadSettings()
        val playlists = loadSavedPlaylists()
        val root = JSONObject().apply {
            put("app", "BeatSync")
            put("version", 2)
            put("exportedAt", nowFormatted())
            put("settings", JSONObject().apply {
                put("format", s.format)
                put("bitrate", s.bitrate)
                put("concurrency", s.concurrency)
                put("embedCover", s.embedCover)
                put("cleanYouTubeTitles", s.cleanYouTubeTitles)
                put("playlistNumbering", s.playlistNumbering)
                put("folderByPlaylist", s.folderByPlaylist)
                put("sponsorBlock", s.sponsorBlock)
                put("normalizeAudio", s.normalizeAudio)
                put("downloadLyrics", s.downloadLyrics)
                put("wifiOnly", s.wifiOnly)
                put("autoSyncEnabled", s.autoSyncEnabled)
                put("autoSyncIntervalHours", s.autoSyncIntervalHours)
                put("titleCaseMode", s.titleCaseMode)
            })
            val pArr = JSONArray()
            for (p in playlists) {
                pArr.put(JSONObject().apply {
                    put("url", p.url)
                    put("title", p.title)
                    put("songCount", p.songCount)
                    put("lastSync", p.lastSync)
                })
            }
            put("saved_playlists", pArr)
        }
        return root.toString(2)
    }

    /**
     * Importa backup JSON (aceita formato BeatSync Android ou lista `saved_playlists` / `playlists` do Desktop).
     * Retorna Pair(qtdPlaylistsImportadas, settingsAtualizado).
     */
    fun importBackupJson(rawJson: String): Pair<Int, Boolean> {
        val root = JSONObject(rawJson)
        var settingsUpdated = false
        val sObj = root.optJSONObject("settings")
        if (sObj != null) {
            val cur = loadSettings()
            saveSettings(
                cur.copy(
                    format = sObj.optString("format", cur.format),
                    bitrate = sObj.optString("bitrate", cur.bitrate),
                    concurrency = sObj.optInt("concurrency", cur.concurrency).coerceIn(1, 6),
                    embedCover = sObj.optBoolean("embedCover", cur.embedCover),
                    cleanYouTubeTitles = sObj.optBoolean("cleanYouTubeTitles", cur.cleanYouTubeTitles),
                    playlistNumbering = sObj.optBoolean("playlistNumbering", cur.playlistNumbering),
                    folderByPlaylist = sObj.optBoolean("folderByPlaylist", cur.folderByPlaylist),
                    sponsorBlock = sObj.optBoolean("sponsorBlock", cur.sponsorBlock),
                    normalizeAudio = sObj.optBoolean("normalizeAudio", cur.normalizeAudio),
                    downloadLyrics = sObj.optBoolean("downloadLyrics", cur.downloadLyrics),
                    wifiOnly = sObj.optBoolean("wifiOnly", cur.wifiOnly),
                    autoSyncEnabled = sObj.optBoolean("autoSyncEnabled", cur.autoSyncEnabled),
                    autoSyncIntervalHours = sObj.optInt("autoSyncIntervalHours", cur.autoSyncIntervalHours).coerceIn(12, 24),
                    titleCaseMode = sObj.optString("titleCaseMode", cur.titleCaseMode),
                )
            )
            settingsUpdated = true
        }

        val arr = root.optJSONArray("saved_playlists") ?: root.optJSONArray("playlists")
        var addedCount = 0
        if (arr != null) {
            val existing = loadSavedPlaylists().toMutableList()
            val seen = existing.map { normalizeUrl(it.url) }.toMutableSet()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = normalizeUrl(o.optString("url"))
                if (url.isBlank() || url in seen) continue
                val title = o.optString("title").ifBlank { o.optString("name", url) }
                val count = o.optInt("songCount", o.optInt("song_count", 0))
                val last = o.optString("lastSync").ifBlank { o.optString("last_sync", nowFormatted()) }
                existing.add(0, SavedPlaylist(url = url, title = title, songCount = count, lastSync = last))
                seen.add(url)
                addedCount++
            }
            persistSavedPlaylists(existing)
        }
        return addedCount to settingsUpdated
    }

    fun loadRecentCollections(): List<RecentCollection> {
        val raw = prefs.getString("recent_collections_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url").trim()
                    val title = o.optString("title").trim()
                    if (url.isBlank() || title.isBlank()) continue
                    add(
                        RecentCollection(
                            id = o.optString("id").ifBlank { url },
                            title = title,
                            subtitle = o.optString("subtitle"),
                            url = url,
                            coverUrl = o.optString("coverUrl").takeIf { it.isNotBlank() },
                            kind = o.optString("kind").ifBlank { "playlist" },
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun recordRecentCollection(item: RecentCollection): List<RecentCollection> {
        val cur = loadRecentCollections().filterNot { it.url == item.url }.toMutableList()
        cur.add(0, item)
        val trimmed = cur.take(6)
        val arr = JSONArray()
        for (c in trimmed) {
            arr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("title", c.title)
                    put("subtitle", c.subtitle)
                    put("url", c.url)
                    put("coverUrl", c.coverUrl ?: "")
                    put("kind", c.kind)
                }
            )
        }
        prefs.edit().putString("recent_collections_json", arr.toString()).apply()
        return trimmed
    }

    companion object {
        fun normalizeUrl(raw: String): String {
            val s = raw.trim()
            if (!s.contains("spotify.com")) return s
            val qIdx = s.indexOf('?')
            return if (qIdx > 0) s.substring(0, qIdx) else s
        }

        fun nowFormatted(): String =
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")).format(Date())
    }
}
