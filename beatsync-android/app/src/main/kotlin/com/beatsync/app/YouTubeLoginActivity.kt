package com.beatsync.app

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.beatsync.app.ui.theme.BeatSyncTheme
import com.beatsync.app.ui.theme.BgBar
import com.beatsync.app.ui.theme.SpotifyGreen
import com.beatsync.app.ui.theme.TextPrimary
import java.io.File

/**
 * WebView embutido para fazer login no YouTube Music dentro do próprio BeatSync
 * e exportar automaticamente os cookies no formato Netscape (cookies.txt) para o yt-dlp.
 */
class YouTubeLoginActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)

        setContent {
            BeatSyncTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = BgBar),
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(Icons.Default.Close, contentDescription = "Fechar", tint = TextPrimary)
                                }
                            },
                            title = {
                                Column {
                                    Text("Login YouTube Music", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text("Entre na conta e toque em Salvar", color = Color(0xFF9E9E9E), fontSize = 11.sp)
                                }
                            },
                            actions = {
                                Button(
                                    onClick = { exportCookiesAndFinish() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = SpotifyGreen,
                                        contentColor = Color.Black,
                                    ),
                                    modifier = Modifier.padding(end = 8.dp),
                                ) {
                                    Text("Salvar Cookies", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            },
                        )
                    },
                ) { pad ->
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pad),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = WebViewClient()
                                webChromeClient = WebChromeClient()
                                loadUrl("https://music.youtube.com/")
                            }
                        },
                    )
                }
            }
        }
    }

    private fun exportCookiesAndFinish() {
        val cm = CookieManager.getInstance()
        cm.flush()

        val domains = listOf(
            "https://music.youtube.com" to ".youtube.com",
            "https://www.youtube.com" to ".youtube.com",
            "https://youtube.com" to ".youtube.com",
            "https://accounts.google.com" to ".google.com",
            "https://google.com" to ".google.com",
        )

        val seen = LinkedHashMap<Pair<String, String>, String>()
        for ((url, netscapeDomain) in domains) {
            val raw = cm.getCookie(url) ?: continue
            for (part in raw.split(';')) {
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                if (name.isNotEmpty()) {
                    seen[netscapeDomain to name] = value
                }
            }
        }

        if (seen.isEmpty()) {
            Toast.makeText(this, "Nenhum cookie encontrado. Faça login primeiro.", Toast.LENGTH_LONG).show()
            return
        }

        val sb = StringBuilder()
        sb.appendLine("# Netscape HTTP Cookie File")
        sb.appendLine("# Exported automatically by BeatSync Android")
        val expiry = (System.currentTimeMillis() / 1000L) + 31_536_000L
        for ((key, value) in seen) {
            val (domain, name) = key
            // domain  includeSubdomains  path  secure  expiration  name  value
            sb.append(domain).append('\t')
                .append("TRUE").append('\t')
                .append("/").append('\t')
                .append("TRUE").append('\t')
                .append(expiry).append('\t')
                .append(name).append('\t')
                .append(value).append('\n')
        }

        val outFile = File(filesDir, "cookies.txt")
        outFile.writeText(sb.toString(), Charsets.UTF_8)

        val resultIntent = intent.putExtra(EXTRA_COOKIE_PATH, outFile.absolutePath)
        setResult(Activity.RESULT_OK, resultIntent)
        Toast.makeText(this, "✓ ${seen.size} cookies salvos com sucesso!", Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object {
        const val EXTRA_COOKIE_PATH = "cookie_path"
    }
}
