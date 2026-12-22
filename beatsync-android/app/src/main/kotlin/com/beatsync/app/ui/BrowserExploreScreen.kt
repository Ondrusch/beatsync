package com.beatsync.app.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beatsync.app.ui.theme.BgBar
import com.beatsync.app.ui.theme.BgCard
import com.beatsync.app.ui.theme.BgCardAlt
import com.beatsync.app.ui.theme.BgMain
import com.beatsync.app.ui.theme.BorderSubtle
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextMuted
import com.beatsync.app.ui.theme.TextPrimary

private data class DetectedMediaLink(
    val url: String,
    val label: String,
    val source: String,
)

private fun detectImportableMediaUrl(rawUrl: String): DetectedMediaLink? {
    val u = rawUrl.trim()
    if (u.isEmpty()) return null
    val lower = u.lowercase()

    // Spotify Web
    if (lower.contains("open.spotify.com/")) {
        return when {
            lower.contains("/playlist/") -> DetectedMediaLink(u, "Carregar Playlist Spotify", "Spotify")
            lower.contains("/album/") -> DetectedMediaLink(u, "Carregar Álbum Spotify", "Spotify")
            lower.contains("/track/") -> DetectedMediaLink(u, "Carregar Música Spotify", "Spotify")
            lower.contains("/artist/") -> DetectedMediaLink(u, "Carregar Artista Spotify", "Spotify")
            else -> null
        }
    }

    // YouTube Music / YouTube
    if (lower.contains("music.youtube.com/") || lower.contains("youtube.com/") || lower.contains("youtu.be/")) {
        val isYtm = lower.contains("music.youtube.com/")
        val src = if (isYtm) "YT Music" else "YouTube"
        return when {
            lower.contains("list=") -> DetectedMediaLink(u, "Carregar Playlist $src", src)
            lower.contains("watch?v=") || lower.contains("youtu.be/") -> DetectedMediaLink(u, "Carregar Música $src", src)
            else -> null
        }
    }
    return null
}

private const val SPA_URL_OBSERVER_JS = """
(function(){
  if (window.__bsHooked) return;
  window.__bsHooked = true;
  var last = '';
  function notify(){
    try {
      var cur = location.href || '';
      if (cur && cur !== last) {
        last = cur;
        if (window.BeatSyncBridge) {
          window.BeatSyncBridge.onUrlChanged(cur, document.title || '');
        }
      }
    } catch(e){}
  }
  var origPush = history.pushState;
  history.pushState = function(){ var r = origPush.apply(this, arguments); notify(); return r; };
  var origReplace = history.replaceState;
  history.replaceState = function(){ var r = origReplace.apply(this, arguments); notify(); return r; };
  window.addEventListener('popstate', notify);
  setInterval(notify, 600);
  notify();
})();
"""

@Composable
fun BrowserExploreFullScreenDialog(
    initialSite: String = "ytm",
    onDismiss: () -> Unit,
    onImportUrl: (String) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false),
    ) {
        BrowserExploreScreen(
            initialSite = initialSite,
            onClose = onDismiss,
            onImportUrl = onImportUrl,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserExploreScreen(
    initialSite: String = "ytm",
    onClose: () -> Unit,
    onImportUrl: (String) -> Unit,
) {
    val startUrl = if (initialSite == "spotify") "https://open.spotify.com/" else "https://music.youtube.com/"
    var currentUrl by remember { mutableStateOf(startUrl) }
    var pageTitle by remember { mutableStateOf(if (initialSite == "spotify") "Spotify Web" else "YouTube Music") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val detected = remember(currentUrl) { detectImportableMediaUrl(currentUrl) }
    val isSpotifyActive = currentUrl.lowercase().contains("spotify.com")

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        containerColor = BgMain,
        topBar = {
            Column(modifier = Modifier.background(BgBar)) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = BgBar),
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar navegador", tint = TextPrimary)
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = pageTitle.ifBlank { "Explorar Músicas" },
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Navegação isolada · Downloads 100% anônimos",
                                color = TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { webViewRef?.goBack() },
                            enabled = canGoBack,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Voltar",
                                tint = if (canGoBack) TextPrimary else TextMuted.copy(alpha = 0.35f),
                            )
                        }
                        IconButton(
                            onClick = { webViewRef?.goForward() },
                            enabled = canGoForward,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Avançar",
                                tint = if (canGoForward) TextPrimary else TextMuted.copy(alpha = 0.35f),
                            )
                        }
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Recarregar", tint = TextPrimary)
                        }
                    },
                )

                // Barra de atalhos rápidos (YT Music / Spotify)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SiteSwitchChip(
                        label = "YT Music",
                        selected = !isSpotifyActive,
                        accent = Color(0xFFFF4E45),
                        modifier = Modifier.weight(1f),
                        onClick = { webViewRef?.loadUrl("https://music.youtube.com/") },
                    )
                    SiteSwitchChip(
                        label = "Spotify Web",
                        selected = isSpotifyActive,
                        accent = SpotifyGreen,
                        modifier = Modifier.weight(1f),
                        onClick = { webViewRef?.loadUrl("https://open.spotify.com/") },
                    )
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = SpotifyGreen,
                        trackColor = BgCardAlt,
                    )
                }
            }
        },
    ) { pad ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportMultipleWindows(false)
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)

                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onUrlChanged(url: String, title: String) {
                                    post {
                                        currentUrl = url
                                        if (title.isNotBlank()) pageTitle = title
                                        canGoBack = this@apply.canGoBack()
                                        canGoForward = this@apply.canGoForward()
                                    }
                                }
                            },
                            "BeatSyncBridge",
                        )

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val u = request?.url?.toString() ?: return false
                                val lower = u.lowercase()
                                // Impede o site de jogar o usuário para fora do BeatSync (app Spotify / Play Store)
                                if (lower.startsWith("intent://") ||
                                    lower.startsWith("spotify://") ||
                                    lower.startsWith("vnd.youtube://") ||
                                    lower.startsWith("market://")
                                ) {
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) currentUrl = url
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                                view?.evaluateJavascript(SPA_URL_OBSERVER_JS, null)
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) pageTitle = title
                            }
                        }

                        loadUrl(startUrl)
                    }
                },
            )

            // Botão flutuante verde quando uma playlist / álbum / música é detectada
            AnimatedVisibility(
                visible = detected != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            ) {
                detected?.let { link ->
                    Surface(
                        color = BgCard.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, SpotifyGreen),
                        shadowElevation = 10.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${link.source} detectado",
                                    color = SpotifyGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = pageTitle.ifBlank { link.url },
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = { onImportUrl(link.url) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SpotifyGreen,
                                    contentColor = Color.Black,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = link.label.replace("Carregar ", ""),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteSwitchChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = if (selected) accent.copy(alpha = 0.2f) else BgCardAlt,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else BorderSubtle),
        modifier = modifier.height(34.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = if (selected) accent else TextMuted,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        }
    }
}
