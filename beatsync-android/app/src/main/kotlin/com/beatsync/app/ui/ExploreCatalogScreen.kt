package com.beatsync.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Shuffle
import java.util.Calendar
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.beatsync.app.data.CatalogItem
import com.beatsync.app.data.CatalogSearchResult
import com.beatsync.app.data.DeezerApiClient
import com.beatsync.app.data.RecentCollection
import com.beatsync.app.data.SpotifyApiClient
import com.beatsync.app.data.PlayerState
import com.beatsync.app.data.TitleFormatter
import com.beatsync.app.data.TrackItem
import com.beatsync.app.ui.theme.BgBar
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary

private data class GenreCardSpec(
    val title: String,
    val subtitle: String,
    val query: String,
    val accent: Color,
)

private val QUICK_GENRES = listOf(
    GenreCardSpec("Sertanejo 2026", "Lançamentos & Ao Vivo", "Sertanejo 2026", Color(0xFF1DB954)),
    GenreCardSpec("Modão Raiz", "Viola & Clássicos", "Modão Sertanejo Raiz", Color(0xFFD97706)),
    GenreCardSpec("Pagode & Samba", "Roda & Churrasco", "Pagode 2026", Color(0xFFE11D48)),
    GenreCardSpec("Funk Hits", "Baile & Mandelão", "Funk 2026", Color(0xFFA855F7)),
    GenreCardSpec("Pop Brasil", "Hits Nacionais", "Pop Brasil 2026", Color(0xFF38BDF8)),
    GenreCardSpec("Eletrônica", "Club & House", "Eletronica 2026", Color(0xFF14B8A6)),
    GenreCardSpec("Rock Clássico", "Guitarras & Hinos", "Rock Classico", Color(0xFFEF4444)),
    GenreCardSpec("Gospel", "Louvor & Adoração", "Louvor Gospel 2026", Color(0xFF60A5FA)),
)

@Composable
fun ExploreCatalogScreen(
    result: CatalogSearchResult?,
    isLoading: Boolean,
    catalogSource: String,
    spotifyApiAvailable: Boolean,
    detailItem: CatalogItem?,
    detailTracks: List<TrackItem>,
    isLoadingDetail: Boolean,
    loadingPreviewId: String?,
    playerState: PlayerState,
    onSelectSource: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onInspectCollection: (CatalogItem) -> Unit,
    onCloseDetail: () -> Unit,
    onPlayPlaylist: (startIndex: Int, shuffle: Boolean) -> Unit,
    onSendDetailToDownload: () -> Unit,
    onSelectSongForDownload: (CatalogItem) -> Unit,
    onPreviewCatalogSong: (CatalogItem) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenWebBrowser: () -> Unit,
    recentCollections: List<RecentCollection> = emptyList(),
    artistProfileName: String? = null,
    artistProfileResult: CatalogSearchResult? = null,
    isLoadingArtistProfile: Boolean = false,
    onCloseArtistProfile: () -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onPlayNextTrack: (TrackItem) -> Unit = {},
) {
    var query by remember { mutableStateOf(result?.query.orEmpty()) }
    var filterTab by remember { mutableIntStateOf(0) } // 0=Tudo, 1=Músicas, 2=Playlists, 3=Álbuns
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Bom dia"
            in 12..17 -> "Boa tarde"
            else -> "Boa noite"
        }
    }

    BackHandler(enabled = artistProfileName != null || detailItem != null) {
        if (detailItem != null) onCloseDetail() else onCloseArtistProfile()
    }

    fun submit(q: String) {
        val clean = q.trim()
        if (clean.isNotEmpty()) {
            query = clean
            keyboard?.hide()
            onSearch(clean)
        }
    }

    // === MODO PÁGINA DEDICADA DO ARTISTA ===
    if (artistProfileName != null && detailItem == null) {
        val artRes = artistProfileResult
        val heroCover = artRes?.songs?.firstOrNull()?.coverUrl ?: artRes?.albums?.firstOrNull()?.coverUrl
        Column(modifier = Modifier.fillMaxSize().background(BgMain)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(SpotifyGreen.copy(alpha = 0.28f), BgMain)))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = onCloseArtistProfile,
                            color = BgCard.copy(alpha = 0.85f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = TextPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text("Artista", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier.size(82.dp).clip(CircleShape).background(BgCardAlt),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!heroCover.isNullOrBlank()) {
                                AsyncImage(model = heroCover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(36.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(artistProfileName, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (isLoadingArtistProfile) "Carregando discografia..." else "${artRes?.songs?.size ?: 0} top músicas · ${artRes?.albums?.size ?: 0} álbuns",
                                color = TextMuted,
                                fontSize = 12.sp,
                            )
                            Button(
                                onClick = { artRes?.songs?.firstOrNull()?.let { onPreviewCatalogSong(it) } },
                                enabled = !isLoadingArtistProfile && !artRes?.songs.isNullOrEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tocar Top Músicas", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
            if (isLoadingArtistProfile) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SpotifyGreen)
                }
            } else if (artRes != null) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (artRes.songs.isNotEmpty()) {
                        item { SectionTitleRow("Populares", Icons.Default.MusicNote) }
                        items(artRes.songs.take(10), key = { "art_${it.url}" }) { song ->
                            Surface(
                                color = BgCard,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.fillMaxWidth().clickable { onPreviewCatalogSong(song) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(BgCardAlt), contentAlignment = Alignment.Center) {
                                        if (!song.coverUrl.isNullOrBlank()) {
                                            AsyncImage(model = song.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        } else {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen)
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(song.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(song.subtitle, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onSelectSongForDownload(song) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Download, contentDescription = "Baixar", tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (artRes.albums.isNotEmpty()) {
                        item {
                            SectionTitleRow("Álbuns", Icons.Default.Album)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(artRes.albums, key = { "art_alb_${it.url}" }) { alb ->
                                    CatalogSquareCard(item = alb, badge = "ÁLBUM", onClick = { onInspectCollection(alb) })
                                }
                            }
                        }
                    }
                    if (artRes.playlists.isNotEmpty()) {
                        item {
                            SectionTitleRow("Playlists", Icons.AutoMirrored.Filled.QueueMusic)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(artRes.playlists, key = { "art_pl_${it.url}" }) { pl ->
                                    CatalogSquareCard(item = pl, badge = "PLAYLIST", onClick = { onInspectCollection(pl) })
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // === MODO DETALHE DA PLAYLIST / ÁLBUM (ESTILO SPOTIFY) ===
    if (detailItem != null) {
        val totalSec = remember(detailTracks) { detailTracks.sumOf { it.durationSec } }
        val totalDurLabel = remember(totalSec) {
            if (totalSec >= 3600) "${totalSec / 3600}h ${(totalSec % 3600) / 60}min"
            else if (totalSec > 0) "${totalSec / 60} min"
            else ""
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgMain),
        ) {
            // Cabeçalho com gradiente sutil + botão voltar + capa + ações Tocar / Aleatório / Baixar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(SpotifyGreen.copy(alpha = 0.22f), BgMain),
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            onClick = onCloseDetail,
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
                        Text(
                            text = if (detailItem.kind == "album") "Álbum" else "Playlist",
                            color = TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgCardAlt),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!detailItem.coverUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = detailItem.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    tint = SpotifyGreen,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                detailItem.title,
                                color = TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 20.sp,
                            )
                            Text(
                                detailItem.subtitle.ifBlank { "${detailTracks.size} músicas" },
                                color = TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!isLoadingDetail && detailTracks.isNotEmpty()) {
                                Text(
                                    buildString {
                                        append("${detailTracks.size} faixas")
                                        if (totalDurLabel.isNotBlank()) append(" · $totalDurLabel")
                                    },
                                    color = SpotifyGreen,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    // Barra de ações: Tocar (streaming) + Aleatório + Baixar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { onPlayPlaylist(0, false) },
                            enabled = !isLoadingDetail && detailTracks.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tocar", fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp)
                        }
                        Surface(
                            onClick = {
                                if (!isLoadingDetail && detailTracks.isNotEmpty()) onPlayPlaylist(0, true)
                            },
                            color = BgCard,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Shuffle,
                                    contentDescription = "Tocar aleatório",
                                    tint = if (!isLoadingDetail && detailTracks.isNotEmpty()) SpotifyGreen else TextMuted,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onSendDetailToDownload,
                            enabled = !isLoadingDetail && detailTracks.isNotEmpty(),
                            border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.65f)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.height(40.dp),
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Baixar", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            if (isLoadingDetail) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = SpotifyGreen)
                        Text("Carregando lista de músicas...", color = TextMuted, fontSize = 13.sp)
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(detailTracks, key = { _, tr -> tr.id }) { idx, tr ->
                        val isCurrent = playerState.currentTrack?.id == tr.id
                        val isLoadingPrev = loadingPreviewId == tr.id || (isCurrent && playerState.isBuffering)
                        val isPlayingThis = isCurrent && playerState.isPlaying
                        var dragAcc by remember(tr.id) { mutableStateOf(0f) }
                        Surface(
                            color = if (isCurrent) SpotifyGreen.copy(alpha = 0.12f) else BgCard,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (isCurrent) SpotifyGreen else BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(tr.id) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { dragAcc = 0f },
                                        onHorizontalDrag = { _, d -> dragAcc += d },
                                        onDragEnd = {
                                            if (dragAcc > 90f) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onPlayNextTrack(tr)
                                            }
                                            dragAcc = 0f
                                        },
                                    )
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .clickable {
                                        if (isPlayingThis) onTogglePlayPause() else onPlayPlaylist(idx, false)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    String.format("%02d", tr.index),
                                    color = if (isCurrent) SpotifyGreen else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        tr.title,
                                        color = if (isCurrent) SpotifyGreen else TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        tr.artist + if (tr.durationSec > 0) " · ${TitleFormatter.formatDuration(tr.durationSec)}" else "",
                                        color = TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (isPlayingThis) onTogglePlayPause() else onPlayPlaylist(idx, false)
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    when {
                                        isLoadingPrev -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                                        isPlayingThis -> Icon(Icons.Default.Pause, contentDescription = "Pausar", tint = SpotifyGreen)
                                        else -> Icon(Icons.Default.PlayArrow, contentDescription = "Tocar", tint = SpotifyGreen)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // === MODO HOME / BUSCA PRINCIPAL DO EXPLORAR ===
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgMain)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        // Cabeçalho de boas-vindas + atalho Navegador Web
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    greeting,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    "Ouça playlists sem baixar ou salve offline",
                    color = TextMuted,
                    fontSize = 11.5.sp,
                )
            }
            OutlinedButton(
                onClick = onOpenWebBrowser,
                border = BorderStroke(1.dp, BorderSubtle),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Icon(Icons.Default.Language, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("Navegador", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    "Buscar músicas, playlists...",
                    color = TextMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = SpotifyGreen) },
            trailingIcon = {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                } else if (query.isNotEmpty() || result != null) {
                    IconButton(onClick = {
                        query = ""
                        onClearSearch()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Limpar", tint = TextMuted)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(query) }),
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SpotifyGreen,
                unfocusedBorderColor = BorderSubtle,
                focusedContainerColor = BgCard,
                unfocusedContainerColor = BgCard,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val activeSrc = if (catalogSource == "spotify" && !spotifyApiAvailable) "ytm" else catalogSource
                FilterChip(
                    selected = activeSrc == "ytm",
                    onClick = { onSelectSource("ytm") },
                    leadingIcon = { YtMusicBrandIcon(size = 16.dp) },
                    label = { Text("YT Music", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFFF0033).copy(alpha = 0.20f),
                        selectedLabelColor = TextPrimary,
                        containerColor = BgCard,
                        labelColor = TextMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = activeSrc == "ytm",
                        borderColor = BorderSubtle,
                        selectedBorderColor = Color(0xFFFF0033),
                    ),
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = activeSrc == "deezer",
                    onClick = { onSelectSource("deezer") },
                    leadingIcon = { DeezerBrandIcon(size = 16.dp) },
                    label = { Text("Deezer", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFA238FF).copy(alpha = 0.22f),
                        selectedLabelColor = TextPrimary,
                        containerColor = BgCard,
                        labelColor = TextMuted,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = activeSrc == "deezer",
                        borderColor = BorderSubtle,
                        selectedBorderColor = Color(0xFFA238FF),
                    ),
                    modifier = Modifier.weight(1f),
                )
                if (spotifyApiAvailable) {
                    FilterChip(
                        selected = activeSrc == "spotify",
                        onClick = { onSelectSource("spotify") },
                        leadingIcon = { SpotifyBrandIcon(size = 16.dp) },
                        label = { Text("Spotify", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SpotifyGreen.copy(alpha = 0.20f),
                            selectedLabelColor = TextPrimary,
                            containerColor = BgCard,
                            labelColor = TextMuted,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = activeSrc == "spotify",
                            borderColor = BorderSubtle,
                            selectedBorderColor = SpotifyGreen,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            if (result == null && !isLoading) {
                val activeSrc = if (catalogSource == "spotify" && !spotifyApiAvailable) "ytm" else catalogSource
                val featuredOfficial = when (activeSrc) {
                    "spotify" -> SpotifyApiClient.officialBrazilPlaylists
                    "deezer" -> DeezerApiClient.officialBrazilPlaylists
                    else -> SpotifyApiClient.officialYtMusicPlaylists
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    if (recentCollections.isNotEmpty()) {
                        item {
                            Text(
                                "Continuar ouvindo",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        items(recentCollections.take(6).chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { rc ->
                                    Surface(
                                        onClick = {
                                            onInspectCollection(
                                                CatalogItem(
                                                    kind = rc.kind,
                                                    title = rc.title,
                                                    subtitle = rc.subtitle,
                                                    coverUrl = rc.coverUrl,
                                                    url = rc.url,
                                                )
                                            )
                                        },
                                        color = BgCard,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, BorderSubtle),
                                        modifier = Modifier.weight(1f).height(54.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier.size(54.dp).background(BgCardAlt),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (!rc.coverUrl.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = rc.coverUrl,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
                                                }
                                            }
                                            Text(
                                                rc.title,
                                                color = TextPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                lineHeight = 14.sp,
                                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (activeSrc) {
                                "spotify" -> SpotifyBrandIcon(size = 20.dp)
                                "deezer" -> DeezerBrandIcon(size = 20.dp)
                                else -> YtMusicBrandIcon(size = 20.dp)
                            }
                            Text(
                                text = when (activeSrc) {
                                    "spotify" -> "Oficiais Spotify Brasil"
                                    "deezer" -> "Oficiais Deezer Brasil"
                                    else -> "Oficiais YouTube Music Brasil"
                                },
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(featuredOfficial, key = { it.url }) { pl ->
                                CatalogSquareCard(
                                    item = pl,
                                    badge = when (activeSrc) {
                                        "spotify" -> "SPOTIFY"
                                        "deezer" -> "DEEZER"
                                        else -> "YT MUSIC"
                                    },
                                    onClick = { onInspectCollection(pl) },
                                )
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Explorar por estilo",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    items(QUICK_GENRES.chunked(2)) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { g ->
                                Surface(
                                    onClick = { submit(g.query) },
                                    color = BgCard,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(66.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(g.accent.copy(alpha = 0.11f), Color.Transparent),
                                                ),
                                            ),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .height(32.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(g.accent),
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    g.title,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    g.subtitle,
                                                    color = TextMuted,
                                                    fontSize = 10.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = null,
                                                tint = TextMuted.copy(alpha = 0.65f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                return@Column
            }

            if (isLoading && result == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = SpotifyGreen)
                        Text("Buscando músicas, playlists e álbuns...", color = TextMuted, fontSize = 13.sp)
                    }
                }
                return@Column
            }

            result?.let { res ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val tabs = listOf(
                        "Tudo" to 0,
                        "Músicas (${res.songs.size})" to 1,
                        "Playlists (${res.playlists.size})" to 2,
                        "Álbuns (${res.albums.size})" to 3,
                    )
                    tabs.forEach { (label, idx) ->
                        FilterChip(
                            selected = filterTab == idx,
                            onClick = { filterTab = idx },
                            label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SpotifyGreen,
                                selectedLabelColor = Color.Black,
                                containerColor = BgCard,
                                labelColor = TextPrimary,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (filterTab == 0 && res.playlists.isNotEmpty()) {
                        item {
                            SectionTitleRow("Playlists (${res.playlists.size})", Icons.AutoMirrored.Filled.QueueMusic)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(res.playlists, key = { it.url }) { item ->
                                    val b = if (item.subtitle.startsWith("Spotify Oficial")) "OFICIAL" else "PLAYLIST"
                                    CatalogSquareCard(item = item, badge = b, onClick = { onInspectCollection(item) })
                                }
                            }
                        }
                    } else if (filterTab == 2 && res.playlists.isNotEmpty()) {
                        item {
                            SectionTitleRow("Todas as Playlists (${res.playlists.size})", Icons.AutoMirrored.Filled.QueueMusic)
                        }
                        items(res.playlists.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { item ->
                                    val b = if (item.subtitle.startsWith("Spotify Oficial")) "OFICIAL" else "PLAYLIST"
                                    CatalogGridCard(
                                        item = item,
                                        badge = b,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onInspectCollection(item) },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (filterTab == 0 && res.albums.isNotEmpty()) {
                        item {
                            SectionTitleRow("Álbuns (${res.albums.size})", Icons.Default.Album)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(res.albums, key = { it.url }) { item ->
                                    CatalogSquareCard(item = item, badge = "ÁLBUM", onClick = { onInspectCollection(item) })
                                }
                            }
                        }
                    } else if (filterTab == 3 && res.albums.isNotEmpty()) {
                        item {
                            SectionTitleRow("Todos os Álbuns (${res.albums.size})", Icons.Default.Album)
                        }
                        items(res.albums.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                pair.forEach { item ->
                                    CatalogGridCard(
                                        item = item,
                                        badge = "ÁLBUM",
                                        modifier = Modifier.weight(1f),
                                        onClick = { onInspectCollection(item) },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if ((filterTab == 0 || filterTab == 1) && res.songs.isNotEmpty()) {
                        item {
                            SectionTitleRow("Músicas", Icons.Default.MusicNote)
                        }
                        items(res.songs, key = { it.url }) { song ->
                            val songTempId = "cat_${song.videoId ?: song.url.hashCode()}"
                            val isCurrent = playerState.currentTrack?.id == songTempId
                            val isLoadingPrev = loadingPreviewId == songTempId || (isCurrent && playerState.isBuffering)
                            val isPlayingThis = isCurrent && playerState.isPlaying
                            Surface(
                                color = BgCard,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (isPlayingThis) SpotifyGreen else BorderSubtle),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(BgCardAlt)
                                            .clickable {
                                                if (isPlayingThis) onTogglePlayPause() else onPreviewCatalogSong(song)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (!song.coverUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = song.coverUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen)
                                        }
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                if (isPlayingThis) onTogglePlayPause() else onPreviewCatalogSong(song)
                                            },
                                    ) {
                                        Text(
                                            song.title,
                                            color = if (isPlayingThis) SpotifyGreen else TextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            song.subtitle,
                                            color = TextMuted,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isPlayingThis) onTogglePlayPause() else onPreviewCatalogSong(song)
                                        },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        when {
                                            isLoadingPrev -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SpotifyGreen)
                                            isPlayingThis -> Icon(Icons.Default.Pause, contentDescription = "Pausar prévia", tint = SpotifyGreen)
                                            else -> Icon(Icons.Default.PlayArrow, contentDescription = "Ouvir prévia", tint = SpotifyGreen)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onSelectSongForDownload(song) },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Download,
                                            contentDescription = "Abrir para baixar",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun YtMusicBrandIcon(size: androidx.compose.ui.unit.Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        drawCircle(color = Color(0xFFFF0033), radius = r)
        drawCircle(
            color = Color.White,
            radius = r * 0.62f,
            style = Stroke(width = r * 0.14f),
        )
        val tri = Path().apply {
            moveTo(cx - r * 0.18f, cy - r * 0.30f)
            lineTo(cx + r * 0.34f, cy)
            lineTo(cx - r * 0.18f, cy + r * 0.30f)
            close()
        }
        drawPath(path = tri, color = Color.White)
    }
}

@Composable
private fun SpotifyBrandIcon(size: androidx.compose.ui.unit.Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = this.size.minDimension / 2f
        drawCircle(color = Color(0xFF1DB954), radius = r)
        val strokeW = r * 0.17f
        val p1 = Path().apply {
            moveTo(w * 0.22f, h * 0.38f)
            quadraticTo(w * 0.50f, h * 0.27f, w * 0.78f, h * 0.42f)
        }
        val p2 = Path().apply {
            moveTo(w * 0.26f, h * 0.54f)
            quadraticTo(w * 0.50f, h * 0.45f, w * 0.74f, h * 0.57f)
        }
        val p3 = Path().apply {
            moveTo(w * 0.31f, h * 0.69f)
            quadraticTo(w * 0.50f, h * 0.62f, w * 0.68f, h * 0.71f)
        }
        drawPath(p1, color = Color.Black, style = Stroke(width = strokeW, cap = StrokeCap.Round))
        drawPath(p2, color = Color.Black, style = Stroke(width = strokeW * 0.88f, cap = StrokeCap.Round))
        drawPath(p3, color = Color.Black, style = Stroke(width = strokeW * 0.78f, cap = StrokeCap.Round))
    }
}

@Composable
private fun DeezerBrandIcon(size: androidx.compose.ui.unit.Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = this.size.minDimension / 2f
        drawCircle(color = Color(0xFFA238FF), radius = r)
        val strokeW = r * 0.22f
        drawLine(Color.White, Offset(w * 0.30f, h * 0.68f), Offset(w * 0.30f, h * 0.48f), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.50f, h * 0.68f), Offset(w * 0.50f, h * 0.30f), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.70f, h * 0.68f), Offset(w * 0.70f, h * 0.40f), strokeWidth = strokeW, cap = StrokeCap.Round)
    }
}

@Composable
private fun SectionTitleRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
        Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CatalogSquareCard(
    item: CatalogItem,
    badge: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = BgCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.width(154.dp),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgCardAlt),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(40.dp))
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                ) {
                    Text(
                        badge,
                        color = SpotifyGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                item.title,
                color = TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                item.subtitle,
                color = TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CatalogGridCard(
    item: CatalogItem,
    badge: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = BgCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BgCardAlt),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(40.dp))
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                ) {
                    Text(
                        badge,
                        color = SpotifyGreen,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                item.title,
                color = TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                item.subtitle,
                color = TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
