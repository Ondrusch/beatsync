package com.beatsync.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import com.beatsync.app.data.AppUpdater
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.beatsync.app.AutoSyncWorker
import com.beatsync.app.BeatSyncApp
import com.beatsync.app.DownloadBatchCallbacks
import com.beatsync.app.DownloadForegroundService
import com.beatsync.app.data.AppSettings
import com.beatsync.app.data.AppStats
import com.beatsync.app.data.BeatSyncEngine
import com.beatsync.app.data.BeatSyncLogger
import com.beatsync.app.data.BeatSyncYtdl
import com.beatsync.app.data.CatalogItem
import com.beatsync.app.data.CatalogSearchResult
import com.beatsync.app.data.CustomOfflinePlaylist
import com.beatsync.app.data.DeezerApiClient
import com.beatsync.app.data.EqState
import com.beatsync.app.data.HistoryEntry
import com.beatsync.app.data.HistoryTrackRecord
import com.beatsync.app.data.LibraryScanner
import com.beatsync.app.data.LibraryToolsHelper
import com.beatsync.app.data.LibraryTrack
import com.beatsync.app.data.LogEntry
import com.beatsync.app.data.LogTag
import com.beatsync.app.data.LyricLine
import com.beatsync.app.data.MiniPlayerManager
import com.beatsync.app.data.PlayerState
import com.beatsync.app.data.RecentCollection
import com.beatsync.app.data.SavedPlaylist
import com.beatsync.app.data.SpotifyApiClient
import com.beatsync.app.data.StorageRepo
import com.beatsync.app.data.TitleFormatter
import com.beatsync.app.data.TrackItem
import com.beatsync.app.data.TrackStatus
import com.beatsync.app.data.WifiShareServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class ListFilterMode { ALL, ONLY_NEW, ONLY_ERROR }

data class BeatSyncUiState(
    val query: String = "",
    val playlistTitle: String = "",
    val tracks: List<TrackItem> = emptyList(),
    val textFilter: String = "",
    val statusFilter: ListFilterMode = ListFilterMode.ALL,
    val isSearching: Boolean = false,
    val isDownloading: Boolean = false,
    val overallProgress: Float = 0f,
    val statusBanner: String = "Pronto",
    val errorLogs: List<String> = emptyList(),
    val liveLogs: List<String> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val history: List<HistoryEntry> = emptyList(),
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val playlistQueue: List<String> = emptyList(),
    val libraryTracks: List<LibraryTrack> = emptyList(),
    val favoriteUris: Set<String> = emptySet(),
    val customPlaylists: List<CustomOfflinePlaylist> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val recentUris: List<String> = emptyList(),
    val wifiShareUrl: String? = null,
    val isLoadingPreviewId: String? = null,
    val currentLyrics: List<LyricLine> = emptyList(),
    val isLoadingLyrics: Boolean = false,
    val isScanningLibrary: Boolean = false,
    val isTrimming: Boolean = false,
    val isRunningBenchmark: Boolean = false,
    val isCheckingIntegrity: Boolean = false,
    val isExportingOtg: Boolean = false,
    val corruptedTracks: List<LibraryTrack> = emptyList(),
    val stats: AppStats = AppStats(),
    val catalogResult: CatalogSearchResult? = null,
    val catalogSource: String = "ytm", // "ytm" ou "spotify"
    val isSearchingCatalog: Boolean = false,
    val catalogDetailItem: CatalogItem? = null,
    val catalogDetailUrl: String? = null,
    val catalogDetailTracks: List<TrackItem> = emptyList(),
    val isLoadingCatalogDetail: Boolean = false,
    val recentCollections: List<RecentCollection> = emptyList(),
    val artistProfileName: String? = null,
    val artistProfileResult: CatalogSearchResult? = null,
    val isLoadingArtistProfile: Boolean = false,
    val toastMessage: String? = null,
    val isUpdatingEngine: Boolean = false,
    val availableUpdate: AppUpdater.Release? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadPct: Int? = null,
    val spotifyProxyAvailable: Boolean = false,
)

class BeatSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = StorageRepo(application)
    private val engine = BeatSyncEngine(application)
    private val nativeYtdl = BeatSyncYtdl()
    private val libraryScanner = LibraryScanner(application)
    private val miniPlayer = BeatSyncApp.sharedPlayer
    private val wifiShareServer = WifiShareServer(
        context = application,
        tracksProvider = { _uiState.value.libraryTracks },
        onLibraryChanged = { refreshLibrary() },
    )

    private val _uiState = MutableStateFlow(
        BeatSyncUiState(
            settings = repo.loadSettings(),
            history = repo.loadHistory(),
            savedPlaylists = repo.loadSavedPlaylists(),
            favoriteUris = repo.loadFavoriteUris(),
            customPlaylists = repo.loadCustomPlaylists(),
            playCounts = repo.loadPlayCounts(),
            recentUris = repo.loadRecentUris(),
            recentCollections = repo.loadRecentCollections(),
            stats = repo.loadStats(),
        )
    )
    val uiState: StateFlow<BeatSyncUiState> = _uiState.asStateFlow()

    val playerState: StateFlow<PlayerState> = miniPlayer.state
    val eqState: StateFlow<EqState> = miniPlayer.audioFx.state
    val eqPresets: List<String> = miniPlayer.audioFx.presets.keys.toList()
    val diagnosticLogs: StateFlow<List<LogEntry>> = BeatSyncLogger.entries
    val engineReady: StateFlow<Boolean> = BeatSyncApp.engineReady
    val engineError: StateFlow<String?> = BeatSyncApp.engineError

    private var downloadJob: Job? = null
    private val activeProcessIds = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var cancelRequested = false

    init {
        DownloadForegroundService.onCancelCallback = { cancelDownload() }
        val s = _uiState.value.settings
        miniPlayer.crossfadeSec = s.crossfadeSec
        miniPlayer.onTrackStarted = { tr ->
            val uri = tr.savedUri
            if (!uri.isNullOrBlank()) {
                val (counts, recents) = repo.recordTrackPlayed(uri)
                _uiState.update { it.copy(playCounts = counts, recentUris = recents) }
            }
        }
        miniPlayer.streamResolver = { tr, destFile ->
            val st = _uiState.value.settings
            val onWifi = isWifiConnected()
            val lowBw = st.streamDataSaverOnCellular && !onWifi
            val stream = engine.resolvePreviewStream(tr, preferLowBandwidth = lowBw)
            if (stream != null) {
                if (destFile.exists()) destFile.delete()
                nativeYtdl.downloadStreamParallel(stream, destFile) {}
                destFile.isFile && destFile.length() > 4096L
            } else {
                false
            }
        }
        miniPlayer.radioFetcher = { seed, playedKeys ->
            val q = seed.artist.split(",", "&", "feat.").firstOrNull()?.trim().orEmpty().ifBlank { seed.title }
            val res = runCatching { nativeYtdl.searchCatalog(q) }.getOrNull()
            res?.songs.orEmpty().mapNotNull { c ->
                val parts = c.subtitle.split("•", "·", "—", "|").map { it.trim() }.filter { p ->
                    p.isNotBlank() && !p.equals("Música", true) && !p.equals("Song", true) && !Regex("^\\d+:\\d{2}").matches(p)
                }
                val art = parts.firstOrNull().orEmpty().ifBlank { q }
                val key = "${c.title.lowercase()}|${art.lowercase()}"
                if (key in playedKeys) null else TrackItem(
                    id = "radio_${c.videoId ?: c.url.hashCode()}",
                    title = c.title,
                    artist = art,
                    durationSec = c.durationSec,
                    coverUrl = c.coverUrl,
                    sourceUrl = c.url,
                    searchQuery = if (c.videoId.isNullOrBlank()) "${c.title} $art" else null,
                )
            }.take(12)
        }
        miniPlayer.onStreamError = { msg -> showToast(msg) }
        AutoSyncWorker.schedule(application, s.autoSyncEnabled, s.autoSyncIntervalHours)
        refreshLibrary()
        if (s.updateServerUrl.isNotBlank()) {
            checkAppUpdate(silent = true)
            viewModelScope.launch {
                val proxyOk = SpotifyApiClient.checkProxyAvailable(s.updateServerUrl)
                _uiState.update { it.copy(spotifyProxyAvailable = proxyOk) }
            }
        }
    }

    override fun onCleared() {
        wifiShareServer.stop()
        miniPlayer.stop()
        super.onCleared()
    }

    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    fun onTextFilterChange(value: String) {
        _uiState.update { it.copy(textFilter = value) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun appendLiveLog(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val entry = "[$ts] $line"
        _uiState.update { state ->
            state.copy(liveLogs = (state.liveLogs + entry).takeLast(250))
        }
    }

    fun clearLiveLogs() {
        _uiState.update { it.copy(liveLogs = emptyList()) }
    }

    fun clearDiagnosticLogs() {
        BeatSyncLogger.clear()
    }

    fun runDiagnosticBenchmark() {
        if (_uiState.value.isRunningBenchmark) return
        _uiState.update { it.copy(isRunningBenchmark = true) }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    engine.runDiagnosticBenchmark(_uiState.value.settings)
                }
                showToast("✓ Benchmark concluído! Veja os tempos em RESUMO ★")
            } catch (e: Exception) {
                BeatSyncLogger.log(LogTag.ERROR, "Erro no benchmark: ${e.message}")
                showToast("Erro no benchmark: ${e.message}")
            } finally {
                _uiState.update { it.copy(isRunningBenchmark = false) }
            }
        }
    }

    private fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    // --- Mini Player ---

    fun playTrack(track: TrackItem) {
        val ok = miniPlayer.playTrack(track, _uiState.value.tracks)
        if (!ok) {
            showToast("Não foi possível reproduzir esta faixa.")
        }
    }

    fun togglePlayPause() = miniPlayer.togglePlayPause()
    fun playNext() = miniPlayer.playNext()
    fun playPrevious() = miniPlayer.playPrevious()
    fun playQueueIndex(index: Int) = miniPlayer.playAtIndex(index)

    fun playNextInQueue(track: TrackItem) {
        miniPlayer.playNextInQueue(track)
        showToast("Adicionada a seguir: ${track.title}")
    }

    fun removeFromQueue(index: Int) = miniPlayer.removeFromQueue(index)
    fun moveQueueItem(from: Int, to: Int) = miniPlayer.moveQueueItem(from, to)

    fun saveCurrentQueueAsPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val uris = miniPlayer.state.value.queue.mapNotNull { it.savedUri?.takeIf { u -> u.isNotBlank() } }.distinct()
        if (uris.isEmpty()) {
            showToast("Salve as faixas offline primeiro para criar uma playlist offline.")
            return
        }
        val newPl = CustomOfflinePlaylist(
            id = "pl_${System.currentTimeMillis()}",
            name = clean,
            trackUris = uris,
        )
        val updated = repo.loadCustomPlaylists() + newPl
        repo.saveCustomPlaylists(updated)
        _uiState.update { it.copy(customPlaylists = updated) }
        showToast("Playlist '$clean' criada com ${uris.size} faixa(s)!")
    }

    fun openArtistProfile(rawArtist: String) {
        val clean = rawArtist.split(",", "&", "feat.", "part.", "·", "•")
            .firstOrNull()?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("Artista", true) || clean.equals("YouTube Music", true)) return
        _uiState.update {
            it.copy(
                artistProfileName = clean,
                artistProfileResult = null,
                isLoadingArtistProfile = true,
            )
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { nativeYtdl.searchCatalog(clean) }.getOrNull()
            }
            _uiState.update {
                it.copy(
                    artistProfileResult = res,
                    isLoadingArtistProfile = false,
                )
            }
        }
    }

    fun closeArtistProfile() {
        _uiState.update {
            it.copy(
                artistProfileName = null,
                artistProfileResult = null,
                isLoadingArtistProfile = false,
            )
        }
    }

    private fun isWifiConnected(): Boolean {
        return runCatching {
            val cm = getApplication<Application>().getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
                as? android.net.ConnectivityManager ?: return@runCatching true
            val net = cm.activeNetwork ?: return@runCatching true
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching true
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
        }.getOrDefault(true)
    }
    fun seekTo(positionMs: Int) = miniPlayer.seekTo(positionMs)
    fun toggleShuffle() = miniPlayer.toggleShuffle()
    fun toggleRepeat() = miniPlayer.toggleRepeat()
    fun toggleRadioAutoplay() {
        miniPlayer.toggleRadioAutoplay()
        val on = miniPlayer.state.value.radioAutoplayEnabled
        showToast(if (on) "Rádio Automática ligada (toca similares ao fim)" else "Rádio Automática desligada")
    }

    fun saveCurrentStreamingTrackOffline() {
        val tr = miniPlayer.state.value.currentTrack ?: return
        if (!tr.savedUri.isNullOrBlank()) {
            showToast("Esta música já está salva na Biblioteca Offline!")
            return
        }
        showToast("Salvando '${tr.title}' offline em segundo plano...")
        viewModelScope.launch {
            val settings = _uiState.value.settings
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val (savedPath, _) = engine.downloadTrack(
                        track = tr.copy(index = 1, playlistName = "Salvas do Player"),
                        settings = settings,
                        processId = "player_save_${System.currentTimeMillis()}",
                        onLog = {},
                        onProgress = { _, _ -> },
                    )
                    savedPath.isNotBlank()
                }.getOrDefault(false)
            }
            if (ok) {
                showToast("✓ '${tr.title}' salva em Offline > Salvas do Player!")
                refreshLibrary()
            } else {
                showToast("Não foi possível salvar '${tr.title}' offline.")
            }
        }
    }
    fun setSleepTimerMinutes(minutes: Int) {
        miniPlayer.setSleepTimerMinutes(minutes)
        showToast("🌙 Sleep Timer ativado: $minutes min")
    }
    fun setSleepAtEndOfTrack() {
        miniPlayer.setSleepAtEndOfTrack()
        showToast("🌙 Player pausará ao fim desta música")
    }
    fun cancelSleepTimer() {
        miniPlayer.cancelSleepTimer()
        showToast("Sleep Timer desativado")
    }
    fun setEqEnabled(enabled: Boolean) = miniPlayer.audioFx.setEnabled(enabled)
    fun selectEqPreset(name: String) = miniPlayer.audioFx.selectPreset(name)
    fun setEqBandLevel(bandIndex: Int, pct: Int) = miniPlayer.audioFx.setBandLevel(bandIndex, pct)
    fun setBassBoost(pct: Int) = miniPlayer.audioFx.setBassBoost(pct)
    fun setPlaybackSpeed(speed: Float) = miniPlayer.setPlaybackSpeed(speed)

    // --- Prévia por Streaming antes de baixar ---

    fun playPreviewTrack(track: TrackItem) {
        if (!track.savedUri.isNullOrBlank()) {
            playTrack(track)
            return
        }
        if (_uiState.value.isLoadingPreviewId != null) return
        _uiState.update { it.copy(isLoadingPreviewId = track.id) }
        viewModelScope.launch {
            val previewFile = withContext(Dispatchers.IO) {
                val stream = engine.resolvePreviewStream(track) ?: return@withContext null
                val out = File(getApplication<Application>().cacheDir, "beatsync_preview_tmp.m4a")
                runCatching { out.delete() }
                val downloaded = nativeYtdl.downloadStreamParallel(stream, out) {}
                if (downloaded && out.isFile && out.length() > 4096L) out else null
            }
            _uiState.update { it.copy(isLoadingPreviewId = null) }
            if (previewFile != null) {
                val ok = miniPlayer.playLocalPreview(track, previewFile)
                if (!ok) showToast("Não foi possível tocar a prévia desta faixa.")
            } else {
                showToast("Prévia indisponível para esta faixa.")
            }
        }
    }

    // --- BeatSync Wi-Fi Share (Celular <-> PC sem cabo) ---

    fun toggleWifiShare() {
        if (wifiShareServer.isRunning) {
            wifiShareServer.stop()
            _uiState.update { it.copy(wifiShareUrl = null, toastMessage = "Wi-Fi Share desligado") }
        } else {
            val url = wifiShareServer.start()
            if (url != null) {
                _uiState.update { it.copy(wifiShareUrl = url, toastMessage = "Wi-Fi Share ativo em $url") }
            } else {
                showToast("Conecte-se a uma rede Wi-Fi para usar o Wi-Fi Share.")
            }
        }
    }

    // --- Playlists Offline Personalizadas ---

    fun createCustomPlaylist(name: String, initialTrackUri: String? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val newPl = CustomOfflinePlaylist(
            id = "pl_${System.currentTimeMillis()}",
            name = clean,
            trackUris = if (!initialTrackUri.isNullOrBlank()) listOf(initialTrackUri) else emptyList(),
        )
        val updated = _uiState.value.customPlaylists + newPl
        repo.saveCustomPlaylists(updated)
        _uiState.update { it.copy(customPlaylists = updated, toastMessage = "✓ Playlist '$clean' criada!") }
    }

    fun deleteCustomPlaylist(id: String) {
        val updated = _uiState.value.customPlaylists.filter { it.id != id }
        repo.saveCustomPlaylists(updated)
        _uiState.update { it.copy(customPlaylists = updated, toastMessage = "Playlist removida") }
    }

    fun toggleTrackInCustomPlaylist(playlistId: String, trackUri: String) {
        var added = false
        val updated = _uiState.value.customPlaylists.map { pl ->
            if (pl.id != playlistId) pl
            else if (trackUri in pl.trackUris) {
                added = false
                pl.copy(trackUris = pl.trackUris.filter { it != trackUri })
            } else {
                added = true
                pl.copy(trackUris = pl.trackUris + trackUri)
            }
        }
        repo.saveCustomPlaylists(updated)
        _uiState.update {
            it.copy(
                customPlaylists = updated,
                toastMessage = if (added) "✓ Adicionada à playlist" else "Removida da playlist",
            )
        }
    }

    // --- Detector & Limpador de Duplicadas na Biblioteca Offline ---

    fun findOfflineDuplicates(): List<LibraryTrack> {
        val seen = HashSet<String>()
        val extras = mutableListOf<LibraryTrack>()
        for (tr in _uiState.value.libraryTracks) {
            val normTitle = tr.title.lowercase().replace(Regex("""^\d+\.\s*"""), "").filter { it.isLetterOrDigit() }
            val normArtist = tr.artist.lowercase().filter { it.isLetterOrDigit() }
            val key = "$normTitle|$normArtist"
            if (normTitle.length >= 3 && !seen.add(key)) {
                extras.add(tr)
            }
        }
        return extras
    }

    fun deleteOfflineDuplicates() {
        val extras = findOfflineDuplicates()
        if (extras.isEmpty()) {
            showToast("Nenhuma música duplicada encontrada!")
            return
        }
        viewModelScope.launch {
            var removed = 0
            withContext(Dispatchers.IO) {
                for (tr in extras) {
                    if (libraryScanner.deleteTrack(tr)) removed++
                }
            }
            showToast("🧹 $removed cópia(s) duplicada(s) apagada(s)!")
            refreshLibrary()
        }
    }

    // --- Fila Multi-Playlist ---

    fun addToPlaylistQueue(rawUrl: String = _uiState.value.query) {
        val url = rawUrl.trim()
        if (url.isBlank()) {
            showToast("Cole um link para adicionar à fila.")
            return
        }
        val cur = _uiState.value.playlistQueue
        if (url in cur) {
            showToast("Este link já está na fila.")
            return
        }
        _uiState.update {
            it.copy(
                playlistQueue = cur + url,
                query = "",
                toastMessage = "+ Adicionada à fila (${cur.size + 1} playlist(s))",
            )
        }
    }

    fun removeFromPlaylistQueue(url: String) {
        _uiState.update { it.copy(playlistQueue = it.playlistQueue.filter { u -> u != url }) }
    }

    fun clearPlaylistQueue() {
        _uiState.update { it.copy(playlistQueue = emptyList()) }
    }

    private fun processNextQueuedPlaylist() {
        val nextUrl = _uiState.value.playlistQueue.firstOrNull() ?: return
        _uiState.update { it.copy(playlistQueue = it.playlistQueue.drop(1)) }
        search(overrideQuery = nextUrl, autoDownloadOnlyNew = true)
    }

    fun startPlaylistQueue() {
        if (_uiState.value.isDownloading || _uiState.value.isSearching) return
        if (_uiState.value.playlistQueue.isEmpty()) {
            showToast("A fila de playlists está vazia.")
            return
        }
        processNextQueuedPlaylist()
    }

    fun renameLibraryTrack(track: LibraryTrack, newTitle: String, newArtist: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { libraryScanner.renameTrack(track, newTitle, newArtist) }
            if (ok) {
                showToast("✓ Faixa renomeada!")
                refreshLibrary()
            } else {
                showToast("Não foi possível renomear este arquivo.")
            }
        }
    }

    fun deleteLibraryFolder(folderName: String) {
        viewModelScope.launch {
            val targets = _uiState.value.libraryTracks.filter { it.folderName == folderName }
            var removed = 0
            withContext(Dispatchers.IO) {
                for (tr in targets) {
                    if (libraryScanner.deleteTrack(tr)) removed++
                }
            }
            showToast("$removed faixa(s) removida(s) de '$folderName'")
            refreshLibrary()
        }
    }

    fun deleteLibraryTracks(tracks: List<LibraryTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            var removed = 0
            withContext(Dispatchers.IO) {
                for (tr in tracks) {
                    if (libraryScanner.deleteTrack(tr)) removed++
                }
            }
            showToast("$removed música(s) apagada(s) do celular")
            refreshLibrary()
        }
    }

    fun stopPlayer() = miniPlayer.stop()

    fun completeOnboarding() {
        updateSettings { it.copy(onboardingCompleted = true) }
        refreshLibrary()
    }

    fun reopenOnboarding() {
        updateSettings { it.copy(onboardingCompleted = false) }
    }

    fun completeCoachTour() {
        updateSettings { it.copy(coachTourCompleted = true) }
    }

    fun reopenCoachTour() {
        updateSettings { it.copy(coachTourCompleted = false) }
    }

    fun checkAppUpdate(silent: Boolean = false) {
        val s = _uiState.value.settings
        if (s.updateServerUrl.isBlank()) {
            if (!silent) showToast("Informe a URL do servidor de atualizações acima.")
            return
        }
        if (_uiState.value.isCheckingUpdate) return
        _uiState.update { it.copy(isCheckingUpdate = true) }
        viewModelScope.launch {
            val (rel, err) = withContext(Dispatchers.IO) {
                AppUpdater.check(getApplication(), s.updateServerUrl, s.updateAuthToken)
            }
            _uiState.update { it.copy(isCheckingUpdate = false, availableUpdate = rel) }
            if (!silent) {
                when {
                    err != null -> showToast("Atualização: $err")
                    rel != null -> showToast("Nova versão disponível: v${rel.versionName}!")
                    else -> showToast("BeatSync já está na versão mais recente (v${AppUpdater.installedVersionName(getApplication())}).")
                }
            }
        }
    }

    fun installAvailableUpdate(activity: Activity) {
        val rel = _uiState.value.availableUpdate ?: return
        val s = _uiState.value.settings
        if (_uiState.value.updateDownloadPct != null) return
        _uiState.update { it.copy(updateDownloadPct = 0) }
        viewModelScope.launch(Dispatchers.IO) {
            AppUpdater.downloadAndInstall(
                activity = activity,
                serverUrl = s.updateServerUrl,
                token = s.updateAuthToken,
                rel = rel,
                onProgress = { pct ->
                    _uiState.update { it.copy(updateDownloadPct = pct) }
                },
                onError = { err ->
                    _uiState.update { it.copy(updateDownloadPct = null) }
                    showToast(err)
                },
            )
            _uiState.update { it.copy(updateDownloadPct = null) }
        }
    }

    fun dismissUpdateBanner() {
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun toggleFavoriteUri(uri: String?) {
        if (uri.isNullOrBlank()) return
        val updated = repo.toggleFavoriteUri(uri)
        _uiState.update { it.copy(favoriteUris = updated) }
    }

    private var lastLyricsTrackId: String? = null
    fun loadLyricsForCurrentTrack() {
        val tr = playerState.value.currentTrack ?: return
        if (lastLyricsTrackId == tr.id && _uiState.value.currentLyrics.isNotEmpty()) return
        lastLyricsTrackId = tr.id
        _uiState.update { it.copy(isLoadingLyrics = true, currentLyrics = emptyList()) }
        viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) {
                engine.fetchSyncedLyricsLines(tr.title, tr.artist)
            }
            _uiState.update { it.copy(isLoadingLyrics = false, currentLyrics = lines) }
        }
    }

    fun trimLibraryTrack(track: LibraryTrack, startSec: Int, endSec: Int) {
        if (_uiState.value.isTrimming) return
        _uiState.update { it.copy(isTrimming = true, statusBanner = "Recortando áudio...") }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    engine.trimAudioTrack(
                        sourceUri = track.uri,
                        title = track.title,
                        artist = track.artist,
                        startSec = startSec,
                        endSec = endSec,
                        settings = _uiState.value.settings,
                    )
                }
            }
            res.onSuccess { (path, _) ->
                _uiState.update { it.copy(isTrimming = false, statusBanner = "Pronto", toastMessage = "✂ Recorte salvo: $path") }
                refreshLibrary()
            }.onFailure { err ->
                _uiState.update { it.copy(isTrimming = false, statusBanner = "Pronto", toastMessage = "Erro no recorte: ${err.message}") }
            }
        }
    }

    fun exportM3uToUri(uri: Uri, tracks: List<LibraryTrack>) {
        if (tracks.isEmpty()) {
            showToast("Nenhuma faixa para exportar.")
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val extRoot = android.os.Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
                    fun resolveAbsolutePath(tr: LibraryTrack): String {
                        val rawUri = runCatching { Uri.parse(tr.uri) }.getOrNull()
                        if (rawUri != null && rawUri.scheme == "content" && tr.uri.contains("media")) {
                            runCatching {
                                ctx.contentResolver.query(
                                    rawUri,
                                    arrayOf(android.provider.MediaStore.Audio.Media.DATA),
                                    null,
                                    null,
                                    null,
                                )?.use { c ->
                                    if (c.moveToFirst()) {
                                        val p = c.getString(0)
                                        if (!p.isNullOrBlank()) return p
                                    }
                                }
                            }
                        }
                        val dp = tr.displayPath.trim().replace("//", "/")
                        return when {
                            dp.startsWith("/") -> dp
                            dp.startsWith("Music/", ignoreCase = true) ||
                                dp.startsWith("Download/", ignoreCase = true) -> "$extRoot/$dp"
                            else -> "$extRoot/Music/BeatSync/$dp"
                        }
                    }

                    val m3u = buildString {
                        appendLine("#EXTM3U")
                        for (tr in tracks) {
                            appendLine("#EXTINF:${tr.durationSec},${tr.artist} - ${tr.title}")
                            appendLine(resolveAbsolutePath(tr))
                        }
                    }
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(m3u.toByteArray(Charsets.UTF_8))
                    } ?: error("Não foi possível gravar o arquivo .m3u.")
                }
            }
            res.onSuccess { showToast("Playlist .m3u exportada (${tracks.size} faixas)!") }
                .onFailure { showToast("Erro ao exportar .m3u: ${it.message}") }
        }
    }

    // --- Biblioteca Offline ---

    fun refreshLibrary() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningLibrary = true) }
            val items = withContext(Dispatchers.IO) {
                libraryScanner.scan(_uiState.value.settings)
            }
            _uiState.update { it.copy(libraryTracks = items, isScanningLibrary = false) }
        }
    }

    fun playLibraryList(list: List<LibraryTrack>, startTrack: LibraryTrack? = null, shuffle: Boolean = false) {
        if (list.isEmpty()) {
            showToast("Nenhuma música offline encontrada.")
            return
        }
        val ordered = if (shuffle) list.shuffled() else list
        val trackItems = ordered.mapIndexed { idx, lt -> lt.toTrackItem(idx + 1) }
        val target = if (startTrack != null) {
            trackItems.firstOrNull { it.savedUri == startTrack.uri } ?: trackItems.first()
        } else {
            trackItems.first()
        }
        if (shuffle && !playerState.value.shuffleEnabled) {
            miniPlayer.toggleShuffle()
        }
        val ok = miniPlayer.playTrack(target, trackItems)
        if (!ok) showToast("Não foi possível reproduzir este arquivo.")
    }

    fun deleteLibraryTrack(track: LibraryTrack) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { libraryScanner.deleteTrack(track) }
            if (ok) {
                if (playerState.value.currentTrack?.savedUri == track.uri) {
                    miniPlayer.stop()
                }
                _uiState.update { state ->
                    state.copy(
                        libraryTracks = state.libraryTracks.filter { it.uri != track.uri },
                        toastMessage = "Faixa removida: ${track.title}",
                    )
                }
            } else {
                showToast("Não foi possível apagar o arquivo.")
            }
        }
    }

    // --- Login YouTube WebView, Auto-Sync e Backup JSON ---

    fun onCookiesSavedFromWebView(path: String) {
        updateSettings { it.copy(cookieFilePath = path) }
        showToast("✓ Login do YouTube salvo com sucesso!")
    }

    fun setAutoSync(enabled: Boolean, intervalHours: Int = _uiState.value.settings.autoSyncIntervalHours) {
        val h = intervalHours.coerceIn(12, 24)
        updateSettings { it.copy(autoSyncEnabled = enabled, autoSyncIntervalHours = h) }
        AutoSyncWorker.schedule(getApplication(), enabled, h)
        showToast(
            if (enabled) "✓ Auto-Sync ativado (a cada ${h}h, só no Wi-Fi)"
            else "Auto-Sync desativado"
        )
    }

    fun exportBackupToUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val json = repo.exportBackupJson()
                    ctx.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Não foi possível gravar o arquivo.")
                }
            }
            res.onSuccess { showToast("✓ Backup exportado com sucesso!") }
                .onFailure { showToast("Erro ao exportar backup: ${it.message}") }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Não foi possível ler o arquivo.")
                    repo.importBackupJson(text)
                }
            }
            res.onSuccess { (added, _) ->
                val newSettings = repo.loadSettings()
                val newPlaylists = repo.loadSavedPlaylists()
                AutoSyncWorker.schedule(ctx, newSettings.autoSyncEnabled, newSettings.autoSyncIntervalHours)
                _uiState.update {
                    it.copy(
                        settings = newSettings,
                        savedPlaylists = newPlaylists,
                        toastMessage = "✓ Backup importado ($added playlist(s) adicionada(s))!",
                    )
                }
            }.onFailure { showToast("Erro ao importar backup: ${it.message}") }
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    // --- Pasta personalizada (SAF) e cookies.txt ---

    fun setCustomOutputTree(uri: Uri) {
        val ctx = getApplication<Application>()
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val doc = DocumentFile.fromTreeUri(ctx, uri)
        val label = doc?.name?.takeIf { it.isNotBlank() } ?: "Pasta personalizada"
        updateSettings { it.copy(customTreeUri = uri.toString(), customFolderLabel = label) }
        showToast("✓ Pasta definida: $label")
    }

    fun resetOutputFolder() {
        updateSettings { it.copy(customTreeUri = "", customFolderLabel = "") }
        showToast("Pasta restaurada para Music/BeatSync/")
    }

    fun importCookieUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dest = File(ctx.filesDir, "cookies.txt")
                    ctx.contentResolver.openInputStream(uri)?.use { inp ->
                        dest.outputStream().use { out -> inp.copyTo(out) }
                    } ?: error("Não foi possível ler o arquivo selecionado.")
                    dest.absolutePath
                }
            }
            result.onSuccess { path ->
                updateSettings { it.copy(cookieFilePath = path) }
                showToast("✓ cookies.txt importado com sucesso!")
            }.onFailure { err ->
                showToast("Erro ao importar cookies: ${err.message}")
            }
        }
    }

    fun clearCookieFile() {
        val cur = _uiState.value.settings.cookieFilePath
        if (cur.isNotBlank()) runCatching { File(cur).delete() }
        updateSettings { it.copy(cookieFilePath = "") }
        showToast("cookies.txt removido")
    }

    // --- Busca e Seleção ---

    fun isCurrentQuerySaved(): Boolean {
        val norm = StorageRepo.normalizeUrl(_uiState.value.query)
        if (norm.isBlank()) return false
        return _uiState.value.savedPlaylists.any { StorageRepo.normalizeUrl(it.url) == norm }
    }

    fun onIncomingSharedText(text: String) {
        val urlMatch = Regex("""https?://\S+""").find(text)?.value ?: text.trim()
        if (urlMatch.isNotBlank()) {
            _uiState.update { it.copy(query = urlMatch) }
            search()
        }
    }

    fun search(overrideQuery: String? = null, autoDownloadOnlyNew: Boolean = false) {
        val q = (overrideQuery ?: _uiState.value.query).trim()
        if (q.isEmpty()) {
            showToast("Cole um link do Spotify/YT Music ou digite uma busca.")
            return
        }
        if (_uiState.value.isSearching || _uiState.value.isDownloading) return

        val label = when {
            engine.isSpotifyUrl(q) -> "Carregando do Spotify..."
            engine.isYouTubeUrl(q) -> "Carregando do YouTube Music..."
            else -> "Buscando no YouTube Music..."
        }
        _uiState.update {
            it.copy(
                query = q,
                isSearching = true,
                statusBanner = label,
                textFilter = "",
                statusFilter = ListFilterMode.ALL,
            )
        }

        viewModelScope.launch {
            val tSearch = System.currentTimeMillis()
            try {
                val (title, tracks) = withContext(Dispatchers.IO) {
                    engine.search(q, _uiState.value.settings)
                }
                val searchElapsed = formatElapsed(System.currentTimeMillis() - tSearch)
                val histRecords = tracks.map {
                    HistoryTrackRecord(it.title, it.artist, it.durationSec, it.status == TrackStatus.EXISTS)
                }
                val newHistory = repo.saveHistoryEntry(
                    HistoryEntry(
                        query = q,
                        title = title,
                        date = StorageRepo.nowFormatted(),
                        songCount = tracks.size,
                        tracks = histRecords,
                    )
                )
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        playlistTitle = title,
                        tracks = tracks,
                        history = newHistory,
                        statusBanner = "${tracks.size} faixa(s) carregada(s) em $searchElapsed",
                    )
                }
                if (autoDownloadOnlyNew) {
                    selectOnlyNew(applyFilter = false)
                    val selected = _uiState.value.tracks.filter { it.selected }
                    if (selected.isEmpty()) {
                        showToast("Playlist já está 100% sincronizada!")
                    } else {
                        startDownload()
                    }
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Erro ao buscar"
                appendLiveLog("ERRO [Busca]: $msg")
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        statusBanner = "Erro na busca",
                        errorLogs = it.errorLogs + "[Busca] $msg",
                        toastMessage = msg,
                    )
                }
            }
        }
    }

    fun toggleTrackSelected(trackId: String) {
        _uiState.update { state ->
            state.copy(
                tracks = state.tracks.map { if (it.id == trackId) it.copy(selected = !it.selected) else it }
            )
        }
    }

    fun toggleOnlyNewFilter() {
        val current = _uiState.value.statusFilter
        if (current == ListFilterMode.ONLY_NEW) {
            _uiState.update { it.copy(statusFilter = ListFilterMode.ALL, statusBanner = "Mostrando todas as faixas") }
        } else {
            selectOnlyNew(applyFilter = true)
        }
    }

    private fun selectOnlyNew(applyFilter: Boolean) {
        _uiState.update { state ->
            val updated = state.tracks.map { t ->
                val isNew = t.status != TrackStatus.EXISTS && t.status != TrackStatus.SAVED
                t.copy(selected = isNew)
            }
            val newCount = updated.count { it.selected }
            state.copy(
                tracks = updated,
                statusFilter = if (applyFilter) ListFilterMode.ONLY_NEW else state.statusFilter,
                statusBanner = "$newCount faixa(s) nova(s) selecionada(s)",
            )
        }
    }

    fun toggleOnlyErrorFilter() {
        val current = _uiState.value.statusFilter
        if (current == ListFilterMode.ONLY_ERROR) {
            _uiState.update { it.copy(statusFilter = ListFilterMode.ALL, statusBanner = "Mostrando todas as faixas") }
        } else {
            val errs = _uiState.value.tracks.count { it.status == TrackStatus.ERROR }
            _uiState.update {
                it.copy(
                    statusFilter = ListFilterMode.ONLY_ERROR,
                    statusBanner = if (errs == 0) "Nenhuma faixa com erro" else "Mostrando $errs faixa(s) com erro",
                )
            }
        }
    }

    fun deselectDuplicates() {
        val seen = mutableSetOf<String>()
        var dups = 0
        _uiState.update { state ->
            val updated = state.tracks.map { t ->
                val key = "${t.title.lowercase().filter { it.isLetterOrDigit() }}|${t.artist.lowercase().filter { it.isLetterOrDigit() }}"
                if (key in seen) {
                    dups++
                    t.copy(selected = false)
                } else {
                    seen.add(key)
                    t
                }
            }
            state.copy(
                tracks = updated,
                toastMessage = if (dups > 0) "$dups duplicada(s) desmarcada(s)" else "Nenhuma duplicada encontrada",
            )
        }
    }

    fun selectAll(select: Boolean) {
        _uiState.update { state ->
            val visibleIds = visibleTracks(state).map { it.id }.toSet()
            state.copy(
                tracks = state.tracks.map { if (it.id in visibleIds) it.copy(selected = select) else it }
            )
        }
    }

    fun clearFilters() {
        _uiState.update { it.copy(textFilter = "", statusFilter = ListFilterMode.ALL) }
    }

    fun clearTrackList() {
        if (_uiState.value.isDownloading) {
            showToast("Pare o download antes de limpar a lista.")
            return
        }
        _uiState.update {
            it.copy(
                query = "",
                playlistTitle = "",
                tracks = emptyList(),
                textFilter = "",
                statusFilter = ListFilterMode.ALL,
                overallProgress = 0f,
                statusBanner = "Pronto",
            )
        }
    }

    fun visibleTracks(state: BeatSyncUiState = _uiState.value): List<TrackItem> {
        val term = state.textFilter.trim().lowercase()
        return state.tracks.filter { t ->
            val matchText = term.isEmpty() ||
                t.title.lowercase().contains(term) ||
                t.artist.lowercase().contains(term)
            val matchStatus = when (state.statusFilter) {
                ListFilterMode.ALL -> true
                ListFilterMode.ONLY_NEW -> t.status != TrackStatus.EXISTS && t.status != TrackStatus.SAVED
                ListFilterMode.ONLY_ERROR -> t.status == TrackStatus.ERROR
            }
            matchText && matchStatus
        }
    }

    // --- Download (Paralelo 1x / 2x / 3x) ---

    fun downloadSingleTrack(track: TrackItem) {
        startDownload(customTargets = listOf(track))
    }

    fun startDownload(onlyFailed: Boolean = false, customTargets: List<TrackItem>? = null) {
        if (_uiState.value.isDownloading) return
        if (!engineReady.value) {
            showToast("Motor de áudio ainda carregando, aguarde 2 segundos...")
            return
        }
        if (_uiState.value.settings.wifiOnly && !isOnWifi()) {
            showToast("Modo 'Apenas no Wi-Fi' ativo. Conecte no Wi-Fi ou desative em Config.")
            return
        }
        val targets = customTargets ?: if (onlyFailed) {
            _uiState.value.tracks.filter { it.status == TrackStatus.ERROR }
        } else {
            _uiState.value.tracks.filter { it.selected }
        }
        if (targets.isEmpty()) {
            showToast("Marque ao menos uma faixa para baixar.")
            return
        }

        val targetIds = targets.map { it.id }.toSet()
        val settings = _uiState.value.settings
        val concurrency = settings.concurrency.coerceIn(1, 6)

        _uiState.update { state ->
            state.copy(
                isDownloading = true,
                overallProgress = 0f,
                statusBanner = "Baixando 0/${targets.size} (${concurrency}x)...",
                tracks = state.tracks.map {
                    if (it.id in targetIds) it.copy(status = TrackStatus.QUEUED, progress = 0f, statusMessage = "Na fila")
                    else it
                },
            )
        }

        // Executa o lote 100% dentro do DownloadForegroundService (Dispatchers.IO independente da tela!)
        val batchStartMs = System.currentTimeMillis()
        val ctx = getApplication<Application>()
        DownloadForegroundService.enqueueBatch(
            context = ctx,
            targets = targets,
            settings = settings,
            callbacks = DownloadBatchCallbacks(
                onTrackUpdate = { trackId, status, progress, msg, savedPath, savedUri ->
                    updateTrack(trackId) { cur ->
                        cur.copy(
                            status = status,
                            progress = progress,
                            statusMessage = msg,
                            savedFilePath = savedPath ?: cur.savedFilePath,
                            savedUri = savedUri ?: cur.savedUri,
                        )
                    }
                },
                onOverallUpdate = { progress, banner ->
                    _uiState.update { it.copy(overallProgress = progress, statusBanner = banner) }
                },
                onLiveLog = { line -> appendLiveLog(line) },
                onErrorLog = { err -> _uiState.update { it.copy(errorLogs = it.errorLogs + err) } },
                onFinished = { okCount, errCount, cancelled ->
                    val stateNow = _uiState.value
                    if (stateNow.query.isNotBlank() && stateNow.tracks.isNotEmpty()) {
                        val updatedHistory = repo.saveHistoryEntry(
                            HistoryEntry(
                                query = stateNow.query,
                                title = stateNow.playlistTitle.ifBlank { stateNow.query },
                                date = StorageRepo.nowFormatted(),
                                songCount = stateNow.tracks.size,
                                tracks = stateNow.tracks.map {
                                    HistoryTrackRecord(
                                        it.title,
                                        it.artist,
                                        it.durationSec,
                                        it.status == TrackStatus.SAVED || it.status == TrackStatus.EXISTS,
                                    )
                                },
                            )
                        )
                        _uiState.update { it.copy(history = updatedHistory) }
                    }

                    val elapsedMs = (System.currentTimeMillis() - batchStartMs).coerceAtLeast(100L)
                    val elapsedStr = formatElapsed(elapsedMs)
                    val avgPart = if (okCount >= 2) {
                        val avgSec = (elapsedMs / 1000.0) / okCount.toDouble()
                        String.format(Locale.US, " · %.1fs/faixa", avgSec)
                    } else ""
                    val finalMsg = if (cancelled) {
                        "Interrompido — $okCount baixada(s) em $elapsedStr"
                    } else if (errCount > 0) {
                        "Concluído — $okCount OK, $errCount falha(s) em $elapsedStr$avgPart"
                    } else {
                        "Concluído — $okCount OK em $elapsedStr$avgPart"
                    }
                    if (okCount > 0) {
                        repo.incrementDownloadedCount(okCount)
                        refreshLibrary()
                    }
                    _uiState.update {
                        it.copy(
                            isDownloading = false,
                            statusBanner = finalMsg,
                            toastMessage = finalMsg,
                            stats = repo.loadStats(),
                        )
                    }
                    if (!cancelled && _uiState.value.playlistQueue.isNotEmpty()) {
                        processNextQueuedPlaylist()
                    }
                },
            ),
        )
    }

    fun cancelDownload() {
        DownloadForegroundService.requestCancel(getApplication())
        _uiState.update { it.copy(isDownloading = false, statusBanner = "Download interrompido") }
    }

    private fun updateTrack(trackId: String, transform: (TrackItem) -> TrackItem) {
        _uiState.update { state ->
            state.copy(tracks = state.tracks.map { if (it.id == trackId) transform(it) else it })
        }
    }

    fun toggleFavoriteSync() {
        val q = _uiState.value.query.trim()
        if (q.isBlank()) {
            showToast("Cole uma URL para salvar em Sync.")
            return
        }
        val title = _uiState.value.playlistTitle.ifBlank { q }
        val (saved, list) = repo.toggleSavedPlaylist(q, title, _uiState.value.tracks.size)
        _uiState.update {
            it.copy(
                savedPlaylists = list,
                toastMessage = if (saved) "★ Salva em Sync!" else "Removida de Sync",
            )
        }
    }

    fun deleteSavedPlaylist(url: String) {
        _uiState.update { it.copy(savedPlaylists = repo.deleteSavedPlaylist(url)) }
    }

    fun deleteHistoryEntry(query: String) {
        _uiState.update { it.copy(history = repo.deleteHistory(query)) }
    }

    fun clearHistory() {
        repo.clearHistory()
        _uiState.update { it.copy(history = emptyList(), toastMessage = "Histórico limpo") }
    }

    fun clearLogs() {
        _uiState.update { it.copy(errorLogs = emptyList()) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        repo.saveSettings(updated)
        miniPlayer.crossfadeSec = updated.crossfadeSec
        _uiState.update { it.copy(settings = updated) }
    }

    fun updateYtDlpEngine() {
        if (_uiState.value.isUpdatingEngine) return
        _uiState.update { it.copy(isUpdatingEngine = true, statusBanner = "Atualizando yt-dlp...") }
        viewModelScope.launch {
            val msg = try {
                withContext(Dispatchers.IO) { engine.updateYtDlp() }
            } catch (e: Exception) {
                "Erro ao atualizar: ${e.message}"
            }
            _uiState.update {
                it.copy(isUpdatingEngine = false, statusBanner = msg, toastMessage = msg)
            }
        }
    }

    fun formatDisplayTitle(raw: String): String =
        TitleFormatter.standardizeTitle(raw, _uiState.value.settings.titleCaseMode)

    fun refreshStats() {
        _uiState.update { it.copy(stats = repo.loadStats()) }
    }

    fun scanLibraryIntegrity() {
        if (_uiState.value.isCheckingIntegrity) return
        _uiState.update { it.copy(isCheckingIntegrity = true, statusBanner = "Verificando integridade dos arquivos...") }
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            val bad = withContext(Dispatchers.IO) {
                LibraryToolsHelper.findCorruptedTracks(getApplication(), _uiState.value.libraryTracks)
            }
            val dt = formatElapsed(System.currentTimeMillis() - t0)
            val msg = if (bad.isEmpty()) "✓ Biblioteca íntegra em $dt!" else "⚠ ${bad.size} corrompido(s) encontrado(s) em $dt"
            _uiState.update {
                it.copy(
                    isCheckingIntegrity = false,
                    corruptedTracks = bad,
                    statusBanner = msg,
                    toastMessage = msg,
                )
            }
        }
    }

    fun deleteCorruptedTracks() {
        val bad = _uiState.value.corruptedTracks
        if (bad.isEmpty()) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                var count = 0
                for (tr in bad) {
                    if (libraryScanner.deleteTrack(tr)) count++
                }
                count
            }
            _uiState.update {
                it.copy(
                    corruptedTracks = emptyList(),
                    toastMessage = "🗑 $removed arquivo(s) corrompido(s) removido(s)!",
                )
            }
            refreshLibrary()
        }
    }

    fun exportFolderToOtgPioneer(tracks: List<LibraryTrack>, destTreeUri: Uri, folderName: String) {
        if (_uiState.value.isExportingOtg || tracks.isEmpty()) return
        _uiState.update { it.copy(isExportingOtg = true, statusBanner = "Exportando para Pendrive OTG...") }
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            val (_, msg) = withContext(Dispatchers.IO) {
                LibraryToolsHelper.exportFolderToOtgPioneer(
                    context = getApplication(),
                    tracks = tracks,
                    destTreeUri = destTreeUri,
                    folderName = folderName,
                ) { cur, tot ->
                    _uiState.update { it.copy(statusBanner = "Pendrive OTG: $cur/$tot...") }
                }
            }
            val finalMsg = "$msg (${formatElapsed(System.currentTimeMillis() - t0)})"
            _uiState.update {
                it.copy(
                    isExportingOtg = false,
                    statusBanner = finalMsg,
                    toastMessage = finalMsg,
                )
            }
        }
    }

    private fun formatElapsed(elapsedMs: Long): String {
        val sec = elapsedMs.coerceAtLeast(100L) / 1000.0
        return if (sec >= 60.0) {
            val m = (sec / 60).toInt()
            val s = (sec % 60).toInt()
            "${m}m ${s.toString().padStart(2, '0')}s"
        } else {
            String.format(Locale.US, "%.1fs", sec)
        }
    }

    fun editOfflineTrackTags(
        track: LibraryTrack,
        newTitle: String,
        newArtist: String,
        newAlbum: String,
        newCoverUri: Uri?,
    ) {
        viewModelScope.launch {
            val (ok, msg) = withContext(Dispatchers.IO) {
                LibraryToolsHelper.editTrackTagsAndCover(
                    context = getApplication(),
                    track = track,
                    newTitle = newTitle,
                    newArtist = newArtist,
                    newAlbum = newAlbum,
                    newCoverUri = newCoverUri,
                )
            }
            showToast(msg)
            if (ok) refreshLibrary()
        }
    }

    fun setOfflineTrackAsRingtone(track: LibraryTrack) {
        viewModelScope.launch {
            val (_, msg) = withContext(Dispatchers.IO) {
                LibraryToolsHelper.setAsRingtone(getApplication(), track)
            }
            showToast(msg)
        }
    }

    fun setCatalogSource(source: String) {
        val clean = when (source) {
            "spotify" -> "spotify"
            "deezer" -> "deezer"
            else -> "ytm"
        }
        _uiState.update { it.copy(catalogSource = clean) }
        val prevQ = _uiState.value.catalogResult?.query.orEmpty()
        if (prevQ.isNotBlank()) {
            searchCatalog(prevQ)
        }
    }

    fun testSpotifyApiCredentials(clientId: String, clientSecret: String) {
        updateSettings {
            it.copy(
                spotifyClientId = clientId.trim(),
                spotifyClientSecret = clientSecret.trim(),
            )
        }
        viewModelScope.launch {
            val (_, msg) = SpotifyApiClient.testCredentials(clientId, clientSecret)
            showToast(msg)
        }
    }

    fun searchCatalog(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val st = _uiState.value
        val hasCustomSpotify = st.settings.spotifyApiEnabled &&
            st.settings.spotifyClientId.isNotBlank() &&
            st.settings.spotifyClientSecret.isNotBlank()
        val useSpotifyCustom = st.catalogSource == "spotify" && hasCustomSpotify
        val useDeezer = st.catalogSource == "deezer"
        _uiState.update { it.copy(isSearchingCatalog = true) }
        viewModelScope.launch {
            val res = when {
                useSpotifyCustom -> SpotifyApiClient.searchCatalog(
                    q,
                    st.settings.spotifyClientId,
                    st.settings.spotifyClientSecret,
                )
                useDeezer -> DeezerApiClient.searchCatalog(q)
                else -> runCatching { nativeYtdl.searchCatalog(q) }.getOrNull()
            }
            if (res == null && useSpotifyCustom) {
                showToast("Falha na API do Spotify. Verifique Client ID/Secret (requer conta Premium) ou use Deezer / YT Music.")
            } else if (res == null && useDeezer) {
                showToast("Falha ao consultar o Deezer. Tente novamente.")
            }
            _uiState.update {
                it.copy(
                    isSearchingCatalog = false,
                    catalogResult = res,
                )
            }
        }
    }

    fun inspectCatalogCollection(item: CatalogItem) {
        val updatedRecents = repo.recordRecentCollection(
            RecentCollection(
                id = item.url,
                title = item.title,
                subtitle = item.subtitle,
                url = item.url,
                coverUrl = item.coverUrl,
                kind = item.kind,
            )
        )
        _uiState.update {
            it.copy(
                recentCollections = updatedRecents,
                catalogDetailItem = item,
                catalogDetailUrl = item.url,
                catalogDetailTracks = emptyList(),
                isLoadingCatalogDetail = true,
            )
        }
        viewModelScope.launch {
            try {
                val targetUrl = withContext(Dispatchers.IO) {
                    if (item.kind == "album" && !item.browseId.isNullOrBlank()) {
                        nativeYtdl.resolveAlbumPlaylistUrl(item.browseId)
                    } else {
                        item.url
                    }
                }
                if (targetUrl.isNullOrBlank()) {
                    _uiState.update { it.copy(isLoadingCatalogDetail = false) }
                    showToast("Não foi possível abrir este álbum.")
                    return@launch
                }
                val (_, tracks) = withContext(Dispatchers.IO) {
                    engine.search(targetUrl, _uiState.value.settings)
                }
                _uiState.update {
                    it.copy(
                        catalogDetailUrl = targetUrl,
                        catalogDetailTracks = tracks,
                        isLoadingCatalogDetail = false,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoadingCatalogDetail = false) }
                showToast("Erro ao carregar músicas: ${e.message}")
            }
        }
    }

    fun closeCatalogDetail() {
        _uiState.update {
            it.copy(
                catalogDetailItem = null,
                catalogDetailUrl = null,
                catalogDetailTracks = emptyList(),
                isLoadingCatalogDetail = false,
            )
        }
    }

    fun loadCatalogDetailIntoDownload() {
        val item = _uiState.value.catalogDetailItem ?: return
        val url = _uiState.value.catalogDetailUrl ?: item.url
        val tracks = _uiState.value.catalogDetailTracks
        if (tracks.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    query = url,
                    playlistTitle = item.title,
                    tracks = tracks,
                    textFilter = "",
                    statusFilter = ListFilterMode.ALL,
                    statusBanner = "${tracks.size} faixa(s) pronta(s) para baixar",
                    catalogDetailItem = null,
                    catalogDetailUrl = null,
                    catalogDetailTracks = emptyList(),
                )
            }
        } else {
            closeCatalogDetail()
            search(overrideQuery = url)
        }
    }

    fun clearCatalogSearch() {
        _uiState.update { it.copy(catalogResult = null) }
    }

    fun playCatalogDetailPlaylist(startIndex: Int = 0, shuffle: Boolean = false) {
        val tracks = _uiState.value.catalogDetailTracks
        if (tracks.isEmpty()) {
            showToast("Aguarde as faixas carregarem...")
            return
        }
        miniPlayer.playStreamQueue(tracks = tracks, startIndex = startIndex, shuffle = shuffle)
    }

    fun playPreviewCatalogSong(item: CatalogItem) {
        val toTrack: (CatalogItem) -> TrackItem = { c ->
            val parts = c.subtitle
                .split("•", "·", "—", "|")
                .map { it.trim() }
                .filter { p ->
                    p.isNotBlank() &&
                        !p.equals("Música", ignoreCase = true) &&
                        !p.equals("Song", ignoreCase = true) &&
                        !p.equals("Vídeo", ignoreCase = true) &&
                        !p.equals("Video", ignoreCase = true) &&
                        !Regex("^\\d+:\\d{2}(:\\d{2})?$").matches(p) &&
                        !p.contains("visualizaç", ignoreCase = true) &&
                        !p.contains("reproduç", ignoreCase = true)
                }
            val cleanArtist = parts.firstOrNull().orEmpty().ifBlank { "Artista" }
            val isDirectYt = !c.videoId.isNullOrBlank() || BeatSyncYtdl.extractVideoId(c.url) != null
            TrackItem(
                id = "cat_${c.videoId ?: c.url.hashCode()}",
                title = c.title,
                artist = cleanArtist,
                durationSec = c.durationSec,
                coverUrl = c.coverUrl,
                sourceUrl = c.url,
                searchQuery = if (isDirectYt) null else "${c.title} $cleanArtist",
            )
        }
        val allSongs = _uiState.value.catalogResult?.songs.orEmpty()
        val idx = allSongs.indexOfFirst { it.url == item.url }
        if (idx >= 0 && allSongs.size > 1) {
            miniPlayer.playStreamQueue(allSongs.map(toTrack), startIndex = idx, shuffle = false)
        } else {
            miniPlayer.playStreamQueue(listOf(toTrack(item)), startIndex = 0, shuffle = false)
        }
    }

    fun openCatalogItem(item: CatalogItem, onReady: (String) -> Unit) {
        if (item.kind == "album" && !item.browseId.isNullOrBlank()) {
            _uiState.update { it.copy(isSearchingCatalog = true) }
            viewModelScope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    nativeYtdl.resolveAlbumPlaylistUrl(item.browseId)
                }
                _uiState.update { it.copy(isSearchingCatalog = false) }
                if (!resolved.isNullOrBlank()) {
                    onReady(resolved)
                } else {
                    showToast("Não foi possível abrir este álbum.")
                }
            }
        } else {
            onReady(item.url)
        }
    }
}
