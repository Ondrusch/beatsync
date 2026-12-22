package com.beatsync.app.data

enum class TrackStatus {
    READY,
    EXISTS,
    QUEUED,
    DOWNLOADING,
    SAVED,
    ERROR,
}

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Int = 0,
    val coverUrl: String? = null,
    val sourceUrl: String,
    val searchQuery: String? = null,
    val playlistName: String? = null,
    val index: Int = 1,
    val selected: Boolean = true,
    val status: TrackStatus = TrackStatus.READY,
    val progress: Float = 0f,
    val statusMessage: String = "Pronta",
    val savedFilePath: String? = null,
    val savedUri: String? = null,
)

data class LibraryTrack(
    val id: String,
    val title: String,
    val artist: String,
    val folderName: String,
    val durationSec: Int,
    val sizeBytes: Long,
    val uri: String,
    val displayPath: String,
) {
    fun toTrackItem(index: Int = 1): TrackItem = TrackItem(
        id = "lib_$id",
        title = title,
        artist = artist,
        durationSec = durationSec,
        sourceUrl = uri,
        playlistName = folderName,
        index = index,
        selected = false,
        status = TrackStatus.SAVED,
        progress = 1f,
        statusMessage = "Offline",
        savedFilePath = displayPath,
        savedUri = uri,
    )
}

data class AppSettings(
    val format: String = "mp3",
    val bitrate: String = "192k",
    val concurrency: Int = 4,
    val embedCover: Boolean = true,
    val cleanYouTubeTitles: Boolean = true,
    val playlistNumbering: Boolean = true,
    val folderByPlaylist: Boolean = true,
    val sponsorBlock: Boolean = false,
    val normalizeAudio: Boolean = false,
    val downloadLyrics: Boolean = false,
    val wifiOnly: Boolean = false,
    val autoSyncEnabled: Boolean = false,
    val autoSyncIntervalHours: Int = 24,
    val crossfadeSec: Int = 0,
    val bluetoothAutoPlay: Boolean = false,
    val pauseLowBattery: Boolean = true,
    val themeMode: String = "Escuro",
    val onboardingCompleted: Boolean = false,
    val coachTourCompleted: Boolean = false,
    val titleCaseMode: String = "Modo Título",
    val cookieFilePath: String = "",
    val customTreeUri: String = "",
    val customFolderLabel: String = "",
    val spotifyApiEnabled: Boolean = false,
    val spotifyClientId: String = "",
    val spotifyClientSecret: String = "",
    val streamDataSaverOnCellular: Boolean = true,
    val updateServerUrl: String = DEFAULT_OTA_SERVER_URL,
    val updateAuthToken: String = "",
)

const val DEFAULT_OTA_SERVER_URL = "https://beatsync.brunodev.com.br/dl"

data class AppStats(
    val totalListenSec: Long = 0L,
    val totalDownloadedCount: Int = 0,
)

data class HistoryTrackRecord(
    val title: String,
    val artist: String,
    val durationSec: Int,
    val downloaded: Boolean,
)

data class HistoryEntry(
    val query: String,
    val title: String,
    val date: String,
    val songCount: Int,
    val tracks: List<HistoryTrackRecord> = emptyList(),
)

data class SavedPlaylist(
    val url: String,
    val title: String,
    val songCount: Int,
    val lastSync: String,
)

data class LyricLine(
    val timeMs: Int,
    val text: String,
)

data class CustomOfflinePlaylist(
    val id: String,
    val name: String,
    val trackUris: List<String> = emptyList(),
)

data class RecentCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val coverUrl: String? = null,
    val kind: String = "playlist",
)
