package com.beatsync.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.beatsync.app.data.ArtworkHelper
import com.beatsync.app.data.EqState
import com.beatsync.app.data.LyricLine
import com.beatsync.app.data.PlayerState
import com.beatsync.app.data.TitleFormatter
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.ErrorRed
import com.beatsync.app.ui.theme.HeroStart
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary

/**
 * Barrinhas animadas de equalizador para indicar a faixa em reprodução.
 */
@Composable
fun AnimatedEqualizerBars(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val h1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "eq1",
    )
    val h2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse),
        label = "eq2",
    )
    val h3 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
        label = "eq3",
    )

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(if (isPlaying) h1 else 0.3f, if (isPlaying) h2 else 0.55f, if (isPlaying) h3 else 0.35f).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(2.dp))
                    .background(SpotifyGreen)
            )
        }
    }
}

/**
 * Miniatura inteligente que exibe a capa remota (coverUrl) ou a capa real embutida no MP3/M4A (ArtworkHelper).
 */
@Composable
fun EmbeddedArtworkThumb(
    savedUri: String?,
    coverUrl: String?,
    size: Dp,
    cornerRadius: Dp = 8.dp,
    maxDim: Int = 160,
) {
    val context = LocalContext.current
    var embeddedBmp by remember(savedUri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(savedUri, coverUrl) {
        if (coverUrl.isNullOrBlank() && !savedUri.isNullOrBlank()) {
            embeddedBmp = ArtworkHelper.loadEmbeddedArt(context, savedUri, maxDim = maxDim)
        }
    }

    when {
        !coverUrl.isNullOrBlank() -> {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius)),
            )
        }
        embeddedBmp != null -> {
            Image(
                bitmap = embeddedBmp!!.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius)),
            )
        }
        else -> {
            Box(
                modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius)).background(BgCardAlt),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(size * 0.5f))
            }
        }
    }
}

/**
 * Player em Tela Cheia com degradê dinâmico da capa, Modo Carro, Velocidade, Seekbar, Letra, EQ, Timer e Fila.
 */
@Composable
fun NowPlayingFullScreenDialog(
    playerState: PlayerState,
    eqState: EqState,
    eqPresets: List<String>,
    isFavorite: Boolean,
    lyrics: List<LyricLine>,
    isLoadingLyrics: Boolean,
    formatTitle: (String) -> String,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSeek: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRequestLyrics: () -> Unit,
    onSetSleepMinutes: (Int) -> Unit,
    onSetSleepEndOfTrack: () -> Unit,
    onCancelSleep: () -> Unit,
    onSetEqEnabled: (Boolean) -> Unit,
    onSelectEqPreset: (String) -> Unit,
    onSetEqBand: (Int, Int) -> Unit,
    onSetBassBoost: (Int) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSaveOffline: () -> Unit = {},
    onToggleRadio: () -> Unit = {},
    onRemoveQueueIndex: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onSaveQueueAsPlaylist: (String) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
) {
    val track = playerState.currentTrack ?: return
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var mode by remember { mutableIntStateOf(0) } // 0 = Capa, 1 = Letra, 2 = Fila
    var carMode by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }

    // Carrega capa (local embutida OU remota do streaming) + extrai cor dominante dinâmica para o degradê!
    var artForColor by remember(track.id, track.savedUri, track.coverUrl) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(track.id, track.savedUri, track.coverUrl) {
        artForColor = if (!track.savedUri.isNullOrBlank()) {
            ArtworkHelper.loadEmbeddedArt(context, track.savedUri, maxDim = 420)
        } else if (!track.coverUrl.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val conn = URL(track.coverUrl).openConnection().apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    conn.getInputStream().use { inp ->
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeStream(inp, null, opts)
                    }
                }.getOrNull()
            }
        } else null
    }
    val rawDynamicColor = remember(track.id, artForColor) {
        val key = track.savedUri ?: track.coverUrl ?: track.id
        ArtworkHelper.extractDominantColor(key, artForColor) ?: HeroStart
    }
    val dynamicTopColor by animateColorAsState(targetValue = rawDynamicColor, label = "dyn_bg")

    LaunchedEffect(mode, track.id) {
        if (mode == 1) onRequestLyrics()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        if (carMode) {
            CarModeOverlay(
                playerState = playerState,
                isFavorite = isFavorite,
                formatTitle = formatTitle,
                onExitCarMode = { carMode = false },
                onToggleFavorite = onToggleFavorite,
                onPrev = onPrev,
                onTogglePlay = onTogglePlay,
                onNext = onNext,
            )
            return@Dialog
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(dynamicTopColor, BgMain, BgMain)))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Cabeçalho com Minimizar, Título/Timer, Modo Carro, Velocidade e Favorita
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Minimizar", tint = TextPrimary, modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(
                        if (playerState.isPreview) "STREAMING ONLINE" else "TOCANDO AGORA",
                        color = if (playerState.isPreview) SpotifyGreen else TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    if (playerState.sleepRemainingSec > 0 || playerState.sleepAtEndOfTrack) {
                        val sleepTxt = if (playerState.sleepAtEndOfTrack) "Timer: fim da faixa"
                        else "Timer: ${TitleFormatter.formatDuration(playerState.sleepRemainingSec)}"
                        Text(sleepTxt, color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                            val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - playerState.playbackSpeed) < 0.05f }
                            val next = speeds[(curIdx + 1) % speeds.size]
                            onSetPlaybackSpeed(next)
                        },
                    ) {
                        Text(
                            "${playerState.playbackSpeed}x",
                            color = if (playerState.playbackSpeed != 1.0f) SpotifyGreen else TextMuted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                    IconButton(onClick = { carMode = true }) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = "Modo Carro", tint = TextPrimary)
                    }
                    if (track.savedUri.isNullOrBlank()) {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSaveOffline()
                        }) {
                            Icon(Icons.Default.Download, contentDescription = "Salvar Offline", tint = SpotifyGreen)
                        }
                    } else {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleFavorite()
                        }) {
                            Icon(
                                if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Favoritar",
                                tint = if (isFavorite) SpotifyGreen else TextPrimary,
                            )
                        }
                    }
                }
            }

            // Área Central (Capa Real / Letra / Fila)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (mode) {
                    0 -> {
                        var showHeartPop by remember(track.id) { mutableStateOf(false) }
                        LaunchedEffect(showHeartPop) {
                            if (showHeartPop) {
                                kotlinx.coroutines.delay(650L)
                                showHeartPop = false
                            }
                        }
                        var dragAccum by remember(track.id) { mutableStateOf(0f) }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .pointerInput(track.id) {
                                        detectTapGestures(
                                            onDoubleTap = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onToggleFavorite()
                                                showHeartPop = true
                                            },
                                        )
                                    }
                                    .pointerInput(track.id) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { dragAccum = 0f },
                                            onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                                            onDragEnd = {
                                                if (dragAccum < -95f) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onNext()
                                                } else if (dragAccum > 95f) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onPrev()
                                                }
                                                dragAccum = 0f
                                            },
                                        )
                                    },
                            ) {
                                when {
                                    !track.coverUrl.isNullOrBlank() -> {
                                        AsyncImage(
                                            model = track.coverUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(265.dp).clip(RoundedCornerShape(20.dp)),
                                        )
                                    }
                                    artForColor != null -> {
                                        Image(
                                            bitmap = artForColor!!.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(265.dp).clip(RoundedCornerShape(20.dp)),
                                        )
                                    }
                                    else -> {
                                        Box(
                                            modifier = Modifier.size(250.dp).clip(RoundedCornerShape(24.dp)).background(BgCardAlt),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(92.dp))
                                        }
                                    }
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = showHeartPop,
                                    enter = scaleIn() + fadeIn(),
                                    exit = scaleOut() + fadeOut(),
                                ) {
                                    Icon(
                                        Icons.Default.Favorite,
                                        contentDescription = null,
                                        tint = SpotifyGreen,
                                        modifier = Modifier.size(84.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            AudioSpectrumVisualizer(
                                isPlaying = playerState.isPlaying,
                                accentColor = SpotifyGreen,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Deslize a capa para trocar · 2x toque para favoritar",
                                color = TextMuted.copy(alpha = 0.7f),
                                fontSize = 10.sp,
                            )
                        }
                    }

                    1 -> {
                        LyricsPanel(
                            lyrics = lyrics,
                            isLoading = isLoadingLyrics,
                            positionMs = playerState.positionMs,
                            onSeek = onSeek,
                        )
                    }

                    else -> {
                        QueuePanel(
                            playerState = playerState,
                            formatTitle = formatTitle,
                            onSelect = onPlayQueueIndex,
                            onRemove = onRemoveQueueIndex,
                            onMove = onMoveQueueItem,
                            onSaveAsPlaylist = onSaveQueueAsPlaylist,
                        )
                    }
                }
            }

            // Título + Artista
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = formatTitle(track.title),
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatTitle(track.artist),
                    color = SpotifyGreen.copy(alpha = 0.9f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable {
                        onDismiss()
                        onOpenArtist(track.artist)
                    },
                )
            }

            Spacer(Modifier.height(8.dp))

            // Seekbar arrastável
            var draggingVal by remember { mutableStateOf<Float?>(null) }
            val durationF = playerState.durationMs.coerceAtLeast(1).toFloat()
            val sliderVal = draggingVal ?: playerState.positionMs.toFloat().coerceIn(0f, durationF)

            Slider(
                value = sliderVal,
                onValueChange = { draggingVal = it },
                onValueChangeFinished = {
                    draggingVal?.let { onSeek(it.toInt()) }
                    draggingVal = null
                },
                valueRange = 0f..durationF,
                colors = SliderDefaults.colors(
                    thumbColor = SpotifyGreen,
                    activeTrackColor = SpotifyGreen,
                    inactiveTrackColor = BorderSubtle,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(TitleFormatter.formatDuration(sliderVal.toInt() / 1000), color = TextMuted, fontSize = 11.sp)
                Text(TitleFormatter.formatDuration(playerState.durationMs / 1000), color = TextMuted, fontSize = 11.sp)
            }

            Spacer(Modifier.height(8.dp))

            // Controles principais
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = "Aleatório",
                        tint = if (playerState.shuffleEnabled) SpotifyGreen else TextMuted,
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = TextPrimary, modifier = Modifier.size(34.dp))
                }
                Surface(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePlay()
                    },
                    shape = CircleShape,
                    color = SpotifyGreen,
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Próxima", tint = TextPrimary, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = onToggleRepeat) {
                    Icon(
                        Icons.Default.Repeat,
                        contentDescription = "Repetir",
                        tint = if (playerState.repeatEnabled) SpotifyGreen else TextMuted,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Barra de utilidades: Letra / EQ / Rádio / Timer / Fila
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TextButton(onClick = { mode = if (mode == 1) 0 else 1 }) {
                    Icon(Icons.Default.Lyrics, contentDescription = null, tint = if (mode == 1) SpotifyGreen else TextMuted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Letra", color = if (mode == 1) SpotifyGreen else TextMuted, fontSize = 11.sp)
                }
                TextButton(onClick = { showEqDialog = true }) {
                    Icon(Icons.Default.Equalizer, contentDescription = null, tint = if (eqState.enabled) SpotifyGreen else TextMuted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("EQ", color = if (eqState.enabled) SpotifyGreen else TextMuted, fontSize = 11.sp)
                }
                if (playerState.isPreview) {
                    TextButton(onClick = onToggleRadio) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (playerState.radioAutoplayEnabled) SpotifyGreen else TextMuted,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text("Rádio", color = if (playerState.radioAutoplayEnabled) SpotifyGreen else TextMuted, fontSize = 11.sp)
                    }
                }
                TextButton(onClick = { showSleepDialog = true }) {
                    val active = playerState.sleepRemainingSec > 0 || playerState.sleepAtEndOfTrack
                    Icon(Icons.Default.Bedtime, contentDescription = null, tint = if (active) SpotifyGreen else TextMuted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Timer", color = if (active) SpotifyGreen else TextMuted, fontSize = 11.sp)
                }
                TextButton(onClick = { mode = if (mode == 2) 0 else 2 }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = if (mode == 2) SpotifyGreen else TextMuted, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Fila (${playerState.queue.size})", color = if (mode == 2) SpotifyGreen else TextMuted, fontSize = 11.sp)
                }
            }
        }
    }

    if (showEqDialog) {
        AlertDialog(
            onDismissRequest = { showEqDialog = false },
            containerColor = BgCard,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Equalizador & Graves", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Switch(
                        checked = eqState.enabled,
                        onCheckedChange = onSetEqEnabled,
                        colors = SwitchDefaults.colors(checkedTrackColor = SpotifyGreen, checkedThumbColor = Color.White),
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Presets", color = TextMuted, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        eqPresets.forEach { preset ->
                            FilterChip(
                                selected = eqState.presetName == preset,
                                onClick = { onSelectEqPreset(preset) },
                                label = { Text(preset, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SpotifyGreen,
                                    selectedLabelColor = Color.Black,
                                ),
                            )
                        }
                    }

                    Text("Reforço de Graves (Bass Boost): ${eqState.bassBoostPct}%", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = eqState.bassBoostPct.toFloat(),
                        onValueChange = { onSetBassBoost(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen),
                    )

                    Text("Bandas", color = TextMuted, fontSize = 12.sp)
                    eqState.bandLevels.forEachIndexed { idx, lvl ->
                        val label = eqState.bandLabels.getOrElse(idx) { "B${idx + 1}" }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, color = TextMuted, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                            Slider(
                                value = lvl.toFloat(),
                                onValueChange = { onSetEqBand(idx, it.toInt()) },
                                valueRange = -100f..100f,
                                colors = SliderDefaults.colors(thumbColor = SpotifyGreen, activeTrackColor = SpotifyGreen),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEqDialog = false }) {
                    Text("Concluir", color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            containerColor = BgCard,
            title = { Text("Sleep Timer (Dormir)", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15 to "15 minutos", 30 to "30 minutos", 45 to "45 minutos", 60 to "1 hora").forEach { (min, label) ->
                        Surface(
                            onClick = {
                                onSetSleepMinutes(min)
                                showSleepDialog = false
                            },
                            color = BgCardAlt,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(label, color = TextPrimary, modifier = Modifier.padding(12.dp), fontSize = 14.sp)
                        }
                    }
                    Surface(
                        onClick = {
                            onSetSleepEndOfTrack()
                            showSleepDialog = false
                        },
                        color = BgCardAlt,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pausar ao fim desta música", color = SpotifyGreen, modifier = Modifier.padding(12.dp), fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                if (playerState.sleepRemainingSec > 0 || playerState.sleepAtEndOfTrack) {
                    TextButton(onClick = {
                        onCancelSleep()
                        showSleepDialog = false
                    }) {
                        Text("Desativar Timer", color = ErrorRed)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text("Fechar", color = TextMuted) }
            },
        )
    }
}

@Composable
private fun LyricsPanel(
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    positionMs: Int,
    onSeek: (Int) -> Unit,
) {
    if (isLoading) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = SpotifyGreen)
            Spacer(Modifier.height(10.dp))
            Text("Buscando letra sincronizada...", color = TextMuted, fontSize = 13.sp)
        }
        return
    }
    if (lyrics.isEmpty()) {
        Text(
            "Letra não encontrada para esta faixa.",
            color = TextMuted,
            textAlign = TextAlign.Center,
            fontSize = 14.sp,
        )
        return
    }

    val activeIdx = remember(lyrics, positionMs) {
        lyrics.indexOfLast { it.timeMs <= positionMs + 250 }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIdx) {
        if (lyrics.any { it.timeMs > 0 }) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(BgCard.copy(alpha = 0.7f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(lyrics) { idx, line ->
            val isCurrent = idx == activeIdx && lyrics.any { it.timeMs > 0 }
            Text(
                text = line.text,
                color = if (isCurrent) SpotifyGreen else TextPrimary.copy(alpha = 0.65f),
                fontSize = if (isCurrent) 17.sp else 14.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = line.timeMs > 0) { onSeek(line.timeMs) },
            )
        }
    }
}

@Composable
private fun QueuePanel(
    playerState: PlayerState,
    formatTitle: (String) -> String,
    onSelect: (Int) -> Unit,
    onRemove: (Int) -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
    onSaveAsPlaylist: (String) -> Unit = {},
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var plName by remember { mutableStateOf("Minha Fila") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(16.dp))
            .background(BgCard.copy(alpha = 0.85f))
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Fila (${playerState.queue.size})",
                color = TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            if (playerState.queue.any { !it.savedUri.isNullOrBlank() }) {
                TextButton(onClick = { showSaveDialog = true }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Salvar Playlist", color = SpotifyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(playerState.queue) { idx, item ->
                val isCur = idx == playerState.currentIndex
                Surface(
                    onClick = { onSelect(idx) },
                    color = if (isCur) SpotifyGreen.copy(alpha = 0.16f) else Color.Transparent,
                    border = if (isCur) BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.6f)) else null,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isCur) {
                            AnimatedEqualizerBars(isPlaying = playerState.isPlaying, modifier = Modifier.padding(end = 10.dp))
                        } else {
                            Text(
                                "${idx + 1}.",
                                color = TextMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.width(26.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                formatTitle(item.title),
                                color = if (isCur) SpotifyGreen else TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                formatTitle(item.artist),
                                color = TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!isCur) {
                            if (idx > 0) {
                                IconButton(onClick = { onMove(idx, idx - 1) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir", tint = TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (idx < playerState.queue.lastIndex) {
                                IconButton(onClick = { onMove(idx, idx + 1) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Descer", tint = TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remover", tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = BgCard,
            title = { Text("Salvar Fila como Playlist", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = plName,
                    onValueChange = { plName = it },
                    singleLine = true,
                    placeholder = { Text("Nome da playlist", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSaveDialog = false
                    onSaveAsPlaylist(plName)
                }) {
                    Text("Salvar", color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Cancelar", color = TextMuted)
                }
            },
        )
    }
}

/**
 * Modo Carro (Direção Segura): alto contraste, botões gigantes e tela sempre acesa.
 */
@Composable
private fun CarModeOverlay(
    playerState: PlayerState,
    isFavorite: Boolean,
    formatTitle: (String) -> String,
    onExitCarMode: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    val track = playerState.currentTrack ?: return
    val view = LocalView.current
    DisposableEffect(Unit) {
        val old = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = old }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(28.dp))
                Text("MODO CARRO", color = SpotifyGreen, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, letterSpacing = 1.sp)
            }
            TextButton(onClick = onExitCarMode) {
                Text("SAIR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = formatTitle(track.title),
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatTitle(track.artist),
                color = Color(0xFFB3B3B3),
                fontSize = 19.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onPrev,
                shape = CircleShape,
                color = Color(0xFF1E1E22),
                modifier = Modifier.size(78.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = Color.White, modifier = Modifier.size(44.dp))
                }
            }
            Surface(
                onClick = onTogglePlay,
                shape = CircleShape,
                color = SpotifyGreen,
                modifier = Modifier.size(108.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(62.dp),
                    )
                }
            }
            Surface(
                onClick = onNext,
                shape = CircleShape,
                color = Color(0xFF1E1E22),
                modifier = Modifier.size(78.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Próxima", tint = Color.White, modifier = Modifier.size(44.dp))
                }
            }
        }

        Surface(
            onClick = onToggleFavorite,
            shape = RoundedCornerShape(18.dp),
            color = if (isFavorite) SpotifyGreen.copy(alpha = 0.22f) else Color(0xFF1E1E22),
            border = BorderStroke(1.dp, if (isFavorite) SpotifyGreen else Color(0xFF33333A)),
            modifier = Modifier.fillMaxWidth().height(58.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) SpotifyGreen else Color.White,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (isFavorite) "FAVORITA" else "FAVORITAR MÚSICA",
                    color = if (isFavorite) SpotifyGreen else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

@Composable
private fun AudioSpectrumVisualizer(
    isPlaying: Boolean,
    accentColor: Color,
    barCount: Int = 18,
) {
    val transition = rememberInfiniteTransition(label = "spectrum")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spectrum_phase",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(26.dp),
    ) {
        for (i in 0 until barCount) {
            val wave = if (isPlaying) {
                val v1 = kotlin.math.sin(phase.toDouble() + i * 0.55)
                val v2 = kotlin.math.sin(phase.toDouble() * 1.7 - i * 0.35)
                ((v1 * 0.55 + v2 * 0.45 + 1.0) * 0.5).toFloat().coerceIn(0.15f, 1f)
            } else {
                0.18f
            }
            val barH = (4f + wave * 20f).dp
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(barH)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor.copy(alpha = if (isPlaying) 0.45f + wave * 0.55f else 0.25f)),
            )
        }
    }
}
