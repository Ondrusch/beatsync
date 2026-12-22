package com.beatsync.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.beatsync.app.R
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.ErrorRed
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary
import com.beatsync.app.ui.theme.WarnGold

@Composable
fun OnboardingScreen(
    engineReady: Boolean,
    engineError: String?,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var step by remember { mutableIntStateOf(0) }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    val hasNotificationPerm = remember(permRefreshTick) { checkNotificationPermission(context) }
    val hasAudioPerm = remember(permRefreshTick) { checkAudioPermission(context) }
    val hasBatteryOptIgnored = remember(permRefreshTick) { checkBatteryIgnored(context) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permRefreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permRefreshTick++ }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permRefreshTick++ }

    val targetAccent by animateColorAsState(
        targetValue = when (step) {
            0 -> SpotifyGreen
            1 -> Color(0xFF0EA5E9)
            2 -> Color(0xFF8B5CF6)
            else -> SpotifyGreen
        },
        animationSpec = tween(450),
        label = "onboard_accent",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgMain)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        targetAccent.copy(alpha = 0.24f),
                        BgMain.copy(alpha = 0.94f),
                        BgMain,
                    ),
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Topo limpo: indicadores animados + Pular
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0..3) {
                        val w by animateDpAsState(
                            targetValue = if (step == i) 28.dp else 8.dp,
                            animationSpec = tween(260),
                            label = "dot_w_$i",
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(w)
                                .clip(CircleShape)
                                .background(
                                    if (step == i) targetAccent
                                    else if (step > i) targetAccent.copy(alpha = 0.5f)
                                    else BorderSubtle
                                )
                        )
                    }
                }
                if (step < 3) {
                    TextButton(onClick = { step = 3 }) {
                        Text("Pular", color = TextMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                } else {
                    Spacer(Modifier.height(36.dp))
                }
            }

            // Conteúdo central minimalista e espaçado
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(300)) { it / 4 * dir } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 4 * dir } + fadeOut(tween(180)))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "onboarding_slide",
            ) { currentStep ->
                when (currentStep) {
                    0 -> HeroWelcomeSlide()
                    1 -> StreamAndOfflineSlide()
                    2 -> NativeEngineSlide(engineReady = engineReady, engineError = engineError)
                    else -> PermissionsSlide(
                        hasNotificationPerm = hasNotificationPerm,
                        hasAudioPerm = hasAudioPerm,
                        hasBatteryOptIgnored = hasBatteryOptIgnored,
                        onRequestNotification = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onRequestAudio = {
                            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Manifest.permission.READ_MEDIA_AUDIO
                            } else {
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            }
                            audioLauncher.launch(perm)
                        },
                        onOpenBatterySettings = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        },
                    )
                }
            }

            // Rodapé com ação principal limpa
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    Surface(
                        onClick = { step-- },
                        color = BgCard,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.size(52.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar",
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
                Button(
                    onClick = { if (step < 3) step++ else onFinish() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpotifyGreen,
                        contentColor = Color.Black,
                    ),
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) {
                    Text(
                        text = when (step) {
                            0 -> "Começar"
                            1 -> "Continuar"
                            2 -> "Configurar Permissões"
                            else -> "Entrar no BeatSync"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroEmblem(
    accent: Color,
    content: @Composable () -> Unit,
) {
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(156.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.08f))
        )
        Box(
            modifier = Modifier
                .size(118.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f))
        )
        content()
    }
}

@Composable
private fun HeroWelcomeSlide() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HeroEmblem(accent = SpotifyGreen) {
            Image(
                painter = painterResource(id = R.drawable.ic_beatsync_logo),
                contentDescription = "BeatSync",
                modifier = Modifier
                    .size(86.dp)
                    .clip(RoundedCornerShape(24.dp)),
            )
        }
        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Beat", color = SpotifyGreen, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
            Text("Sync", color = TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Ouça em streaming, baixe suas playlists e leve tudo offline para qualquer lugar.",
            color = TextMuted,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(26.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniHighlightPill(Icons.Default.PlayCircle, "Streaming")
            MiniHighlightPill(Icons.Default.Download, "Offline")
            MiniHighlightPill(Icons.Default.WifiTethering, "Wi-Fi Direct")
        }
    }
}

@Composable
private fun MiniHighlightPill(icon: ImageVector, label: String) {
    Surface(
        color = BgCard,
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, BorderSubtle),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
            Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StreamAndOfflineSlide() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HeroEmblem(accent = Color(0xFF0EA5E9)) {
            Surface(
                color = Color(0xFF0EA5E9).copy(alpha = 0.22f),
                shape = CircleShape,
                modifier = Modifier.size(84.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Headphones, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(42.dp))
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        Text(
            "Um player completo,\ndo jeito que você gosta",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            lineHeight = 30.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Explore Spotify e YouTube Music na mesma tela, ouça sem baixar com Rádio Automática, use o Modo Carro ou envie para o PC via Wi-Fi.",
            color = TextMuted,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniHighlightPill(Icons.Default.AutoAwesome, "Rádio Auto")
            MiniHighlightPill(Icons.Default.DirectionsCar, "Modo Carro")
        }
    }
}

@Composable
private fun NativeEngineSlide(engineReady: Boolean, engineError: String?) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HeroEmblem(accent = Color(0xFF8B5CF6)) {
            Surface(
                color = Color(0xFF8B5CF6).copy(alpha = 0.22f),
                shape = CircleShape,
                modifier = Modifier.size(84.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Bolt, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(44.dp))
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        Text(
            "Motor Turbo 100% Nativo",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Tudo roda direto no seu aparelho, sem servidores intermediários. No primeiro acesso o sistema prepara os binários automaticamente em poucos segundos.",
            color = TextMuted,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Spacer(Modifier.height(26.dp))
        Surface(
            color = BgCard,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                1.dp,
                when {
                    engineError != null -> ErrorRed
                    engineReady -> SpotifyGreen.copy(alpha = 0.7f)
                    else -> WarnGold.copy(alpha = 0.7f)
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    engineError != null -> Icon(Icons.Default.Shield, null, tint = ErrorRed, modifier = Modifier.size(24.dp))
                    engineReady -> Icon(Icons.Default.CheckCircle, null, tint = SpotifyGreen, modifier = Modifier.size(24.dp))
                    else -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp, color = WarnGold)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            engineError != null -> "Atenção na inicialização"
                            engineReady -> "Motor BeatSync pronto!"
                            else -> "Preparando motor pela 1ª vez..."
                        },
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                    Text(
                        text = engineError ?: if (engineReady) {
                            "Downloads paralelos, FFmpeg e streaming ativos."
                        } else {
                            "Pode continuar normalmente — finaliza em segundo plano."
                        },
                        color = TextMuted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionsSlide(
    hasNotificationPerm: Boolean,
    hasAudioPerm: Boolean,
    hasBatteryOptIgnored: Boolean,
    onRequestNotification: () -> Unit,
    onRequestAudio: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "Check de Permissões",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Autorize para que o player e os downloads funcionem com a tela desligada.",
            color = TextMuted,
            fontSize = 13.5.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Spacer(Modifier.height(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CleanPermissionRow(
                icon = Icons.Default.Notifications,
                title = "Notificações e Player",
                subtitle = "Controles na tela de bloqueio e progresso",
                granted = hasNotificationPerm,
                onAction = onRequestNotification,
            )
            CleanPermissionRow(
                icon = Icons.Default.LibraryMusic,
                title = "Biblioteca de Músicas",
                subtitle = "Ler e salvar suas faixas offline no aparelho",
                granted = hasAudioPerm,
                onAction = onRequestAudio,
            )
            CleanPermissionRow(
                icon = Icons.Default.BatteryChargingFull,
                title = "Segundo Plano (Opcional)",
                subtitle = "Evita pausar downloads com a tela apagada",
                granted = hasBatteryOptIgnored,
                onAction = onOpenBatterySettings,
            )
        }
    }
}

@Composable
private fun CleanPermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onAction: () -> Unit,
) {
    Surface(
        color = BgCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (granted) SpotifyGreen.copy(alpha = 0.55f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = if (granted) SpotifyGreen.copy(alpha = 0.18f) else BgCardAlt,
                shape = CircleShape,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (granted) Icons.Default.Check else icon,
                        contentDescription = null,
                        tint = if (granted) SpotifyGreen else TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                Text(subtitle, color = TextMuted, fontSize = 11.5.sp, lineHeight = 15.sp)
            }
            if (!granted) {
                OutlinedButton(
                    onClick = onAction,
                    border = BorderStroke(1.dp, SpotifyGreen),
                    shape = RoundedCornerShape(99.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("Permitir", color = SpotifyGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private data class CoachStep(
    val tabIndex: Int,
    val badge: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
)

private val COACH_TOUR_STEPS = listOf(
    CoachStep(
        tabIndex = 0,
        badge = "1 DE 5 · EXPLORAR",
        title = "Descubra e ouça sem baixar",
        description = "Alterne entre YouTube Music e Spotify, abra playlists oficiais e toque qualquer faixa em streaming com pré-carregamento instantâneo.",
        icon = Icons.Default.Search,
    ),
    CoachStep(
        tabIndex = 1,
        badge = "2 DE 5 · DOWNLOAD",
        title = "Baixe playlists em velocidade turbo",
        description = "Cole links do Spotify ou YouTube Music (ou envie direto do Explorar) para baixar em MP3, M4A ou FLAC com capa, letras e modo Pioneer.",
        icon = Icons.Default.Download,
    ),
    CoachStep(
        tabIndex = 2,
        badge = "3 DE 5 · OFFLINE",
        title = "Sua Biblioteca + Wi-Fi Direct",
        description = "Acesse suas pastas com capa, Favoritas, Mais Tocadas, exporte para Pendrive OTG e use o ícone de Wi-Fi no topo para trocar músicas com o PC sem cabo.",
        icon = Icons.Default.LibraryMusic,
    ),
    CoachStep(
        tabIndex = 3,
        badge = "4 DE 5 · SYNC",
        title = "Playlists sempre atualizadas",
        description = "Salve suas playlists favoritas aqui. Com 1 toque o BeatSync baixa apenas as músicas novas adicionadas, sem duplicar o que você já tem.",
        icon = Icons.Default.Sync,
    ),
    CoachStep(
        tabIndex = 0,
        badge = "5 DE 5 · DICA PRO",
        title = "Player Inteligente, Rádio & Modo Carro",
        description = "Toque no Mini Player para abrir a tela cheia com Cores Dinâmicas, Equalizador, Letras, Modo Carro, Rádio Automática e botão de Salvar Offline.",
        icon = Icons.Default.AutoAwesome,
    ),
)

/**
 * Guia interativo de primeiro acesso (Coach Marks) que percorre as principais abas do BeatSync.
 */
@Composable
fun FirstAccessCoachTourOverlay(
    onSwitchTab: (Int) -> Unit,
    onFinish: () -> Unit,
) {
    var stepIdx by remember { mutableIntStateOf(0) }
    val step = COACH_TOUR_STEPS[stepIdx]

    LaunchedEffect(stepIdx) {
        onSwitchTab(step.tabIndex)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
            )
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 78.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            color = BgCard,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, SpotifyGreen.copy(alpha = 0.75f)),
            shadowElevation = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        color = SpotifyGreen.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(99.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(step.icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(14.dp))
                            Text(step.badge, color = SpotifyGreen, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    TextButton(
                        onClick = onFinish,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Pular guia", color = TextMuted, fontSize = 12.sp)
                    }
                }

                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                    label = "coach_step_text",
                ) { current ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            current.title,
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            current.description,
                            color = TextMuted,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }

                // Indicadores de passo + botões Anterior / Próximo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        COACH_TOUR_STEPS.indices.forEach { i ->
                            Box(
                                modifier = Modifier
                                    .height(5.dp)
                                    .width(if (i == stepIdx) 20.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(if (i == stepIdx) SpotifyGreen else BorderSubtle)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (stepIdx > 0) {
                            OutlinedButton(
                                onClick = { stepIdx-- },
                                border = BorderStroke(1.dp, BorderSubtle),
                                shape = RoundedCornerShape(99.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp),
                            ) {
                                Text("Anterior", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = {
                                if (stepIdx < COACH_TOUR_STEPS.lastIndex) {
                                    stepIdx++
                                } else {
                                    onSwitchTab(0)
                                    onFinish()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                            shape = RoundedCornerShape(99.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(
                                if (stepIdx < COACH_TOUR_STEPS.lastIndex) "Próximo" else "Entendi!",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun checkNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun checkAudioPermission(context: Context): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.WRITE_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
}

private fun checkBatteryIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}
