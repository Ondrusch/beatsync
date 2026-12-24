package com.beatsync.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.beatsync.app.data.AppUpdater
import com.beatsync.app.data.ArtworkHelper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beatsync.app.R
import com.beatsync.app.YouTubeLoginActivity
import com.beatsync.app.data.BeatSyncEngine
import com.beatsync.app.data.HistoryEntry
import com.beatsync.app.data.LibraryTrack
import com.beatsync.app.data.PlayerState
import com.beatsync.app.data.QrCodeHelper
import com.beatsync.app.data.TitleFormatter
import com.beatsync.app.data.TrackItem
import com.beatsync.app.data.TrackStatus
import com.beatsync.app.ui.theme.BgBar
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.ErrorRed
import com.beatsync.app.ui.theme.HeroEnd
import com.beatsync.app.ui.theme.HeroStart
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary
import com.beatsync.app.ui.theme.WarnGold
import java.util.Locale

private fun shareAudioTrack(context: Context, track: TrackItem) {
    val uriStr = track.savedUri ?: return
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar ${track.title}"))
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

private fun formatSizeEstimate(mb: Double): String {
    return if (mb >= 1024.0) String.format(Locale.US, "~%.2f GB", mb / 1024.0)
    else String.format(Locale.US, "~%.0f MB", mb.coerceAtLeast(1.0))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeatSyncRoot(viewModel: BeatSyncViewModel) {
    val state by viewModel.uiState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val eqState by viewModel.eqState.collectAsState()
    val engineReady by viewModel.engineReady.collectAsState()
    val engineError by viewModel.engineError.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showExploreBrowser by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    if (!state.settings.onboardingCompleted) {
        OnboardingScreen(
            engineReady = engineReady,
            engineError = engineError,
            onFinish = viewModel::completeOnboarding,
        )
        return
    }

    LaunchedEffect(state.toastMessage) {
        state.toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    Scaffold(
        containerColor = BgMain,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgBar),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_beatsync_logo),
                            contentDescription = "BeatSync",
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Beat", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Text("Sync", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    }
                },
                actions = {
                    IconButton(onClick = { showHistory = true }) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = "Histórico de Buscas",
                            tint = SpotifyGreen,
                        )
                    }
                    IconButton(onClick = { showDiagnostics = true }) {
                        Icon(
                            Icons.Default.Terminal,
                            contentDescription = "Logs & Diagnóstico Completo",
                            tint = SpotifyGreen,
                        )
                    }
                    val pillColor = when {
                        engineError != null -> ErrorRed
                        engineReady -> SpotifyGreen
                        else -> WarnGold
                    }
                    val pillText = when {
                        engineError != null -> "Erro"
                        engineReady -> "Pronto"
                        else -> "Iniciando..."
                    }
                    Surface(
                        color = pillColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, pillColor),
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Text(
                            text = pillText,
                            color = pillColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                },
            )
        },
        bottomBar = {
            Column {
                // Mini Player embutido (toque para abrir Player em Tela Cheia)
                if (playerState.currentTrack != null) {
                    MiniPlayerBar(
                        playerState = playerState,
                        formatTitle = viewModel::formatDisplayTitle,
                        onOpenFullScreen = { showNowPlaying = true },
                        onShuffle = viewModel::toggleShuffle,
                        onRepeat = viewModel::toggleRepeat,
                        onPrev = viewModel::playPrevious,
                        onToggle = viewModel::togglePlayPause,
                        onNext = viewModel::playNext,
                        onClose = {
                            showNowPlaying = false
                            viewModel.stopPlayer()
                        },
                    )
                }

                if (state.isDownloading || state.isSearching) {
                    if (state.isSearching) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = SpotifyGreen,
                            trackColor = BgCardAlt,
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { state.overallProgress },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = SpotifyGreen,
                            trackColor = BgCardAlt,
                        )
                    }
                }
                NavigationBar(containerColor = BgBar) {
                    val tabs = listOf(
                        Triple("Explorar", Icons.Default.Search, 0),
                        Triple("Download", Icons.Default.Download, 1),
                        Triple("Offline", Icons.Default.LibraryMusic, 2),
                        Triple("Sync", Icons.Default.Sync, 3),
                        Triple("Config", Icons.Default.Settings, 4),
                    )
                    tabs.forEach { (label, icon, idx) ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = {
                                selectedTab = idx
                                if (idx == 2) viewModel.refreshLibrary()
                            },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 10.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = SpotifyGreen,
                                selectedTextColor = SpotifyGreen,
                                indicatorColor = SpotifyGreen.copy(alpha = 0.16f),
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Banner de atualização automática disponível + Modal de Novidades (Changelog)
            val availUpd = state.availableUpdate
            var showChangelogDialog by remember(availUpd?.versionCode) { mutableStateOf(false) }
            if (availUpd != null) {
                val act = LocalContext.current as? Activity
                val dlPct = state.updateDownloadPct
                val isCachedReady = remember(availUpd.sha256, dlPct) {
                    if (dlPct == null && act != null) AppUpdater.isCachedUpdateReady(act, availUpd) else false
                }
                val sizeMbText = if (availUpd.sizeBytes > 0L) {
                    String.format(Locale.US, "%.1f MB", availUpd.sizeBytes / (1024.0 * 1024.0))
                } else ""
                Surface(
                    onClick = {
                        if (dlPct == null) {
                            if (isCachedReady && act != null) viewModel.installAvailableUpdate(act)
                            else showChangelogDialog = true
                        }
                    },
                    color = SpotifyGreen.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, SpotifyGreen),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    buildString {
                                        append("Nova versão v${availUpd.versionName}")
                                        if (sizeMbText.isNotBlank()) append(" · $sizeMbText")
                                    },
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                )
                                Text(
                                    when {
                                        dlPct != null -> "Baixando e validando SHA-256... $dlPct%"
                                        isCachedReady -> "Arquivo já baixado e validado — toque em Instalar!"
                                        else -> availUpd.notes.ifBlank { "Toque para ver novidades e instalar automaticamente." }
                                    },
                                    color = if (isCachedReady) SpotifyGreen else TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = {
                                    if (dlPct == null) {
                                        if (isCachedReady && act != null) viewModel.installAvailableUpdate(act)
                                        else showChangelogDialog = true
                                    }
                                },
                                enabled = dlPct == null && act != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpotifyGreen,
                                    contentColor = Color.Black,
                                    disabledContainerColor = SpotifyGreen,
                                    disabledContentColor = Color.Black,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(99.dp),
                                modifier = Modifier.height(30.dp),
                            ) {
                                Text(
                                    when {
                                        dlPct != null -> "$dlPct%"
                                        isCachedReady -> "Instalar"
                                        else -> "Atualizar"
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.5.sp,
                                )
                            }
                            IconButton(onClick = viewModel::dismissUpdateBanner, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Dispensar", tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (dlPct != null) {
                            LinearProgressIndicator(
                                progress = { (dlPct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = SpotifyGreen,
                                trackColor = Color.White.copy(alpha = 0.16f),
                            )
                        }
                    }
                }

                if (showChangelogDialog && act != null) {
                    AlertDialog(
                        onDismissRequest = { showChangelogDialog = false },
                        containerColor = BgCard,
                        title = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Atualização disponível", color = SpotifyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text("BeatSync v${availUpd.versionName}", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                val installedVer = AppUpdater.installedVersionName(act)
                                Surface(color = BgCardAlt, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column {
                                            Text("Instalada", color = TextMuted, fontSize = 10.5.sp)
                                            Text("v$installedVer", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Tamanho", color = TextMuted, fontSize = 10.5.sp)
                                            Text(sizeMbText.ifBlank { "Verificado SHA-256" }, color = SpotifyGreen, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Novidades desta versão", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        availUpd.notes.ifBlank { "Melhorias de desempenho, correções e recursos atualizados." },
                                        color = TextMuted,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showChangelogDialog = false
                                    viewModel.installAvailableUpdate(act)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Baixar e Instalar", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showChangelogDialog = false }) {
                                Text("Depois", color = TextMuted)
                            }
                        },
                    )
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Crossfade(targetState = selectedTab, label = "tab_fade") { tab ->
                when (tab) {
                    0 -> {
                        val hasCustomSpotify = state.settings.spotifyApiEnabled &&
                            state.settings.spotifyClientId.isNotBlank() &&
                            state.settings.spotifyClientSecret.isNotBlank()
                        ExploreCatalogScreen(
                            result = state.catalogResult,
                            isLoading = state.isSearchingCatalog,
                            catalogSource = if (state.catalogSource == "spotify" && !hasCustomSpotify) "ytm" else state.catalogSource,
                            spotifyApiAvailable = hasCustomSpotify,
                            detailItem = state.catalogDetailItem,
                            detailTracks = state.catalogDetailTracks,
                            isLoadingDetail = state.isLoadingCatalogDetail,
                            loadingPreviewId = state.isLoadingPreviewId,
                            playerState = playerState,
                            onSelectSource = viewModel::setCatalogSource,
                            onSearch = viewModel::searchCatalog,
                            onClearSearch = viewModel::clearCatalogSearch,
                            onInspectCollection = viewModel::inspectCatalogCollection,
                            onCloseDetail = viewModel::closeCatalogDetail,
                            onPlayPlaylist = viewModel::playCatalogDetailPlaylist,
                            onSendDetailToDownload = {
                                viewModel.loadCatalogDetailIntoDownload()
                                selectedTab = 1
                            },
                            onSelectSongForDownload = { item ->
                                selectedTab = 1
                                viewModel.search(overrideQuery = item.url)
                            },
                            onPreviewCatalogSong = viewModel::playPreviewCatalogSong,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onOpenWebBrowser = { showExploreBrowser = true },
                            recentCollections = state.recentCollections,
                            artistProfileName = state.artistProfileName,
                            artistProfileResult = state.artistProfileResult,
                            isLoadingArtistProfile = state.isLoadingArtistProfile,
                            onCloseArtistProfile = viewModel::closeArtistProfile,
                            onOpenArtist = viewModel::openArtistProfile,
                            onPlayNextTrack = viewModel::playNextInQueue,
                        )
                    }
                    1 -> DownloadScreen(viewModel, state, playerState)
                    2 -> LibraryScreen(viewModel, state, playerState)
                    3 -> SyncScreen(viewModel, state) { url ->
                        selectedTab = 1
                        viewModel.search(overrideQuery = url, autoDownloadOnlyNew = true)
                    }
                    4 -> SettingsScreen(viewModel, state)
                }
            }
            }
        }
    }

    if (showNowPlaying && playerState.currentTrack != null) {
        val curUri = playerState.currentTrack?.savedUri
        NowPlayingFullScreenDialog(
            playerState = playerState,
            eqState = eqState,
            eqPresets = viewModel.eqPresets,
            isFavorite = curUri != null && curUri in state.favoriteUris,
            lyrics = state.currentLyrics,
            isLoadingLyrics = state.isLoadingLyrics,
            formatTitle = viewModel::formatDisplayTitle,
            onDismiss = { showNowPlaying = false },
            onToggleFavorite = { viewModel.toggleFavoriteUri(curUri) },
            onSeek = viewModel::seekTo,
            onTogglePlay = viewModel::togglePlayPause,
            onPrev = viewModel::playPrevious,
            onNext = viewModel::playNext,
            onToggleShuffle = viewModel::toggleShuffle,
            onToggleRepeat = viewModel::toggleRepeat,
            onPlayQueueIndex = viewModel::playQueueIndex,
            onRequestLyrics = viewModel::loadLyricsForCurrentTrack,
            onSetSleepMinutes = viewModel::setSleepTimerMinutes,
            onSetSleepEndOfTrack = viewModel::setSleepAtEndOfTrack,
            onCancelSleep = viewModel::cancelSleepTimer,
            onSetEqEnabled = viewModel::setEqEnabled,
            onSelectEqPreset = viewModel::selectEqPreset,
            onSetEqBand = viewModel::setEqBandLevel,
            onSetBassBoost = viewModel::setBassBoost,
            onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
            onSaveOffline = viewModel::saveCurrentStreamingTrackOffline,
            onToggleRadio = viewModel::toggleRadioAutoplay,
            onRemoveQueueIndex = viewModel::removeFromQueue,
            onMoveQueueItem = viewModel::moveQueueItem,
            onSaveQueueAsPlaylist = viewModel::saveCurrentQueueAsPlaylist,
            onOpenArtist = { artist ->
                selectedTab = 0
                viewModel.openArtistProfile(artist)
            },
        )
    }

    if (showDiagnostics) {
        DiagnosticsFullScreenDialog(
            viewModel = viewModel,
            state = state,
            onDismiss = { showDiagnostics = false },
        )
    }

    if (showHistory) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showHistory = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Scaffold(
                containerColor = BgMain,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = BgBar),
                        navigationIcon = {
                            IconButton(onClick = { showHistory = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Fechar", tint = TextPrimary)
                            }
                        },
                        title = { Text("Histórico de Buscas", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
                    )
                },
            ) { hPad ->
                Box(modifier = Modifier.fillMaxSize().padding(hPad)) {
                    HistoryScreen(viewModel, state) { url, autoSearch ->
                        showHistory = false
                        selectedTab = 1
                        if (autoSearch) viewModel.search(overrideQuery = url)
                        else viewModel.onQueryChange(url)
                    }
                }
            }
        }
    }

    if (showExploreBrowser) {
        BrowserExploreFullScreenDialog(
            initialSite = "ytm",
            onDismiss = { showExploreBrowser = false },
            onImportUrl = { url ->
                showExploreBrowser = false
                selectedTab = 1
                viewModel.search(overrideQuery = url)
            },
        )
    }

    if (!state.settings.coachTourCompleted) {
        FirstAccessCoachTourOverlay(
            onSwitchTab = { tab ->
                selectedTab = tab
                if (tab == 2) viewModel.refreshLibrary()
            },
            onFinish = viewModel::completeCoachTour,
        )
    }
}

@Composable
private fun MiniPlayerBar(
    playerState: PlayerState,
    formatTitle: (String) -> String,
    onOpenFullScreen: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    val track = playerState.currentTrack ?: return
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val progress = if (playerState.durationMs > 0) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    // Cor dinâmica extraída da capa para o Mini Player Flutuante!
    var miniArt by remember(track.id, track.savedUri) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(track.id, track.savedUri) {
        miniArt = if (!track.savedUri.isNullOrBlank()) {
            ArtworkHelper.loadEmbeddedArt(context, track.savedUri, maxDim = 128)
        } else null
    }
    val rawTint = remember(track.id, miniArt) {
        ArtworkHelper.extractDominantColor(track.savedUri ?: track.id, miniArt) ?: HeroStart
    }
    val animatedBg by animateColorAsState(targetValue = rawTint, label = "mini_bg")
    var swipeAcc by remember(track.id) { mutableStateOf(0f) }

    Surface(
        color = animatedBg,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .pointerInput(track.id) {
                detectHorizontalDragGestures(
                    onDragStart = { swipeAcc = 0f },
                    onHorizontalDrag = { _, dragAmount -> swipeAcc += dragAmount },
                    onDragEnd = {
                        if (swipeAcc < -75f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        } else if (swipeAcc > 75f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrev()
                        }
                        swipeAcc = 0f
                    },
                )
            }
            .clickable { onOpenFullScreen() },
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EmbeddedArtworkThumb(
                    savedUri = track.savedUri,
                    coverUrl = track.coverUrl,
                    size = 38.dp,
                    cornerRadius = 6.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatTitle(track.title),
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (playerState.isBuffering) {
                            "${formatTitle(track.artist)} · Carregando áudio..."
                        } else {
                            "${formatTitle(track.artist)} · ${TitleFormatter.formatDuration(playerState.positionMs / 1000)} / ${TitleFormatter.formatDuration(playerState.durationMs / 1000)}"
                        },
                        color = TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onShuffle, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = "Aleatório",
                        tint = if (playerState.shuffleEnabled) SpotifyGreen else TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = TextPrimary)
                }
                IconButton(onClick = onToggle, modifier = Modifier.size(34.dp)) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = SpotifyGreen,
                        )
                    } else {
                        Icon(
                            if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = SpotifyGreen,
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Próxima", tint = TextPrimary)
                }
                IconButton(onClick = onRepeat, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.Repeat,
                        contentDescription = "Repetir",
                        tint = if (playerState.repeatEnabled) SpotifyGreen else TextMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Fechar player", tint = TextMuted, modifier = Modifier.size(16.dp))
                }
            }
            if (playerState.isBuffering) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    color = SpotifyGreen,
                    trackColor = Color.White.copy(alpha = 0.14f),
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.5.dp),
                    color = SpotifyGreen,
                    trackColor = Color.White.copy(alpha = 0.14f),
                )
            }
        }
    }
}

@Composable
private fun DownloadScreen(
    viewModel: BeatSyncViewModel,
    state: BeatSyncUiState,
    playerState: PlayerState,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val visible = remember(state.tracks, state.textFilter, state.statusFilter) {
        viewModel.visibleTracks(state)
    }
    val selectedTracks = remember(state.tracks) { state.tracks.filter { it.selected } }
    val selectedCount = selectedTracks.size
    val errorCount = state.tracks.count { it.status == TrackStatus.ERROR }
    val existingCount = state.tracks.count { it.status == TrackStatus.EXISTS || it.status == TrackStatus.SAVED }
    val isSavedSync = viewModel.isCurrentQuerySaved()
    var showErrorDialog by remember { mutableStateOf(false) }
    var showLiveConsole by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
        // Card de Busca
        Card(
            colors = CardDefaults.cardColors(containerColor = BgCard),
            border = BorderStroke(1.dp, BorderSubtle),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = { Text("Link do Spotify, YT Music ou nome da música...", fontSize = 13.sp, color = TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SpotifyGreen,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = BgCardAlt,
                        unfocusedContainerColor = BgCardAlt,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = {
                                clipboard.getText()?.text?.let { viewModel.onQueryChange(it.trim()) }
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = "Colar", tint = TextMuted)
                            }
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onQueryChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Limpar", tint = TextMuted)
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { viewModel.search() },
                        enabled = !state.isSearching && !state.isDownloading,
                        colors = ButtonDefaults.buttonColors(containerColor = BgCardAlt, contentColor = TextPrimary),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        if (state.isSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                        } else {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Buscar", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (state.isDownloading) {
                        Button(
                            onClick = { viewModel.cancelDownload() },
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parar", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startDownload() },
                            enabled = selectedCount > 0,
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.White),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (selectedCount > 0) "Baixar ($selectedCount)" else "Baixar",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.addToPlaylistQueue() },
                        border = BorderStroke(1.dp, BorderSubtle),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Adicionar à fila",
                            tint = SpotifyGreen,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    OutlinedButton(
                        onClick = { viewModel.toggleFavoriteSync() },
                        border = BorderStroke(1.dp, if (isSavedSync) WarnGold else BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSavedSync) WarnGold.copy(alpha = 0.16f) else Color.Transparent,
                            contentColor = if (isSavedSync) WarnGold else TextPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            if (isSavedSync) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Sync",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Fila Multi-Playlist (quando houver playlists enfileiradas)
                if (state.playlistQueue.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = BgCardAlt,
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Fila: ${state.playlistQueue.size} playlist(s)",
                                color = SpotifyGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { viewModel.startPlaylistQueue() },
                                enabled = !state.isDownloading && !state.isSearching,
                            ) {
                                Text("Baixar Fila", color = SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = { viewModel.clearPlaylistQueue() }) {
                                Text("Limpar", color = TextMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Barra de Status + Console + Erros
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = state.statusBanner,
                color = TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (errorCount > 0 && !state.isDownloading) {
                TextButton(onClick = { viewModel.startDownload(onlyFailed = true) }) {
                    Text("Falhas ($errorCount)", color = WarnGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = { showLiveConsole = !showLiveConsole }) {
                Text(
                    if (showLiveConsole) "Ocultar" else "Console (${state.liveLogs.size})",
                    color = SpotifyGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (state.errorLogs.isNotEmpty()) {
                TextButton(onClick = { showErrorDialog = true }) {
                    Text("Erros (${state.errorLogs.size})", color = ErrorRed, fontSize = 11.sp)
                }
            }
        }

        // Console em tempo real
        if (showLiveConsole) {
            val consoleScroll = rememberScrollState()
            LaunchedEffect(state.liveLogs.size) {
                consoleScroll.animateScrollTo(consoleScroll.maxValue)
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = BgBar),
                border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(135.dp).padding(bottom = 8.dp),
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Monitor em tempo real", color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Copiar",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable {
                                    clipboard.setText(AnnotatedString(state.liveLogs.joinToString("\n")))
                                },
                            )
                            Text(
                                "Limpar",
                                color = TextMuted,
                                fontSize = 11.sp,
                                modifier = Modifier.clickable { viewModel.clearLiveLogs() },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (state.liveLogs.isEmpty()) "Aguardando atividade..." else state.liveLogs.joinToString("\n"),
                        color = TextMuted,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxSize().verticalScroll(consoleScroll),
                    )
                }
            }
        }

        // Hero Card da Playlist carregada
        if (state.tracks.isNotEmpty()) {
            val totalSec = selectedTracks.sumOf { it.durationSec }
            val estMb = BeatSyncEngine.estimateSizeMb(selectedTracks, state.settings.format, state.settings.bitrate)
            val heroCover = state.tracks.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(HeroStart, HeroEnd))),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!heroCover.isNullOrBlank()) {
                        AsyncImage(
                            model = heroCover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1E3A2A)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.playlistTitle.ifBlank { "Playlist" },
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val durStr = TitleFormatter.formatDuration(totalSec)
                        val parts = buildList {
                            add("${state.tracks.size} faixa(s)")
                            if (existingCount > 0) add("$existingCount baixada(s)")
                            if (durStr.isNotEmpty()) add(durStr)
                            if (selectedCount > 0) add(formatSizeEstimate(estMb))
                        }
                        Text(
                            text = parts.joinToString(" · "),
                            color = TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!state.isDownloading) {
                        IconButton(
                            onClick = { viewModel.clearTrackList() },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Limpar lista",
                                tint = TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // Chips de Filtro rápido
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = state.statusFilter == ListFilterMode.ONLY_NEW,
                    onClick = { viewModel.toggleOnlyNewFilter() },
                    label = { Text("Só novas", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyGreen,
                        selectedLabelColor = Color.White,
                    ),
                )
                FilterChip(
                    selected = state.statusFilter == ListFilterMode.ONLY_ERROR,
                    onClick = { viewModel.toggleOnlyErrorFilter() },
                    label = { Text("Com erro ($errorCount)", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ErrorRed,
                        selectedLabelColor = Color.White,
                    ),
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.deselectDuplicates() },
                    label = { Text("Sem dup.", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.selectAll(true) },
                    label = { Text("Todas", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.selectAll(false) },
                    label = { Text("Nenhuma", fontSize = 12.sp) },
                )
                if (!state.isDownloading) {
                    FilterChip(
                        selected = false,
                        onClick = { viewModel.clearTrackList() },
                        label = { Text("Limpar lista", fontSize = 12.sp, color = ErrorRed) },
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = ErrorRed.copy(alpha = 0.5f),
                        ),
                    )
                }
            }

            OutlinedTextField(
                value = state.textFilter,
                onValueChange = viewModel::onTextFilterChange,
                placeholder = { Text("Filtrar na lista...", fontSize = 12.sp, color = TextMuted) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SpotifyGreen,
                    unfocusedBorderColor = BorderSubtle,
                    focusedContainerColor = BgCard,
                    unfocusedContainerColor = BgCard,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                ),
                trailingIcon = {
                    if (state.textFilter.isNotEmpty() || state.statusFilter != ListFilterMode.ALL) {
                        IconButton(onClick = { viewModel.clearFilters() }) {
                            Icon(Icons.Default.Close, contentDescription = "Limpar filtros", tint = TextMuted)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
        }

        // Lista de Faixas
        if (visible.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = TextMuted, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (state.tracks.isEmpty()) {
                            "Cole um link do Spotify ou YouTube Music\nou compartilhe direto pelo app de música!"
                        } else {
                            "Nenhuma faixa corresponde ao filtro atual."
                        },
                        color = TextMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                items(visible, key = { it.id }) { track ->
                    val isCurrentlyPlaying = playerState.currentTrack?.id == track.id
                    TrackRowCard(
                        track = track,
                        displayTitle = viewModel.formatDisplayTitle(track.title),
                        displayArtist = viewModel.formatDisplayTitle(track.artist),
                        numbering = state.settings.playlistNumbering,
                        isPlayingNow = isCurrentlyPlaying,
                        isLoadingPreview = state.isLoadingPreviewId == track.id,
                        isDownloadingAny = state.isDownloading,
                        onToggle = { viewModel.toggleTrackSelected(track.id) },
                        onPlay = { viewModel.playTrack(track) },
                        onPreview = { viewModel.playPreviewTrack(track) },
                        onShare = { shareAudioTrack(context, track) },
                        onDownloadOne = { viewModel.downloadSingleTrack(track) },
                        onOpenLink = { openExternalUrl(context, track.sourceUrl) },
                    )
                }
            }
        }
    }

    if (showErrorDialog) {
        val fullLogs = state.errorLogs.joinToString("\n\n")
        AlertDialog(
            onDismissRequest = { showErrorDialog = false },
            containerColor = BgCard,
            title = { Text("Log de Erros", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = fullLogs,
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(fullLogs))
                        showErrorDialog = false
                    }) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = SpotifyGreen,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Copiar", color = SpotifyGreen, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showErrorDialog = false }) {
                        Text("Fechar", color = TextPrimary)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.clearLogs()
                    showErrorDialog = false
                }) { Text("Limpar", color = ErrorRed) }
            },
        )
    }
}

@Composable
private fun TrackRowCard(
    track: TrackItem,
    displayTitle: String,
    displayArtist: String,
    numbering: Boolean,
    isPlayingNow: Boolean,
    isLoadingPreview: Boolean,
    isDownloadingAny: Boolean,
    onToggle: () -> Unit,
    onPlay: () -> Unit,
    onPreview: () -> Unit,
    onShare: () -> Unit,
    onDownloadOne: () -> Unit,
    onOpenLink: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isPlayable = !track.savedUri.isNullOrBlank() || !track.savedFilePath.isNullOrBlank()

    val borderColor = when {
        isPlayingNow || track.status == TrackStatus.DOWNLOADING -> SpotifyGreen
        track.status == TrackStatus.ERROR -> ErrorRed
        else -> BorderSubtle
    }
    val pillColor = when (track.status) {
        TrackStatus.SAVED, TrackStatus.EXISTS -> SpotifyGreen
        TrackStatus.ERROR -> ErrorRed
        TrackStatus.DOWNLOADING -> Color(0xFF60A5FA)
        else -> TextMuted
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (isPlayingNow) Color(0xFF17271D) else BgCard),
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().clickable {
            if (isPlayable) onPlay() else onToggle()
        },
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = track.selected,
                    onCheckedChange = { onToggle() },
                    colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen),
                )
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BgCardAlt)
                        .clickable { if (isPlayable) onPlay() else onPreview() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!track.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = track.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = TextMuted)
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isPlayable) 0.35f else 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isLoadingPreview) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                        } else {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = if (isPlayable) "Tocar" else "Ouvir prévia",
                                tint = if (isPlayable) Color.White else SpotifyGreen,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val prefix = if (numbering) String.format(Locale.US, "%02d. ", track.index) else ""
                    Text(
                        text = "$prefix$displayTitle",
                        color = if (isPlayingNow) SpotifyGreen else TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = displayArtist,
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val dur = TitleFormatter.formatDuration(track.durationSec)
                    if (dur.isNotEmpty()) {
                        Text(dur, color = TextMuted, fontSize = 11.sp)
                    }
                    Text(
                        text = track.statusMessage,
                        color = pillColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Opções", tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = BgCardAlt,
                    ) {
                        if (isPlayable) {
                            DropdownMenuItem(
                                text = { Text("Reproduzir", color = TextPrimary) },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = SpotifyGreen) },
                                onClick = {
                                    menuExpanded = false
                                    onPlay()
                                },
                            )
                            if (!track.savedUri.isNullOrBlank()) {
                                DropdownMenuItem(
                                    text = { Text("Compartilhar áudio", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = TextPrimary) },
                                    onClick = {
                                        menuExpanded = false
                                        onShare()
                                    },
                                )
                            }
                        }
                        if (!isDownloadingAny) {
                            DropdownMenuItem(
                                text = { Text("Baixar só esta", color = TextPrimary) },
                                leadingIcon = { Icon(Icons.Default.Download, contentDescription = null, tint = SpotifyGreen) },
                                onClick = {
                                    menuExpanded = false
                                    onDownloadOne()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Abrir link original", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.OpenInBrowser, contentDescription = null, tint = TextMuted) },
                            onClick = {
                                menuExpanded = false
                                onOpenLink()
                            },
                        )
                    }
                }
            }
            if (track.status == TrackStatus.DOWNLOADING) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { track.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = SpotifyGreen,
                    trackColor = BgCardAlt,
                )
            }
        }
    }
}

@Composable
private fun SyncScreen(
    viewModel: BeatSyncViewModel,
    state: BeatSyncUiState,
    onSyncPlaylist: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().background(BgMain).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text("Sync de Playlists", color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
        Text("Salve playlists favoritas e baixe apenas as faixas novas com 1 toque.", color = TextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))

        if (state.savedPlaylists.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhuma playlist salva ainda.\nToque na estrela ★ na tela de Download.", color = TextMuted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.savedPlaylists, key = { it.url }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BgCard),
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    viewModel.formatDisplayTitle(item.title),
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "Último sync: ${item.lastSync} · ${item.songCount} faixa(s)",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            Button(
                                onClick = { onSyncPlaylist(item.url) },
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("Sync", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            IconButton(onClick = { viewModel.deleteSavedPlaylist(item.url) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remover", tint = TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryScreen(
    viewModel: BeatSyncViewModel,
    state: BeatSyncUiState,
    onLoadQuery: (String, Boolean) -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    var openedEntry by remember { mutableStateOf<HistoryEntry?>(null) }
    val clipboard = LocalClipboardManager.current

    val filtered = remember(state.history, filter) {
        val term = filter.trim().lowercase()
        if (term.isEmpty()) state.history
        else state.history.filter {
            it.title.lowercase().contains(term) || it.query.lowercase().contains(term)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Histórico", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (state.history.isNotEmpty()) {
                TextButton(onClick = { viewModel.clearHistory() }) {
                    Text("Limpar tudo", color = ErrorRed, fontSize = 12.sp)
                }
            }
        }
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            placeholder = { Text("Filtrar histórico...", fontSize = 12.sp, color = TextMuted) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SpotifyGreen,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = BgCard,
                unfocusedContainerColor = BgCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nenhum item no histórico.", color = TextMuted, fontSize = 13.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { "${it.query}_${it.date}" }) { entry ->
                    val dlCount = entry.tracks.count { it.downloaded }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BgCard),
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { openedEntry = entry },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    viewModel.formatDisplayTitle(entry.title.ifBlank { entry.query }),
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${entry.date} · ${entry.songCount} faixa(s) · $dlCount baixada(s)",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            TextButton(onClick = { onLoadQuery(entry.query, true) }) {
                                Text("Buscar", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            IconButton(onClick = { viewModel.deleteHistoryEntry(entry.query) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }

    openedEntry?.let { entry ->
        val mode = state.settings.titleCaseMode
        val titleStd = TitleFormatter.standardizeTitle(entry.title.ifBlank { entry.query }, mode)
        val formattedText = buildString {
            entry.tracks.forEachIndexed { i, tr ->
                val mark = if (tr.downloaded) "✓" else " "
                val t = TitleFormatter.standardizeTitle(tr.title, mode)
                val a = TitleFormatter.standardizeTitle(tr.artist, mode)
                val dur = TitleFormatter.formatDuration(tr.durationSec)
                val durPart = if (dur.isNotEmpty()) " [$dur]" else ""
                append(String.format(Locale.US, "%02d. [%s] %s — %s%s\n", i + 1, mark, t, a, durPart))
            }
        }.ifBlank { "Nenhuma faixa registrada neste item." }

        AlertDialog(
            onDismissRequest = { openedEntry = null },
            containerColor = BgCard,
            title = { Text(titleStd, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Text(
                    text = formattedText,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString("$titleStd\n\n$formattedText"))
                    openedEntry = null
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = SpotifyGreen)
                    Spacer(Modifier.width(4.dp))
                    Text("Copiar", color = SpotifyGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { openedEntry = null }) { Text("Fechar", color = TextMuted) }
            },
        )
    }
}

@Composable
private fun LibraryScreen(
    viewModel: BeatSyncViewModel,
    state: BeatSyncUiState,
    playerState: PlayerState,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var searchText by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var viewTab by remember { mutableIntStateOf(0) } // 0 = Pastas & Playlists, 1 = Todas as Músicas
    var sortMode by remember { mutableIntStateOf(0) } // 0 = Padrão/Recentes, 1 = A-Z, 2 = Artista, 3 = Mais tocadas
    var openedCollection by remember { mutableStateOf<String?>(null) }
    var trimTarget by remember { mutableStateOf<LibraryTrack?>(null) }
    var renameTarget by remember { mutableStateOf<LibraryTrack?>(null) }
    var tagEditTarget by remember { mutableStateOf<LibraryTrack?>(null) }
    var addToPlaylistTarget by remember { mutableStateOf<LibraryTrack?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showWifiShareDialog by remember { mutableStateOf(false) }
    var showStorageDialog by remember { mutableStateOf(false) }
    var showIntegrityDialog by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var showToolsMenu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    BackHandler(enabled = openedCollection != null) {
        openedCollection = null
    }

    val activeFolderKey = openedCollection ?: "Todas"

    val rawFolderTracks = remember(
        state.libraryTracks,
        state.favoriteUris,
        state.customPlaylists,
        state.playCounts,
        state.recentUris,
        activeFolderKey,
    ) {
        when {
            activeFolderKey == "Todas" -> state.libraryTracks
            activeFolderKey == "Favoritas" -> state.libraryTracks.filter { it.uri in state.favoriteUris }
            activeFolderKey == "Mais Tocadas" -> state.libraryTracks
                .filter { (state.playCounts[it.uri] ?: 0) > 0 }
                .sortedByDescending { state.playCounts[it.uri] ?: 0 }
            activeFolderKey == "Recentes" -> {
                val byUri = state.libraryTracks.associateBy { it.uri }
                state.recentUris.mapNotNull { byUri[it] }
            }
            activeFolderKey.startsWith("Playlist: ") -> {
                val plName = activeFolderKey.removePrefix("Playlist: ")
                val pl = state.customPlaylists.firstOrNull { it.name == plName }
                val uriSet = pl?.trackUris?.toSet().orEmpty()
                state.libraryTracks.filter { it.uri in uriSet }
            }
            else -> state.libraryTracks.filter { it.folderName == activeFolderKey }
        }
    }

    val filtered = remember(rawFolderTracks, searchText, sortMode, state.playCounts) {
        val q = searchText.trim().lowercase(Locale.ROOT)
        val matched = if (q.isEmpty()) rawFolderTracks else rawFolderTracks.filter { tr ->
            tr.title.lowercase(Locale.ROOT).contains(q) ||
                tr.artist.lowercase(Locale.ROOT).contains(q) ||
                tr.folderName.lowercase(Locale.ROOT).contains(q)
        }
        when (sortMode) {
            1 -> matched.sortedBy { it.title.lowercase(Locale.ROOT) }
            2 -> matched.sortedBy { it.artist.lowercase(Locale.ROOT) }
            3 -> matched.sortedByDescending { state.playCounts[it.uri] ?: 0 }
            else -> matched
        }
    }

    val folderCards = remember(state.libraryTracks, state.customPlaylists) {
        val customCards = state.customPlaylists.map { pl ->
            val set = pl.trackUris.toSet()
            val tracks = state.libraryTracks.filter { it.uri in set }
            Triple("Playlist: ${pl.name}", pl.name, tracks)
        }
        val grouped = state.libraryTracks.groupBy { it.folderName }
            .entries
            .sortedBy { it.key.lowercase(Locale.ROOT) }
            .map { (name, tracks) -> Triple(name, name, tracks) }
        customCards + grouped
    }

    val allTotalMb = remember(state.libraryTracks) {
        state.libraryTracks.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
    }
    val filteredMb = remember(filtered) {
        filtered.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
    }

    val m3uLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri ->
        if (uri != null) viewModel.exportM3uToUri(uri, filtered)
    }

    val otgTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val folderLabel = if (activeFolderKey == "Todas") "BeatSync_Pioneer" else activeFolderKey.removePrefix("Playlist: ")
            viewModel.exportFolderToOtgPioneer(filtered, treeUri, folderLabel)
        }
    }

    var deleteCollectionTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var deleteTrackTarget by remember { mutableStateOf<LibraryTrack?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    var confirmDeleteSelected by remember { mutableStateOf(false) }

    @Composable
    fun SelectionActionBar(visibleTracks: List<LibraryTrack>) {
        if (!selectionMode) return
        val visibleSet = visibleTracks.map { it.uri }.toSet()
        val countInView = selectedUris.count { it in visibleSet }
        Surface(
            color = ErrorRed.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "$countInView selecionada(s)",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        selectedUris = if (countInView == visibleTracks.size) emptySet() else visibleSet
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        if (countInView == visibleTracks.size) "Nenhuma" else "Todas",
                        color = SpotifyGreen,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Button(
                    onClick = { if (countInView > 0) confirmDeleteSelected = true },
                    enabled = countInView > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Apagar", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = {
                        selectionMode = false
                        selectedUris = emptySet()
                    },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cancelar seleção", tint = TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    @Composable
    fun OfflineTrackRowItem(tr: LibraryTrack, listContext: List<LibraryTrack>) {
        val isPlayingThis = playerState.currentTrack?.savedUri == tr.uri
        val isFav = tr.uri in state.favoriteUris
        val isSelected = tr.uri in selectedUris
        var menuOpen by remember { mutableStateOf(false) }
        var rowSwipe by remember(tr.uri) { mutableStateOf(0f) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when {
                        selectionMode && isSelected -> ErrorRed.copy(alpha = 0.14f)
                        isPlayingThis -> SpotifyGreen.copy(alpha = 0.12f)
                        else -> Color.Transparent
                    }
                )
                .pointerInput(tr.uri, selectionMode) {
                    if (!selectionMode) {
                        detectHorizontalDragGestures(
                            onDragStart = { rowSwipe = 0f },
                            onHorizontalDrag = { _, d -> rowSwipe += d },
                            onDragEnd = {
                                if (rowSwipe > 90f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.playNextInQueue(tr.toTrackItem())
                                } else if (rowSwipe < -90f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.toggleFavoriteUri(tr.uri)
                                }
                                rowSwipe = 0f
                            },
                        )
                    }
                }
                .clickable {
                    if (selectionMode) {
                        selectedUris = if (isSelected) selectedUris - tr.uri else selectedUris + tr.uri
                    } else {
                        viewModel.playLibraryList(listContext, startTrack = tr)
                    }
                }
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { checked ->
                        selectedUris = if (checked) selectedUris + tr.uri else selectedUris - tr.uri
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = ErrorRed,
                        uncheckedColor = TextMuted,
                        checkmarkColor = Color.White,
                    ),
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Box(contentAlignment = Alignment.Center) {
                EmbeddedArtworkThumb(
                    savedUri = tr.uri,
                    coverUrl = null,
                    size = 48.dp,
                    cornerRadius = 8.dp,
                    maxDim = 128,
                )
                if (isPlayingThis) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedEqualizerBars(isPlaying = playerState.isPlaying)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = viewModel.formatDisplayTitle(tr.title),
                    color = if (isPlayingThis) SpotifyGreen else TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = buildString {
                        append(viewModel.formatDisplayTitle(tr.artist))
                        if (openedCollection == null) append(" · ${tr.folderName}")
                        if (tr.durationSec > 0) append(" · ${TitleFormatter.formatDuration(tr.durationSec)}")
                    },
                    color = TextMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.toggleFavoriteUri(tr.uri)
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favoritar",
                    tint = if (isFav) SpotifyGreen else TextMuted.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Ações", tint = TextMuted)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = BgCardAlt,
                ) {
                    DropdownMenuItem(
                        text = { Text("Ouvir agora", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            viewModel.playLibraryList(listContext, startTrack = tr)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Tocar a seguir (Fila)", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            viewModel.playNextInQueue(tr.toTrackItem())
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Adicionar à playlist...", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            addToPlaylistTarget = tr
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Cortar trecho (Toque / Status)", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.ContentCut, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            trimTarget = tr
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Renomear arquivo", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            renameTarget = tr
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Editar Tags ID3 & Capa", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.Image, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            tagEditTarget = tr
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Definir como Toque", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.NotificationsActive, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            viewModel.setOfflineTrackAsRingtone(tr)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Compartilhar áudio", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.Share, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            shareAudioTrack(context, tr.toTrackItem())
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Selecionar várias para apagar", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.CheckBox, null, tint = SpotifyGreen) },
                        onClick = {
                            menuOpen = false
                            selectionMode = true
                            selectedUris = selectedUris + tr.uri
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Apagar do celular", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = ErrorRed) },
                        onClick = {
                            menuOpen = false
                            deleteTrackTarget = tr
                        },
                    )
                }
            }
        }
    }

    // === MODO PASTA / PLAYLIST ABERTA (CABEÇALHO HERO ESTILO SPOTIFY) ===
    if (openedCollection != null) {
        val displayName = openedCollection!!.removePrefix("Playlist: ")
        val firstTrackUri = rawFolderTracks.firstOrNull()?.uri
        Column(modifier = Modifier.fillMaxSize().background(BgMain)) {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(SpotifyGreen.copy(alpha = 0.24f), BgMain),
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    onClick = {
                                        openedCollection = null
                                        selectionMode = false
                                        selectedUris = emptySet()
                                    },
                                    color = BgCard.copy(alpha = 0.85f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Voltar",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = {
                                        selectionMode = !selectionMode
                                        if (!selectionMode) selectedUris = emptySet()
                                    }) {
                                        Icon(
                                            Icons.Default.CheckBox,
                                            contentDescription = "Selecionar músicas",
                                            tint = if (selectionMode) ErrorRed else TextPrimary,
                                        )
                                    }
                                    IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) searchText = "" }) {
                                        Icon(Icons.Default.Search, contentDescription = "Buscar", tint = if (searchOpen) SpotifyGreen else TextPrimary)
                                    }
                                    IconButton(onClick = { showToolsMenu = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Ferramentas", tint = TextPrimary)
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                EmbeddedArtworkThumb(
                                    savedUri = firstTrackUri,
                                    coverUrl = null,
                                    size = 92.dp,
                                    cornerRadius = 12.dp,
                                    maxDim = 256,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        displayName,
                                        color = TextPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${filtered.size} música(s) · ${formatSizeEstimate(filteredMb).removePrefix("~")}",
                                        color = TextMuted,
                                        fontSize = 12.sp,
                                    )
                                    Text(
                                        "Offline · Pronto sem internet",
                                        color = SpotifyGreen,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = { viewModel.playLibraryList(filtered, shuffle = false) },
                                    enabled = filtered.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.weight(1f).height(42.dp),
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tocar", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                }
                                Surface(
                                    onClick = { if (filtered.isNotEmpty()) viewModel.playLibraryList(filtered, shuffle = true) },
                                    color = BgCard,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Shuffle, contentDescription = "Aleatório", tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                                    }
                                }
                                OutlinedButton(
                                    onClick = { otgTreeLauncher.launch(null) },
                                    enabled = filtered.isNotEmpty() && !state.isExportingOtg,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    shape = RoundedCornerShape(22.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.height(42.dp),
                                ) {
                                    Icon(Icons.Default.Usb, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (state.isExportingOtg) "..." else "OTG", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                val canDeleteOpened = openedCollection !in setOf("Favoritas", "Mais Tocadas", "Recentes", "Todas")
                                if (canDeleteOpened) {
                                    Surface(
                                        onClick = { deleteCollectionTarget = openedCollection!! to rawFolderTracks.size },
                                        color = ErrorRed.copy(alpha = 0.14f),
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                                        modifier = Modifier.size(42.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Delete, contentDescription = "Apagar pasta/playlist", tint = ErrorRed, modifier = Modifier.size(19.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { SelectionActionBar(filtered) }

                item {
                    AnimatedVisibility(visible = searchOpen) {
                        OutlinedTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            placeholder = { Text("Filtrar nesta pasta...", color = TextMuted, fontSize = 13.sp) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SpotifyGreen) },
                            trailingIcon = {
                                if (searchText.isNotEmpty()) {
                                    IconButton(onClick = { searchText = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Limpar", tint = TextMuted)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SpotifyGreen,
                                unfocusedBorderColor = BorderSubtle,
                                focusedContainerColor = BgCard,
                                unfocusedContainerColor = BgCard,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Padrão" to 0, "A–Z" to 1, "Artista" to 2, "Mais tocadas" to 3).forEach { (lbl, idx) ->
                            FilterChip(
                                selected = sortMode == idx,
                                onClick = { sortMode = idx },
                                label = { Text(lbl, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SpotifyGreen,
                                    selectedLabelColor = Color.Black,
                                    containerColor = BgCard,
                                    labelColor = TextMuted,
                                ),
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                            Text("Nenhuma música encontrada", color = TextMuted, fontSize = 13.sp)
                        }
                    }
                } else {
                    items(filtered, key = { it.uri }) { tr ->
                        Box(modifier = Modifier.padding(horizontal = 6.dp)) {
                            OfflineTrackRowItem(tr, filtered)
                        }
                    }
                }
            }
        }
    } else {
        // === MODO PRINCIPAL: SUA BIBLIOTECA OFFLINE ===
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgMain)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            // Topo ultra-limpo estilo Spotify
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sua Biblioteca", color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${state.libraryTracks.size} músicas · ${formatSizeEstimate(allTotalMb).removePrefix("~")}",
                        color = TextMuted,
                        fontSize = 11.5.sp,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchText = ""
                    }) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Buscar",
                            tint = if (searchOpen) SpotifyGreen else TextPrimary,
                        )
                    }
                    IconButton(onClick = { showWifiShareDialog = true }) {
                        Icon(
                            Icons.Default.WifiTethering,
                            contentDescription = "Wi-Fi Share",
                            tint = if (state.wifiShareUrl != null) SpotifyGreen else TextPrimary,
                        )
                    }
                    IconButton(onClick = { showToolsMenu = true }) {
                        if (state.isScanningLibrary || state.isTrimming || state.isExportingOtg) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                        } else {
                            Icon(Icons.Default.MoreVert, contentDescription = "Ferramentas", tint = TextPrimary)
                        }
                    }
                }
            }

            // Busca retrátil (só aparece quando tocar na Lupa)
            AnimatedVisibility(visible = searchOpen) {
                OutlinedTextField(
                    value = searchText,
                    onValueChange = {
                        searchText = it
                        if (it.isNotBlank()) viewTab = 1
                    },
                    placeholder = { Text("Buscar música, artista ou pasta offline...", color = TextMuted, fontSize = 13.sp) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SpotifyGreen) },
                    trailingIcon = {
                        if (searchText.isNotEmpty()) {
                            IconButton(onClick = { searchText = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpar", tint = TextMuted)
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SpotifyGreen,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = BgCard,
                        unfocusedContainerColor = BgCard,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                )
            }

            // Seletor segmentado limpo: Pastas & Playlists | Todas as Músicas
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = viewTab == 0,
                    onClick = { viewTab = 0 },
                    label = { Text("Pastas & Playlists (${folderCards.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyGreen,
                        selectedLabelColor = Color.Black,
                        containerColor = BgCard,
                        labelColor = TextPrimary,
                    ),
                )
                FilterChip(
                    selected = viewTab == 1,
                    onClick = { viewTab = 1 },
                    label = { Text("Músicas (${state.libraryTracks.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyGreen,
                        selectedLabelColor = Color.Black,
                        containerColor = BgCard,
                        labelColor = TextPrimary,
                    ),
                )
            }

            if (state.libraryTracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = TextMuted, modifier = Modifier.size(52.dp))
                        Text("Nenhuma música offline ainda", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Baixe playlists no Explorar ou Download para ouvir sem internet.", color = TextMuted, fontSize = 12.sp)
                    }
                }
            } else if (viewTab == 0) {
                // === VISÃO PASTAS & PLAYLISTS COM CAPAS ===
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Grade 2x2 de coleções inteligentes (estilo Spotify)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Favoritas
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFF1DB954))))
                                        .clickable { openedCollection = "Favoritas" }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                        Column {
                                            Text("Favoritas", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("${state.favoriteUris.size} músicas", color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
                                        }
                                    }
                                }
                                // Mais Tocadas
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(listOf(Color(0xFFD97706), Color(0xFF9A3412))))
                                        .clickable { openedCollection = "Mais Tocadas" }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.TrendingUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                        Column {
                                            Text("Mais Tocadas", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("${state.playCounts.size} faixas", color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
                                        }
                                    }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Recentes
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(62.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brush.linearGradient(listOf(Color(0xFF0284C7), Color(0xFF1E3A8A))))
                                        .clickable { openedCollection = "Recentes" }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Schedule, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                        Column {
                                            Text("Recentes", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("${state.recentUris.size} tocadas", color = Color.White.copy(alpha = 0.85f), fontSize = 10.5.sp)
                                        }
                                    }
                                }
                                // Nova Playlist
                                Surface(
                                    onClick = { showCreatePlaylistDialog = true },
                                    color = BgCard,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.55f)),
                                    modifier = Modifier.weight(1f).height(62.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
                                        Column {
                                            Text("Nova Playlist", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("Criar lista", color = TextMuted, fontSize = 10.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "Suas Pastas & Playlists",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    items(folderCards.chunked(2)) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { (key, label, tracks) ->
                                val firstUri = tracks.firstOrNull()?.uri
                                Surface(
                                    onClick = { openedCollection = key },
                                    color = BgCard,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(132.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(BgCardAlt),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            EmbeddedArtworkThumb(
                                                savedUri = firstUri,
                                                coverUrl = null,
                                                size = 132.dp,
                                                cornerRadius = 10.dp,
                                                maxDim = 256,
                                            )
                                            // Botão circular de Apagar pasta/playlist no canto superior direito
                                            Surface(
                                                onClick = { deleteCollectionTarget = key to tracks.size },
                                                color = Color.Black.copy(alpha = 0.62f),
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(30.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Apagar pasta ou playlist", tint = ErrorRed, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            // Botão circular de Play rápido no canto inferior direito da capa
                                            Surface(
                                                onClick = { if (tracks.isNotEmpty()) viewModel.playLibraryList(tracks, shuffle = false) },
                                                color = SpotifyGreen,
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(34.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Tocar pasta", tint = Color.Black, modifier = Modifier.size(20.dp))
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            label,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "${tracks.size} música(s)",
                                            color = TextMuted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // === VISÃO TODAS AS MÚSICAS (ESTILO SPOTIFY) ===
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { viewModel.playLibraryList(filtered, shuffle = false) },
                                enabled = filtered.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.weight(1f).height(40.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tocar tudo", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Surface(
                                onClick = { if (filtered.isNotEmpty()) viewModel.playLibraryList(filtered, shuffle = true) },
                                color = BgCard,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Shuffle, contentDescription = "Aleatório", tint = SpotifyGreen, modifier = Modifier.size(19.dp))
                                }
                            }
                            Surface(
                                onClick = {
                                    selectionMode = !selectionMode
                                    if (!selectionMode) selectedUris = emptySet()
                                },
                                color = if (selectionMode) ErrorRed.copy(alpha = 0.18f) else BgCard,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, if (selectionMode) ErrorRed else BorderSubtle),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Selecionar para apagar",
                                        tint = if (selectionMode) ErrorRed else TextMuted,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }
                        }
                    }

                    item { SelectionActionBar(filtered) }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("Recentes" to 0, "A–Z" to 1, "Artista" to 2, "Mais tocadas" to 3).forEach { (lbl, idx) ->
                                FilterChip(
                                    selected = sortMode == idx,
                                    onClick = { sortMode = idx },
                                    label = { Text(lbl, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SpotifyGreen,
                                        selectedLabelColor = Color.Black,
                                        containerColor = BgCard,
                                        labelColor = TextMuted,
                                    ),
                                )
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                                Text("Nenhuma música encontrada", color = TextMuted, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(filtered, key = { it.uri }) { tr ->
                            OfflineTrackRowItem(tr, filtered)
                        }
                    }
                }
            }
        }
    }

    // Confirmação: Apagar pasta baixada ou playlist personalizada
    deleteCollectionTarget?.let { (key, count) ->
        val isCustomPl = key.startsWith("Playlist: ")
        val cleanName = key.removePrefix("Playlist: ")
        AlertDialog(
            onDismissRequest = { deleteCollectionTarget = null },
            containerColor = BgCard,
            title = {
                Text(
                    if (isCustomPl) "Apagar playlist '$cleanName'?" else "Apagar pasta '$cleanName'?",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    if (isCustomPl) {
                        "A playlist será removida da sua biblioteca (os arquivos de áudio no celular serão mantidos)."
                    } else {
                        "Isso apagará permanentemente as $count música(s) baixada(s) desta pasta do seu celular."
                    },
                    color = TextMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isCustomPl) {
                            state.customPlaylists.firstOrNull { it.name == cleanName }?.let {
                                viewModel.deleteCustomPlaylist(it.id)
                            }
                        } else {
                            viewModel.deleteLibraryFolder(key)
                        }
                        if (openedCollection == key) {
                            openedCollection = null
                            selectionMode = false
                            selectedUris = emptySet()
                        }
                        deleteCollectionTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                ) {
                    Text(if (isCustomPl) "Apagar playlist" else "Apagar tudo")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCollectionTarget = null }) {
                    Text("Cancelar", color = TextMuted)
                }
            },
        )
    }

    // Confirmação: Apagar uma música individual
    deleteTrackTarget?.let { tr ->
        AlertDialog(
            onDismissRequest = { deleteTrackTarget = null },
            containerColor = BgCard,
            title = { Text("Apagar música?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remover '${viewModel.formatDisplayTitle(tr.title)}' (${tr.artist}) permanentemente do seu celular?",
                    color = TextMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteLibraryTrack(tr)
                        deleteTrackTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                ) {
                    Text("Apagar")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTrackTarget = null }) {
                    Text("Cancelar", color = TextMuted)
                }
            },
        )
    }

    // Confirmação: Apagar várias músicas selecionadas
    if (confirmDeleteSelected) {
        val targets = filtered.filter { it.uri in selectedUris }
        AlertDialog(
            onDismissRequest = { confirmDeleteSelected = false },
            containerColor = BgCard,
            title = { Text("Apagar ${targets.size} música(s)?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Os arquivos selecionados serão apagados permanentemente do armazenamento do celular.",
                    color = TextMuted,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteLibraryTracks(targets)
                        selectionMode = false
                        selectedUris = emptySet()
                        confirmDeleteSelected = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                ) {
                    Text("Apagar ${targets.size}")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteSelected = false }) {
                    Text("Cancelar", color = TextMuted)
                }
            },
        )
    }

    // Menu centralizado de Ferramentas da Biblioteca (deixa o topo super limpo!)
    if (showToolsMenu) {
        AlertDialog(
            onDismissRequest = { showToolsMenu = false },
            containerColor = BgCard,
            title = { Text("Ferramentas da Biblioteca", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    @Composable
                    fun ToolItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
                        Surface(
                            onClick = {
                                showToolsMenu = false
                                onClick()
                            },
                            color = BgCardAlt,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(sub, color = TextMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    ToolItem(Icons.Default.Usb, "Exportar Pendrive OTG (Pioneer)", "Copia as faixas na ordem certa para som automotivo") {
                        if (filtered.isNotEmpty()) otgTreeLauncher.launch(null)
                    }
                    ToolItem(Icons.Default.WifiTethering, "Wi-Fi Share (PC sem cabo)", "Transfira músicas ou .zip para o computador") {
                        showWifiShareDialog = true
                    }
                    ToolItem(Icons.Default.Storage, "Armazenamento & Duplicadas", "Ver espaço por pasta e remover músicas repetidas") {
                        showStorageDialog = true
                    }
                    ToolItem(Icons.Default.VerifiedUser, "Verificar Integridade", "Detecta arquivos corrompidos ou incompletos") {
                        showIntegrityDialog = true
                        viewModel.scanLibraryIntegrity()
                    }
                    ToolItem(Icons.AutoMirrored.Filled.PlaylistPlay, "Exportar Playlist (.m3u)", "Salva arquivo de playlist para outros players") {
                        val safeName = if (activeFolderKey == "Todas") "beatsync_playlist.m3u"
                        else "${TitleFormatter.sanitizeFileName(activeFolderKey.removePrefix("Playlist: "))}.m3u"
                        m3uLauncher.launch(safeName)
                    }
                    ToolItem(Icons.Default.BarChart, "Meu BeatSync (Estatísticas)", "Tempo ouvido, artistas e faixas mais tocadas") {
                        viewModel.refreshStats()
                        showStatsDialog = true
                    }
                    ToolItem(Icons.Default.Refresh, "Reescanear Biblioteca", "Atualiza novas músicas salvas no armazenamento") {
                        viewModel.refreshLibrary()
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolsMenu = false }) {
                    Text("Fechar", color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    trimTarget?.let { tr ->
        TrimAudioDialog(
            track = tr,
            onDismiss = { trimTarget = null },
            onConfirm = { startSec, endSec ->
                trimTarget = null
                viewModel.trimLibraryTrack(tr, startSec, endSec)
            },
        )
    }

    renameTarget?.let { tr ->
        RenameTrackDialog(
            track = tr,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle, newArtist ->
                renameTarget = null
                viewModel.renameLibraryTrack(tr, newTitle, newArtist)
            },
        )
    }

    if (showStorageDialog) {
        val dupExtras = remember(state.libraryTracks) { viewModel.findOfflineDuplicates() }
        StorageStatsDialog(
            allTracks = state.libraryTracks,
            duplicateTracks = dupExtras,
            onDismiss = { showStorageDialog = false },
            onDeleteFolder = { folder -> viewModel.deleteLibraryFolder(folder) },
            onDeleteSelectedDuplicates = { targets -> viewModel.deleteLibraryTracks(targets) },
        )
    }

    if (showWifiShareDialog) {
        val isOnline = state.wifiShareUrl != null
        val folderCount = remember(state.libraryTracks) {
            state.libraryTracks.map { it.folderName }.distinct().size
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showWifiShareDialog = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = BgCard,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, if (isOnline) SpotifyGreen.copy(alpha = 0.6f) else BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Cabeçalho com gradiente sutil
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (isOnline) SpotifyGreen.copy(alpha = 0.24f) else BgCardAlt,
                                        BgCard,
                                    )
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                color = if (isOnline) SpotifyGreen else BgCardAlt,
                                shape = CircleShape,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.WifiTethering,
                                        contentDescription = null,
                                        tint = if (isOnline) Color.Black else TextMuted,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "BeatSync Wi-Fi Direct",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 17.sp,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        color = if (isOnline) SpotifyGreen.copy(alpha = 0.2f) else BgCardAlt,
                                        shape = RoundedCornerShape(99.dp),
                                        border = BorderStroke(1.dp, if (isOnline) SpotifyGreen else BorderSubtle),
                                    ) {
                                        Text(
                                            text = if (isOnline) "● ONLINE" else "DESLIGADO",
                                            color = if (isOnline) SpotifyGreen else TextMuted,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    Text(
                                        "${state.libraryTracks.size} músicas · $folderCount pastas",
                                        color = TextMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showWifiShareDialog = false },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Fechar", tint = TextMuted)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isOnline) {
                            val url = state.wifiShareUrl!!
                            val qrBmp = remember(url) { QrCodeHelper.generateQrBitmap(url, 380) }
                            Surface(
                                color = BgMain,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (qrBmp != null) {
                                        Surface(
                                            color = Color.White,
                                            shape = RoundedCornerShape(14.dp),
                                        ) {
                                            Image(
                                                bitmap = qrBmp.asImageBitmap(),
                                                contentDescription = "QR Code Wi-Fi Direct",
                                                modifier = Modifier
                                                    .size(176.dp)
                                                    .padding(8.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        url,
                                        color = SpotifyGreen,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                    Text(
                                        "Aponte a câmera ou abra este endereço no PC, TV ou outro celular na mesma rede Wi-Fi.",
                                        color = TextMuted,
                                        fontSize = 11.5.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    )
                                }
                            }

                            // 3 ações rápidas: Copiar, Abrir, Compartilhar
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(url))
                                    },
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.ContentCopy, null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copiar", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = { openExternalUrl(context, url) },
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.OpenInBrowser, null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Abrir", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val send = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Acesse minhas músicas no BeatSync Wi-Fi: $url")
                                            }
                                            context.startActivity(Intent.createChooser(send, "Compartilhar link Wi-Fi"))
                                        }
                                    },
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.Share, null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Enviar", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Button(
                                onClick = { viewModel.toggleWifiShare() },
                                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Desligar Servidor Wi-Fi", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        } else {
                            Text(
                                "Transforme seu celular em um servidor local para ouvir e transferir músicas sem cabo USB — direto pelo navegador ou pelo BeatSync Desktop.",
                                color = TextMuted,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                            )
                            Surface(
                                color = BgMain,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Headphones, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                                        Text("Toque suas músicas no PC, Smart TV ou outro celular", color = TextPrimary, fontSize = 12.sp)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Download, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                                        Text("Baixe músicas individuais ou pastas inteiras em .zip", color = TextPrimary, fontSize = 12.sp)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.Default.Sync, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                                        Text("Conexão automática com o BeatSync Desktop na rede", color = TextPrimary, fontSize = 12.sp)
                                    }
                                }
                            }
                            Button(
                                onClick = { viewModel.toggleWifiShare() },
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Ligar Wi-Fi Direct", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent("android.settings.TETHER_SETTINGS"))
                                    }.onFailure {
                                        runCatching {
                                            context.startActivity(Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS))
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, BorderSubtle),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sem Wi-Fi? Abrir Roteador Wi-Fi (Hotspot)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "Dica: ligue o Roteador Wi-Fi do celular e conecte o PC ou outro celular nele — não gasta seus dados móveis!",
                                color = TextMuted,
                                fontSize = 11.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showIntegrityDialog) {
        AlertDialog(
            onDismissRequest = { showIntegrityDialog = false },
            containerColor = BgCard,
            title = { Text("Verificador de Integridade", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.isCheckingIntegrity) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                            Text("Analisando arquivos de áudio...", color = TextMuted, fontSize = 13.sp)
                        }
                    } else if (state.corruptedTracks.isEmpty()) {
                        Text("✓ Todos os ${state.libraryTracks.size} arquivos estão íntegros e prontos para tocar!", color = SpotifyGreen, fontSize = 13.sp)
                    } else {
                        Text(
                            "Encontrados ${state.corruptedTracks.size} arquivo(s) corrompido(s) ou com 0 KB:",
                            color = ErrorRed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                        state.corruptedTracks.take(8).forEach { bad ->
                            Text("• ${bad.title} (${bad.sizeBytes / 1024} KB)", color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                if (!state.isCheckingIntegrity && state.corruptedTracks.isNotEmpty()) {
                    Button(
                        onClick = {
                            viewModel.deleteCorruptedTracks()
                            showIntegrityDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                    ) {
                        Text("Remover corrompidas", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showIntegrityDialog = false }) { Text("Fechar", color = TextMuted) }
            },
        )
    }

    if (showStatsDialog) {
        val listenMin = state.stats.totalListenSec / 60L
        val listenHrs = listenMin / 60L
        val remMin = listenMin % 60L
        val totalLibMb = state.libraryTracks.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
        val topPlayed = state.libraryTracks
            .filter { (state.playCounts[it.uri] ?: 0) > 0 }
            .sortedByDescending { state.playCounts[it.uri] ?: 0 }
            .take(5)
        AlertDialog(
            onDismissRequest = { showStatsDialog = false },
            containerColor = BgCard,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.BarChart, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                    Text("Meu BeatSync", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = BgCardAlt,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Headphones, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                                Text("Tempo total ouvido: ${listenHrs}h ${remMin}min", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Download, contentDescription = null, tint = TextMuted, modifier = Modifier.size(15.dp))
                                Text("Baixadas no BeatSync: ${state.stats.totalDownloadedCount} faixa(s)", color = TextMuted, fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Storage, contentDescription = null, tint = TextMuted, modifier = Modifier.size(15.dp))
                                Text("Biblioteca offline: ${state.libraryTracks.size} música(s) (${formatSizeEstimate(totalLibMb).removePrefix("~")})", color = TextMuted, fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                                Text("Favoritas: ${state.favoriteUris.size} · Sync: ${state.savedPlaylists.size}", color = TextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                    if (topPlayed.isNotEmpty()) {
                        Text("Top 5 Mais Tocadas", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        topPlayed.forEachIndexed { idx, tr ->
                            val cnt = state.playCounts[tr.uri] ?: 0
                            Text(
                                "${idx + 1}. ${tr.title} — ${tr.artist} (${cnt}x)",
                                color = TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStatsDialog = false }) { Text("Fechar", color = SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
        )
    }

    tagEditTarget?.let { target ->
        var tTitle by remember(target.id) { mutableStateOf(target.title) }
        var tArtist by remember(target.id) { mutableStateOf(target.artist) }
        var tAlbum by remember(target.id) { mutableStateOf(target.folderName) }
        var pickedCoverUri by remember(target.id) { mutableStateOf<Uri?>(null) }
        val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
            if (u != null) pickedCoverUri = u
        }
        AlertDialog(
            onDismissRequest = { tagEditTarget = null },
            containerColor = BgCard,
            title = { Text("Editar Tags ID3 & Capa", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tTitle,
                        onValueChange = { tTitle = it },
                        label = { Text("Título") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = tArtist,
                        onValueChange = { tArtist = it },
                        label = { Text("Artista") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = tAlbum,
                        onValueChange = { tAlbum = it },
                        label = { Text("Álbum") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { coverPicker.launch("image/*") },
                        border = BorderStroke(1.dp, SpotifyGreen),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (pickedCoverUri != null) "✓ Nova capa selecionada" else "Escolher nova capa da galeria",
                            color = SpotifyGreen,
                            fontSize = 12.sp,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.editOfflineTrackTags(target, tTitle, tArtist, tAlbum, pickedCoverUri)
                        tagEditTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                ) {
                    Text("Salvar Tags", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tagEditTarget = null }) { Text("Cancelar", color = TextMuted) }
            },
        )
    }

    if (showCreatePlaylistDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = BgCard,
            title = { Text("Nova Playlist Offline", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nome (ex.: Churrasco, Viagem...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createCustomPlaylist(newName)
                        showCreatePlaylistDialog = false
                    },
                    enabled = newName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                ) {
                    Text("Criar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancelar", color = TextMuted) }
            },
        )
    }

    addToPlaylistTarget?.let { tr ->
        var quickName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addToPlaylistTarget = null },
            containerColor = BgCard,
            title = { Text("Adicionar à Playlist", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.customPlaylists.isNotEmpty()) {
                        state.customPlaylists.forEach { pl ->
                            val inside = tr.uri in pl.trackUris
                            Surface(
                                onClick = {
                                    viewModel.toggleTrackInCustomPlaylist(pl.id, tr.uri)
                                    addToPlaylistTarget = null
                                },
                                color = if (inside) HeroStart else BgCardAlt,
                                border = BorderStroke(1.dp, if (inside) SpotifyGreen else BorderSubtle),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("♫ ${pl.name} (${pl.trackUris.size})", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(if (inside) "✓ Na playlist" else "+ Adicionar", color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = quickName,
                        onValueChange = { quickName = it },
                        label = { Text("Ou criar nova playlist...", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                if (quickName.isNotBlank()) {
                    Button(
                        onClick = {
                            viewModel.createCustomPlaylist(quickName, initialTrackUri = tr.uri)
                            addToPlaylistTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                    ) {
                        Text("Criar e Adicionar", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { addToPlaylistTarget = null }) { Text("Fechar", color = TextMuted) }
            },
        )
    }
}

@Composable
private fun RenameTrackDialog(
    track: LibraryTrack,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Renomear / Editar Tags", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título da música", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    label = { Text("Artista", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onConfirm(title, artist) },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
            ) {
                Text("Salvar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMuted) }
        },
    )
}

@Composable
private fun StorageStatsDialog(
    allTracks: List<LibraryTrack>,
    duplicateTracks: List<LibraryTrack>,
    onDismiss: () -> Unit,
    onDeleteFolder: (String) -> Unit,
    onDeleteSelectedDuplicates: (List<LibraryTrack>) -> Unit,
) {
    val totalBytes = allTracks.sumOf { it.sizeBytes }.coerceAtLeast(1L)
    val totalMb = totalBytes / (1024.0 * 1024.0)
    val totalSec = allTracks.sumOf { if (it.durationSec > 0) it.durationSec else 210 }
    val hours = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val byFolder = allTracks.groupBy { it.folderName }
        .map { (name, list) -> Triple(name, list.size, list.sumOf { it.sizeBytes }) }
        .sortedByDescending { it.third }
    var confirmFolder by remember { mutableStateOf<String?>(null) }
    var showDuplicatesReviewer by remember { mutableStateOf(false) }

    val duplicateGroups = remember(allTracks) {
        allTracks.groupBy { tr ->
            val normTitle = tr.title.lowercase().replace(Regex("""^\d+\.\s*"""), "").filter { it.isLetterOrDigit() }
            val normArtist = tr.artist.lowercase().filter { it.isLetterOrDigit() }
            if (normTitle.length >= 3) "$normTitle|$normArtist" else ""
        }.filterKeys { it.isNotEmpty() }
            .values
            .filter { it.size > 1 }
            .map { group -> group.sortedByDescending { it.sizeBytes } }
            .sortedBy { it.first().title.lowercase() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Armazenamento & Estatísticas", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = HeroStart,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${allTracks.size} música(s) offline", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "Espaço total: ${formatSizeEstimate(totalMb).removePrefix("~")} · ~${hours}h ${mins}min de áudio",
                            color = TextPrimary,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (duplicateTracks.isNotEmpty()) {
                    val dupMb = duplicateTracks.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
                    Surface(
                        color = WarnGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, WarnGold),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${duplicateTracks.size} duplicada(s) em ${duplicateGroups.size} música(s)", color = WarnGold, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("Veja em qual playlist está e escolha o que manter", color = TextMuted, fontSize = 11.sp)
                            }
                            Button(
                                onClick = { showDuplicatesReviewer = true },
                                colors = ButtonDefaults.buttonColors(containerColor = WarnGold, contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text("Revisar", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }
                }
                byFolder.forEach { (folder, count, bytes) ->
                    val frac = (bytes.toFloat() / totalBytes.toFloat()).coerceIn(0.03f, 1f)
                    val mb = bytes / (1024.0 * 1024.0)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$count faixa(s) · ${formatSizeEstimate(mb).removePrefix("~")}", color = TextMuted, fontSize = 11.sp)
                            }
                            IconButton(onClick = { confirmFolder = folder }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Apagar pasta", tint = ErrorRed, modifier = Modifier.size(18.dp))
                            }
                        }
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                            color = SpotifyGreen,
                            trackColor = BgCardAlt,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = SpotifyGreen, fontWeight = FontWeight.Bold) }
        },
    )

    confirmFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { confirmFolder = null },
            containerColor = BgCard,
            title = { Text("Apagar '$folder'?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Isso removerá todas as músicas baixadas desta pasta do seu celular.", color = TextMuted, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFolder(folder)
                        confirmFolder = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                ) {
                    Text("Apagar tudo")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFolder = null }) { Text("Cancelar", color = TextMuted) }
            },
        )
    }

    if (showDuplicatesReviewer && duplicateGroups.isNotEmpty()) {
        // Por padrão sugere manter a 1ª cópia (maior arquivo) e marcar as extras para apagar,
        // mas o usuário escolhe livremente em qual pasta manter ou apagar cada faixa!
        var markedToDelete by remember(duplicateGroups) {
            mutableStateOf(
                duplicateGroups.flatMap { grp -> grp.drop(1).map { it.uri } }.toSet()
            )
        }
        val selectedTracks = remember(duplicateGroups, markedToDelete) {
            duplicateGroups.flatten().filter { it.uri in markedToDelete }
        }
        val freeMb = selectedTracks.sumOf { it.sizeBytes } / (1024.0 * 1024.0)

        AlertDialog(
            onDismissRequest = { showDuplicatesReviewer = false },
            containerColor = BgCard,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Revisar Duplicadas (${duplicateGroups.size})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Toque em uma cópia para alternar entre MANTER (verde) e APAGAR (vermelho).",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    duplicateGroups.forEach { group ->
                        val head = group.first()
                        Surface(
                            color = BgCardAlt,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    head.title.replace(Regex("""^\d+\.\s*"""), ""),
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${head.artist} · ${group.size} cópias",
                                    color = TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                group.forEach { copy ->
                                    val willDelete = copy.uri in markedToDelete
                                    val copyMb = copy.sizeBytes / (1024.0 * 1024.0)
                                    Surface(
                                        onClick = {
                                            markedToDelete = if (willDelete) {
                                                markedToDelete - copy.uri
                                            } else {
                                                markedToDelete + copy.uri
                                            }
                                        },
                                        color = if (willDelete) ErrorRed.copy(alpha = 0.14f) else SpotifyGreen.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (willDelete) ErrorRed.copy(alpha = 0.55f) else SpotifyGreen.copy(alpha = 0.50f),
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "Pasta: ${copy.folderName}",
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${formatSizeEstimate(copyMb).removePrefix("~")} · ${copy.displayPath.substringAfterLast('/')}",
                                                    color = TextMuted,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                if (willDelete) "APAGAR" else "MANTER",
                                                color = if (willDelete) ErrorRed else SpotifyGreen,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 10.5.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (selectedTracks.isNotEmpty()) {
                            onDeleteSelectedDuplicates(selectedTracks)
                        }
                        showDuplicatesReviewer = false
                    },
                    enabled = selectedTracks.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = Color.White),
                ) {
                    Text(
                        if (selectedTracks.isEmpty()) "Nada marcado"
                        else "Apagar ${selectedTracks.size} (${formatSizeEstimate(freeMb).removePrefix("~")})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDuplicatesReviewer = false }) {
                    Text("Cancelar", color = TextMuted)
                }
            },
        )
    }
}

@Composable
private fun TrimAudioDialog(
    track: LibraryTrack,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    var startText by remember { mutableStateOf("0:00") }
    var endText by remember {
        val defaultEnd = if (track.durationSec in 5..30) track.durationSec else 30
        mutableStateOf(TitleFormatter.formatDuration(defaultEnd))
    }

    fun parseSec(raw: String): Int? {
        val parts = raw.trim().split(":")
        return when (parts.size) {
            1 -> parts[0].toIntOrNull()
            2 -> {
                val m = parts[0].toIntOrNull() ?: return null
                val s = parts[1].toIntOrNull() ?: return null
                m * 60 + s
            }
            else -> null
        }
    }

    val startVal = parseSec(startText)
    val endVal = parseSec(endText)
    val valid = startVal != null && endVal != null && startVal >= 0 && endVal > startVal

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgCard,
        title = { Text("Cortar Trecho (FFmpeg)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Recorte um trecho de '${track.title}' para usar como toque de celular ou status. O arquivo será salvo na pasta Recortes.",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it },
                        label = { Text("Início (mm:ss)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it },
                        label = { Text("Fim (mm:ss)", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (valid) onConfirm(startVal!!, endVal!!) },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
            ) {
                Text("Recortar MP3", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMuted) }
        },
    )
}

@Composable
private fun SettingsScreen(viewModel: BeatSyncViewModel, state: BeatSyncUiState) {
    val s = state.settings
    val context = LocalContext.current
    val installedVer = remember { AppUpdater.installedVersionName(context) }
    val installedCode = remember { AppUpdater.installedVersionCode(context) }

    // Filtro rápido por categoria (0=Tudo, 1=Áudio, 2=Rede, 3=Contas, 4=Sistema)
    var selectedCategory by remember { mutableIntStateOf(0) }
    val categories = remember { listOf("Tudo", "Áudio", "Rede", "Contas", "Sistema") }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.setCustomOutputTree(uri)
    }
    val cookiePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importCookieUri(uri)
    }
    val ytLoginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val path = res.data?.getStringExtra(YouTubeLoginActivity.EXTRA_COOKIE_PATH).orEmpty()
            if (path.isNotBlank()) viewModel.onCookiesSavedFromWebView(path)
        }
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackupToUri(uri)
    }
    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importBackupFromUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cabeçalho limpo + resumo do perfil ativo
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Configurações", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "${s.format.uppercase()} ${s.bitrate} · ${s.concurrency}x · Tema ${s.themeMode} · v$installedVer",
                color = TextMuted,
                fontSize = 11.5.sp,
            )
        }

        // Pills de categoria (navegação rápida sem rolagem infinita)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categories.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedCategory == idx,
                    onClick = { selectedCategory = idx },
                    label = { Text(label, fontSize = 12.sp, fontWeight = if (selectedCategory == idx) FontWeight.Bold else FontWeight.Medium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SpotifyGreen,
                        selectedLabelColor = Color.Black,
                        containerColor = BgCard,
                        labelColor = TextMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selectedCategory == idx,
                        borderColor = BorderSubtle,
                        selectedBorderColor = SpotifyGreen,
                    ),
                )
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // 1. GERAL & APARÊNCIA (Tudo / Sistema)
        // ═══════════════════════════════════════════════════════════════
        if (selectedCategory == 0 || selectedCategory == 4) {
            SettingsSectionHeader("Aparência e Pasta", Icons.Default.Palette)
            SettingsCard {
                Text("Tema do aplicativo", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Escuro", "AMOLED", "Claro").forEach { mode ->
                        SettingsChip(
                            label = mode,
                            selected = s.themeMode == mode,
                            onClick = { viewModel.updateSettings { it.copy(themeMode = mode) } },
                        )
                    }
                }

                SettingsDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Pasta de destino", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            text = if (s.customTreeUri.isNotBlank()) {
                                s.customFolderLabel.ifBlank { "Pasta personalizada" }
                            } else {
                                "Music/BeatSync/ (padrão)"
                            },
                            color = SpotifyGreen,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (s.customTreeUri.isNotBlank()) {
                            TextButton(
                                onClick = { viewModel.resetOutputFolder() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text("Padrão", color = TextMuted, fontSize = 11.5.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { folderPicker.launch(null) },
                            border = BorderStroke(1.dp, BorderSubtle),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp), tint = TextPrimary)
                            Spacer(Modifier.width(5.dp))
                            Text("Alterar", color = TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // 2. ÁUDIO, VELOCIDADE E PLAYER (Tudo / Áudio)
        // ═══════════════════════════════════════════════════════════════
        if (selectedCategory == 0 || selectedCategory == 1) {
            SettingsSectionHeader("Áudio e Player", Icons.Default.Tune)
            SettingsCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Formato de áudio", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("mp3", "m4a", "opus", "flac").forEach { fmt ->
                            SettingsChip(
                                label = if (fmt == "m4a") "M4A Turbo" else fmt.uppercase(),
                                selected = s.format == fmt,
                                onClick = { viewModel.updateSettings { it.copy(format = fmt) } },
                            )
                        }
                    }
                    Text(
                        "M4A Turbo salva sem re-encodar (< 1s) e toca em carros e players modernos.",
                        color = TextMuted,
                        fontSize = 11.sp,
                    )
                }

                SettingsDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Qualidade (Bitrate)", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("128k", "192k", "256k", "320k").forEach { br ->
                            SettingsChip(
                                label = br,
                                selected = s.bitrate == br,
                                onClick = { viewModel.updateSettings { it.copy(bitrate = br) } },
                            )
                        }
                    }
                }

                SettingsDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Downloads simultâneos", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(1, 2, 3, 4, 6).forEach { count ->
                            SettingsChip(
                                label = "${count}x",
                                selected = s.concurrency == count,
                                onClick = { viewModel.updateSettings { it.copy(concurrency = count) } },
                            )
                        }
                    }
                }

                SettingsDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Crossfade no player", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Transição suave entre o fim de uma faixa e o início da próxima.", color = TextMuted, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0 to "Desligado", 3 to "3s", 5 to "5s", 8 to "8s").forEach { (sec, label) ->
                            SettingsChip(
                                label = label,
                                selected = s.crossfadeSec == sec,
                                onClick = { viewModel.updateSettings { it.copy(crossfadeSec = sec) } },
                            )
                        }
                    }
                }

                SettingsDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Padronização de títulos", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Modo Título", "CAIXA ALTA", "Original").forEach { mode ->
                            SettingsChip(
                                label = mode,
                                selected = s.titleCaseMode == mode,
                                onClick = { viewModel.updateSettings { it.copy(titleCaseMode = mode) } },
                            )
                        }
                    }
                }
            }

            // 3. ARQUIVOS E FILTROS (Tudo / Áudio)
            SettingsSectionHeader("Arquivos e Filtros", Icons.Default.MusicNote)
            SettingsCard {
                SettingSwitch(
                    label = "Embutir capa da música",
                    subtitle = "Salva a arte do álbum dentro do arquivo de áudio.",
                    checked = s.embedCover,
                ) { v -> viewModel.updateSettings { it.copy(embedCover = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Limpar títulos do YouTube",
                    subtitle = "Remove tags como (Vídeo Oficial), hashtags e emojis.",
                    checked = s.cleanYouTubeTitles,
                ) { v -> viewModel.updateSettings { it.copy(cleanYouTubeTitles = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "SponsorBlock",
                    subtitle = "Corta intros faladas, aplausos e silêncios automaticamente.",
                    checked = s.sponsorBlock,
                ) { v -> viewModel.updateSettings { it.copy(sponsorBlock = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Normalizar volume",
                    subtitle = "Equilibra o volume para som automotivo (loudnorm).",
                    checked = s.normalizeAudio,
                ) { v -> viewModel.updateSettings { it.copy(normalizeAudio = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Letras sincronizadas (.lrc)",
                    subtitle = "Baixa arquivo de letra junto com a música (opcional).",
                    checked = s.downloadLyrics,
                ) { v -> viewModel.updateSettings { it.copy(downloadLyrics = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Numerar faixas da playlist",
                    subtitle = "Adiciona prefixo 01., 02., 03. no nome do arquivo.",
                    checked = s.playlistNumbering,
                ) { v -> viewModel.updateSettings { it.copy(playlistNumbering = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Criar subpasta por playlist",
                    subtitle = "Organiza cada playlist em sua própria pasta.",
                    checked = s.folderByPlaylist,
                ) { v -> viewModel.updateSettings { it.copy(folderByPlaylist = v) } }
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // 4. REDE & AUTOMAÇÃO (Tudo / Rede)
        // ═══════════════════════════════════════════════════════════════
        if (selectedCategory == 0 || selectedCategory == 2) {
            SettingsSectionHeader("Rede e Automação", Icons.Default.Wifi)
            SettingsCard {
                SettingSwitch(
                    label = "Baixar apenas no Wi-Fi",
                    subtitle = "Protege seu pacote de dados móveis.",
                    checked = s.wifiOnly,
                ) { v -> viewModel.updateSettings { it.copy(wifiOnly = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Economia de dados no streaming",
                    subtitle = "Usa áudio Opus leve quando estiver no 4G/5G.",
                    checked = s.streamDataSaverOnCellular,
                ) { v -> viewModel.updateSettings { it.copy(streamDataSaverOnCellular = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Pausar com bateria baixa",
                    subtitle = "Pausa downloads se a bateria ficar abaixo de 20% fora da tomada.",
                    checked = s.pauseLowBattery,
                ) { v -> viewModel.updateSettings { it.copy(pauseLowBattery = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Auto-Play no Bluetooth",
                    subtitle = "Retoma a música ao conectar no som do carro ou fone.",
                    checked = s.bluetoothAutoPlay,
                ) { v -> viewModel.updateSettings { it.copy(bluetoothAutoPlay = v) } }
                SettingsDivider()
                SettingSwitch(
                    label = "Auto-Sync em segundo plano",
                    subtitle = "Atualiza playlists salvas automaticamente no Wi-Fi.",
                    checked = s.autoSyncEnabled,
                ) { v -> viewModel.setAutoSync(enabled = v) }

                AnimatedVisibility(visible = s.autoSyncEnabled) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Frequência do Auto-Sync", color = TextMuted, fontSize = 11.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(12 to "A cada 12h", 24 to "1x por dia (24h)").forEach { (hrs, label) ->
                                SettingsChip(
                                    label = label,
                                    selected = s.autoSyncIntervalHours == hrs,
                                    onClick = { viewModel.setAutoSync(enabled = true, intervalHours = hrs) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // 5. CONTAS & MOTOR (Tudo / Contas)
        // ═══════════════════════════════════════════════════════════════
        if (selectedCategory == 0 || selectedCategory == 3) {
            SettingsSectionHeader("Contas e Motor", Icons.Default.AccountCircle)

            // YouTube & Motor Nativo
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("YouTube e Motor Nativo", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text(
                            text = if (s.cookieFilePath.isNotBlank()) "Cookies configurados" else "Sem login (opcional — use se pedir login)",
                            color = if (s.cookieFilePath.isNotBlank()) SpotifyGreen else TextMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                    Surface(
                        color = if (s.cookieFilePath.isNotBlank()) SpotifyGreen.copy(alpha = 0.16f) else BgCardAlt,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (s.cookieFilePath.isNotBlank()) "Ativo" else "Opcional",
                            color = if (s.cookieFilePath.isNotBlank()) SpotifyGreen else TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }

                Button(
                    onClick = { ytLoginLauncher.launch(Intent(context, YouTubeLoginActivity::class.java)) },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fazer login no YouTube", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { cookiePicker.launch(arrayOf("text/plain", "*/*")) },
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text("Cookies (.txt)", color = TextPrimary, fontSize = 11.5.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { viewModel.updateYtDlpEngine() },
                        enabled = !state.isUpdatingEngine,
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        if (state.isUpdatingEngine) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text("Atualizar yt-dlp", color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 11.5.sp, maxLines = 1)
                    }
                }
                if (s.cookieFilePath.isNotBlank()) {
                    TextButton(
                        onClick = { viewModel.clearCookieFile() },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text("Remover cookies salvos", color = ErrorRed, fontSize = 11.5.sp)
                    }
                }
            }

            // API Oficial do Spotify (Opcional)
            SettingsCard {
                var spId by remember(s.spotifyClientId) { mutableStateOf(s.spotifyClientId) }
                var spSecret by remember(s.spotifyClientSecret) { mutableStateOf(s.spotifyClientSecret) }
                var showSpotifyTutorial by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("API Oficial do Spotify", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    TextButton(
                        onClick = { showSpotifyTutorial = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Como criar?", color = SpotifyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "Opcional (exige Spotify Premium no Developer). YouTube Music e Deezer já funcionam grátis sem chave.",
                    color = TextMuted,
                    fontSize = 11.5.sp,
                )
                SettingSwitch(
                    label = "Ativar aba Spotify com credenciais próprias",
                    checked = s.spotifyApiEnabled,
                ) { v -> viewModel.updateSettings { it.copy(spotifyApiEnabled = v) } }

                AnimatedVisibility(visible = s.spotifyApiEnabled) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = spId,
                            onValueChange = {
                                spId = it
                                viewModel.updateSettings { st -> st.copy(spotifyClientId = it.trim()) }
                            },
                            label = { Text("Spotify Client ID", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = spSecret,
                            onValueChange = {
                                spSecret = it
                                viewModel.updateSettings { st -> st.copy(spotifyClientSecret = it.trim()) }
                            },
                            label = { Text("Spotify Client Secret", fontSize = 12.sp) },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { viewModel.testSpotifyApiCredentials(spId, spSecret) },
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Testar e Salvar Credenciais", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                if (showSpotifyTutorial) {
                    AlertDialog(
                        onDismissRequest = { showSpotifyTutorial = false },
                        containerColor = BgCard,
                        title = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Tutorial rápido (1 min)", color = SpotifyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text("Criar App no Spotify Developer", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Nota: o Spotify passou a exigir assinatura Spotify Premium ativa na conta dona do app para liberar a Web API.\n\n" +
                                        "1. Acesse developer.spotify.com/dashboard e entre com sua conta Spotify Premium.\n\n" +
                                        "2. Toque em 'Create app' e preencha:\n" +
                                        "   • App name: BeatSync\n" +
                                        "   • Redirect URIs: http://127.0.0.1:8888/callback (toque em Add)\n" +
                                        "   • Marque a opção 'Web API'\n\n" +
                                        "3. Aceite os termos e toque em 'Save'.\n\n" +
                                        "4. Abra 'Settings' no app criado, copie o Client ID e toque em 'View client secret' para copiar o Client Secret.\n\n" +
                                        "5. Cole ambos aqui no BeatSync e toque em 'Testar e Salvar'.",
                                    color = TextMuted,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showSpotifyTutorial = false
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.spotify.com/dashboard"))
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Abrir Spotify Developer", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showSpotifyTutorial = false }) {
                                Text("Fechar", color = TextMuted)
                            }
                        },
                    )
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════
        // 6. BACKUP, ATUALIZAÇÕES & AJUDA (Tudo / Sistema)
        // ═══════════════════════════════════════════════════════════════
        if (selectedCategory == 0 || selectedCategory == 4) {
            SettingsSectionHeader("Backup e Atualizações", Icons.Default.SystemUpdate)

            // Backup JSON
            SettingsCard {
                Text("Backup das Playlists (JSON)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                Text(
                    "Exporte ou importe suas playlists e ajustes (compatível com o BeatSync do PC).",
                    color = TextMuted,
                    fontSize = 11.5.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { exportBackupLauncher.launch("beatsync_backup.json") },
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Exportar", color = TextPrimary, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Importar", color = TextPrimary, fontSize = 12.sp)
                    }
                }
            }

            // Atualização Automática (OTA) — visual limpo com servidor avançado recolhido
            SettingsCard {
                var updUrl by remember(s.updateServerUrl) { mutableStateOf(s.updateServerUrl) }
                var updTok by remember(s.updateAuthToken) { mutableStateOf(s.updateAuthToken) }
                var showAdvancedOta by remember { mutableStateOf(false) }
                val act = context as? Activity
                val availUpd = state.availableUpdate
                val dlPct = state.updateDownloadPct
                val isCachedReady = remember(availUpd?.sha256, dlPct) {
                    if (availUpd != null && dlPct == null && act != null) AppUpdater.isCachedUpdateReady(act, availUpd) else false
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Atualização do App (OTA)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text("Versão v$installedVer · build $installedCode", color = TextMuted, fontSize = 11.5.sp)
                    }
                    Surface(
                        color = if (availUpd != null) SpotifyGreen.copy(alpha = 0.16f) else BgCardAlt,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (availUpd != null) "v${availUpd.versionName}" else "Atualizado",
                            color = if (availUpd != null) SpotifyGreen else TextMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { viewModel.checkAppUpdate(silent = false) },
                        enabled = !state.isCheckingUpdate,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpotifyGreen,
                            contentColor = Color.Black,
                            disabledContainerColor = SpotifyGreen.copy(alpha = 0.7f),
                            disabledContentColor = Color.Black,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (state.isCheckingUpdate) "Verificando..." else "Verificar",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                    if (availUpd != null && act != null) {
                        Button(
                            onClick = { viewModel.installAvailableUpdate(act) },
                            enabled = dlPct == null,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SpotifyGreen,
                                contentColor = Color.Black,
                                disabledContainerColor = SpotifyGreen,
                                disabledContentColor = Color.Black,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                when {
                                    dlPct != null -> if (dlPct > 0) "Baixando $dlPct%" else "Baixando..."
                                    isCachedReady -> "Instalar agora"
                                    else -> "Atualizar"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }

                if (dlPct != null) {
                    LinearProgressIndicator(
                        progress = { (dlPct.coerceIn(0, 100)) / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = SpotifyGreen,
                        trackColor = BorderSubtle,
                    )
                }

                // Toggle discreto para servidor personalizado
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showAdvancedOta = !showAdvancedOta }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Servidor personalizado (Avançado)", color = TextMuted, fontSize = 11.5.sp)
                    Icon(
                        imageVector = if (showAdvancedOta) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(visible = showAdvancedOta) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = updUrl,
                            onValueChange = {
                                updUrl = it
                                viewModel.updateSettings { cur -> cur.copy(updateServerUrl = it.trim()) }
                            },
                            label = { Text("URL do Servidor OTA", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = updTok,
                            onValueChange = {
                                updTok = it
                                viewModel.updateSettings { cur -> cur.copy(updateAuthToken = it.trim()) }
                            },
                            label = { Text("Token Bearer (opcional)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Ajuda e Guias (sem duplicação)
            SettingsSectionHeader("Ajuda e Guias", Icons.Default.HelpOutline)
            SettingsCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { viewModel.reopenOnboarding() },
                        border = BorderStroke(1.dp, BorderSubtle),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("Boas-vindas", color = TextPrimary, fontSize = 12.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { viewModel.reopenCoachTour() },
                        border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("Guia Interativo", color = SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SettingsSectionHeader(title: String, icon: ImageVector) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(SpotifyGreen.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(14.dp))
        }
        Text(
            text = title.uppercase(),
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = BgCard),
        border = BorderStroke(1.dp, BorderSubtle),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(BorderSubtle.copy(alpha = 0.55f))
    )
}

@Composable
private fun SettingsChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = SpotifyGreen,
            selectedLabelColor = Color.Black,
            containerColor = BgCardAlt,
            labelColor = TextPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = BorderSubtle,
            selectedBorderColor = SpotifyGreen,
        ),
    )
}

@Composable
private fun SettingSwitch(
    label: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = TextMuted, fontSize = 11.sp, lineHeight = 14.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = SpotifyGreen,
                checkedThumbColor = Color.White,
            ),
        )
    }
}
