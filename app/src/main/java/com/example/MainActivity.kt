package com.example

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.game.CafeGameViewModel
import com.example.game.ConnectionMode
import com.example.ui.screens.CafeGameScreen
import com.example.ui.theme.AwraqAlMaqhaTheme

class MainActivity : ComponentActivity() {

    private val gameViewModel: CafeGameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        handleInviteIntent(intent)

        setContent {
            val state by gameViewModel.uiState.collectAsStateWithLifecycle()

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                AwraqAlMaqhaTheme(darkTheme = state.settings.darkTheme) {
                    CafeGameScreen(
                        state = state,
                        onFlipCard = gameViewModel::flipSeatCard,
                        onRedrawCard = gameViewModel::redrawSeatCard,
                        onRevealShowdown = gameViewModel::revealShowdown,
                        onNextRound = gameViewModel::startNextRound,
                        onRestartGame = gameViewModel::restartCurrentGame,
                        onToggleTheme = gameViewModel::toggleTheme,
                        onToggleMute = gameViewModel::toggleMute,
                        onSaveSettings = gameViewModel::applySettingsAndRestart,
                        onSwitchConnectionMode = gameViewModel::switchConnectionMode,
                        onFallbackOffline = gameViewModel::fallbackToOffline,
                        onDismissError = gameViewModel::dismissError,
                        onUpdatePlayerName = gameViewModel::updatePlayerName,
                        onHostLan = { gameViewModel.hostLanRoom() },
                        onJoinLanManual = gameViewModel::joinLanRoom,
                        onJoinLanDiscovered = gameViewModel::joinDiscoveredLanRoom,
                        onCreateOnline = gameViewModel::createOnlineRoom,
                        onJoinOnline = gameViewModel::joinOnlineRoom,
                        onStartOnline = gameViewModel::startOnlineMatch,
                        onLeaveOnline = gameViewModel::leaveOnlineRoom,
                        onRetryOnline = gameViewModel::retryOnlineConnection,
                        onAuthError = gameViewModel::reportError
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInviteIntent(intent)
    }

    private fun handleInviteIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "awraq" && uri.host == "room") {
            val roomCode = uri.lastPathSegment?.trim()?.uppercase().orEmpty()
            if (roomCode.length in 4..10) {
                gameViewModel.switchConnectionMode(ConnectionMode.ONLINE)
                gameViewModel.joinOnlineRoom(roomCode)
            }
        }
    }
}
