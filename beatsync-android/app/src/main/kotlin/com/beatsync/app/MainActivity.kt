package com.beatsync.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.beatsync.app.ui.BeatSyncRoot
import com.beatsync.app.ui.BeatSyncViewModel
import com.beatsync.app.ui.theme.BeatSyncTheme

class MainActivity : ComponentActivity() {

    private val viewModel: BeatSyncViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            BeatSyncTheme(themeMode = uiState.settings.themeMode) {
                BeatSyncRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!shared.isNullOrBlank()) {
                viewModel.onIncomingSharedText(shared)
            }
        }
    }
}
