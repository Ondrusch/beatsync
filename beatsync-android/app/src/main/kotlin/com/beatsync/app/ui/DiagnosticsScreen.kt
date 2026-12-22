package com.beatsync.app.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beatsync.app.data.BeatSyncLogger
import com.beatsync.app.data.LogEntry
import com.beatsync.app.data.LogTag
import com.beatsync.app.ui.theme.BgBar
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.ErrorRed
import com.beatsync.app.ui.theme.HeroStart
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary
import com.beatsync.app.ui.theme.WarnGold
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsFullScreenDialog(
    viewModel: BeatSyncViewModel,
    state: BeatSyncUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val logs by viewModel.diagnosticLogs.collectAsState()

    var showEnvCard by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf("Todos") }
    var searchQuery by remember { mutableStateOf("") }
    var autoScroll by remember { mutableStateOf(true) }
    var copiedFeedback by remember { mutableStateOf(false) }

    val envReport = remember(state.settings, logs.size) {
        BeatSyncLogger.buildEnvironmentReport(context, state.settings)
    }

    val filteredLogs = remember(logs, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        logs.filter { entry ->
            val catOk = when (selectedCategory) {
                "Tempos" -> entry.tag == LogTag.SUMMARY
                "Busca/Spotify" -> entry.tag in setOf(LogTag.SEARCH, LogTag.SPOTIFY)
                "YTDL/CDN" -> entry.tag in setOf(LogTag.YTDL, LogTag.CDN)
                "FFmpeg" -> entry.tag in setOf(LogTag.FFMPEG, LogTag.STORAGE, LogTag.FALLBACK)
                "Erros" -> entry.tag == LogTag.ERROR
                else -> true
            }
            val textOk = q.isEmpty() ||
                entry.message.lowercase(Locale.ROOT).contains(q) ||
                entry.tag.label.lowercase(Locale.ROOT).contains(q)
            catOk && textOk
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(filteredLogs.size, autoScroll) {
        if (autoScroll && filteredLogs.isNotEmpty()) {
            listState.animateScrollToItem(filteredLogs.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            containerColor = BgMain,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = BgBar),
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar", tint = TextPrimary)
                        }
                    },
                    title = {
                        Column {
                            Text("Logs & Diagnóstico", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("${filteredLogs.size} de ${logs.size} evento(s) registrados", color = TextMuted, fontSize = 11.sp)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            val full = BeatSyncLogger.exportFullText(context, state.settings, filteredLogs)
                            clipboard.setText(AnnotatedString(full))
                            copiedFeedback = true
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copiar tudo", tint = SpotifyGreen)
                        }
                        IconButton(onClick = {
                            val full = BeatSyncLogger.exportFullText(context, state.settings, filteredLogs)
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "BeatSync Android — Relatório de Diagnóstico")
                                putExtra(Intent.EXTRA_TEXT, full)
                            }
                            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Compartilhar Logs")) }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Compartilhar", tint = TextPrimary)
                        }
                        IconButton(onClick = { viewModel.clearDiagnosticLogs() }) {
                            Icon(Icons.Default.Delete, contentDescription = "Limpar", tint = ErrorRed)
                        }
                    },
                )
            },
        ) { pad ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(pad)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Card de Ferramentas & Ambiente (expansível) + Botão de Benchmark
                Card(
                    colors = CardDefaults.cardColors(containerColor = BgCard),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showEnvCard = !showEnvCard },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Raio-X das Ferramentas & Aparelho",
                                color = SpotifyGreen,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                            Icon(
                                if (showEnvCard) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = TextMuted,
                            )
                        }

                        if (showEnvCard) {
                            Text(
                                text = envReport,
                                color = TextPrimary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(BgBar)
                                    .padding(8.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { viewModel.runDiagnosticBenchmark() },
                                enabled = !state.isRunningBenchmark,
                                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                if (state.isRunningBenchmark) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Color.Black)
                                } else {
                                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(17.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (state.isRunningBenchmark) "Testando..." else "Testar Benchmark (1 música)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val full = BeatSyncLogger.exportFullText(context, state.settings, filteredLogs)
                                    clipboard.setText(AnnotatedString(full))
                                    copiedFeedback = true
                                },
                                border = BorderStroke(1.dp, SpotifyGreen),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (copiedFeedback) "Copiado ✓" else "Copiar Relatório", color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Filtros por categoria + Auto-scroll
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("Todos", "Tempos", "Busca/Spotify", "YTDL/CDN", "FFmpeg", "Erros").forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SpotifyGreen,
                                selectedLabelColor = Color.Black,
                            ),
                        )
                    }
                }

                // Busca nos logs + Switch Auto-scroll
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Filtrar texto nos logs...", fontSize = 12.sp, color = TextMuted) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Limpar", tint = TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SpotifyGreen,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                        modifier = Modifier.weight(1f),
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ao vivo", color = TextMuted, fontSize = 10.sp)
                        Switch(
                            checked = autoScroll,
                            onCheckedChange = { autoScroll = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = SpotifyGreen, checkedThumbColor = Color.White),
                        )
                    }
                }

                // Lista cronometrada de logs
                Card(
                    colors = CardDefaults.cardColors(containerColor = BgBar),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (filteredLogs.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Nenhum log nesta categoria ainda.\nFaça uma busca/download ou toque em 'Testar Benchmark'.",
                                color = TextMuted,
                                fontSize = 12.sp,
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filteredLogs, key = { it.id }) { entry ->
                                DiagnosticLogRow(entry)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLogRow(entry: LogEntry) {
    val tagColor = when (entry.tag) {
        LogTag.SUMMARY -> SpotifyGreen
        LogTag.ERROR -> ErrorRed
        LogTag.FFMPEG, LogTag.FALLBACK -> WarnGold
        LogTag.YTDL, LogTag.CDN -> Color(0xFF38BDF8)
        LogTag.SPOTIFY, LogTag.SEARCH -> Color(0xFFA78BFA)
        LogTag.STORAGE, LogTag.SYS -> TextMuted
    }
    val isSummary = entry.tag == LogTag.SUMMARY
    val isError = entry.tag == LogTag.ERROR

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    isSummary -> HeroStart
                    isError -> ErrorRed.copy(alpha = 0.14f)
                    else -> BgCard.copy(alpha = 0.55f)
                }
            )
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = entry.time,
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = entry.tag.label,
                color = tagColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        Text(
            text = entry.message,
            color = if (isError) ErrorRed else if (isSummary) SpotifyGreen else TextPrimary,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = if (isSummary) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = FontFamily.Monospace,
        )
    }
}
