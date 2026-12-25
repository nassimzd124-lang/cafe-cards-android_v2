package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.CafeUiState
import com.example.game.ConnectionMode
import com.example.game.ControlPolicy
import com.example.game.DiscoveredLanRoom
import com.example.game.GameSettings
import com.example.game.RoundPhase
import com.example.ui.components.SeatCardPanel
import com.example.ui.sheets.ConnectionModeSheet
import com.example.ui.sheets.ScoreboardBottomSheet
import com.example.ui.sheets.SettingsBottomSheet
import com.example.ui.theme.LocalCafeColors

@Composable
fun CafeGameScreen(
    state: CafeUiState,
    onFlipCard: (Int) -> Unit,
    onRedrawCard: (Int) -> Unit,
    onRevealShowdown: () -> Unit,
    onNextRound: () -> Unit,
    onRestartGame: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleMute: () -> Unit,
    onSaveSettings: (GameSettings) -> Unit,
    onSwitchConnectionMode: (ConnectionMode) -> Unit,
    onFallbackOffline: () -> Unit,
    onDismissError: () -> Unit,
    onUpdatePlayerName: (String) -> Unit,
    onHostLan: () -> Unit,
    onJoinLanManual: (String) -> Unit,
    onJoinLanDiscovered: (DiscoveredLanRoom) -> Unit,
    onCreateOnline: () -> Unit,
    onJoinOnline: (String) -> Unit,
    onStartOnline: () -> Unit,
    onLeaveOnline: () -> Unit,
    onRetryOnline: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cafe = LocalCafeColors.current

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showScoreSheet by remember { mutableStateOf(false) }
    var showConnectionSheet by remember { mutableStateOf(false) }

    val ambientBrush = Brush.radialGradient(
        colors = listOf(cafe.backgroundGlow, MaterialTheme.colorScheme.background),
        radius = 1200f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ambientBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Scrollable upper content (header + action bar + stats + banner + card grid)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 820.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Header Bar
                TopHeaderBar(
                    state = state,
                    onModeBadgeClick = { showConnectionSheet = true },
                    onToggleTheme = onToggleTheme,
                    onToggleMute = onToggleMute
                )

                // 2. Action Row: إعدادات | النتيجة | إعادة
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TopPillActionButton(
                        label = "إعدادات",
                        onClick = { showSettingsSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("top_settings_button")
                    )
                    TopPillActionButton(
                        label = "النتيجة",
                        onClick = { showScoreSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("top_score_button")
                    )
                    TopPillActionButton(
                        label = "إعادة",
                        onClick = onRestartGame,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("top_restart_button")
                    )
                }

                // 3. Stats Strip: الجولة | المحجوز | النظام
                val roundsText = when {
                    state.settings.totalRounds == 0 -> "${state.roundNumber}/∞"
                    state.roundNumber > state.settings.totalRounds -> "حسم • ${state.roundNumber}"
                    else -> "${state.roundNumber}/${state.settings.totalRounds}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "الجولة",
                        value = roundsText,
                        compactValue = state.settings.totalRounds > 0 && state.roundNumber > state.settings.totalRounds,
                        modifier = Modifier.weight(0.95f)
                    )
                    StatTile(
                        label = "المحجوز",
                        value = state.potCount.toString(),
                        highlight = state.potCount > 0,
                        modifier = Modifier.weight(0.95f)
                    )
                    StatTile(
                        label = "النظام",
                        value = "1 مهيمن • 1vs1=2",
                        compactValue = true,
                        modifier = Modifier.weight(1.35f)
                    )
                }

                // 4. Instruction / Showdown Result Banner
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (state.phase == RoundPhase.REVEALED || state.phase == RoundPhase.FINISHED) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (state.phase == RoundPhase.REVEALED) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else cafe.cardBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.phase == RoundPhase.REVEALED) MaterialTheme.colorScheme.primary
                                    else cafe.statusGreen
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.bannerMessage,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 4b. Quick Online Lobby Action Strip (visible while waiting for friends)
                AnimatedVisibility(
                    visible = state.connectionMode == ConnectionMode.ONLINE &&
                        state.phase == RoundPhase.WAITING &&
                        state.onlineRoom.code.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.onlineRoom.hostUid == state.currentUserId) {
                            Button(
                                onClick = onStartOnline,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(48.dp)
                                    .testTag("lobby_inline_start_button")
                            ) {
                                Text(
                                    text = "ابدأ المواجهة (${state.onlineRoom.memberUids.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showConnectionSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("lobby_inline_invite_button")
                        ) {
                            Text(
                                text = "رمز: ${state.onlineRoom.code}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // 5. Graceful error / disconnect banner with Retry & one-tap Offline fallback
                AnimatedVisibility(
                    visible = state.errorBanner != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    val msg = state.errorBanner.orEmpty()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.connectionMode == ConnectionMode.ONLINE &&
                                state.onlineRoom.code.isNotBlank() &&
                                !state.onlineRoom.isConnected
                            ) {
                                OutlinedButton(
                                    onClick = onRetryOnline,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("إعادة", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (state.connectionMode != ConnectionMode.OFFLINE) {
                                OutlinedButton(
                                    onClick = onFallbackOffline,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("أوفلاين", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            IconButton(onClick = onDismissError) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "إغلاق التنبيه",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 6. Adaptive 3D Card Grid
                val isMultiplayer = state.connectionMode != ConnectionMode.OFFLINE
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = when {
                        maxWidth >= 700.dp && state.seats.size >= 4 -> 4
                        maxWidth >= 600.dp && state.seats.size == 3 -> 3
                        else -> 2
                    }
                    val rows = state.seats.chunked(columns)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        rows.forEach { rowSeats ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowSeats.forEach { seat ->
                                    SeatCardPanel(
                                        seat = seat,
                                        flipDurationMs = state.settings.flipDurationMs,
                                        isMultiplayer = isMultiplayer,
                                        canInteract = state.phase == RoundPhase.PLAYING,
                                        onFlipClick = { onFlipCard(seat.slot) },
                                        onRedrawClick = { onRedrawCard(seat.slot) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rowSeats.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }

            // Sticky Bottom Bar (Showdown Reveal + Next Round)
            BottomShowdownBar(
                state = state,
                onRevealShowdown = onRevealShowdown,
                onNextRound = onNextRound
            )
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            currentSettings = state.settings,
            onDismiss = { showSettingsSheet = false },
            onSaveAndRestart = { newSettings ->
                showSettingsSheet = false
                onSaveSettings(newSettings)
            }
        )
    }

    if (showScoreSheet) {
        ScoreboardBottomSheet(
            state = state,
            onDismiss = { showScoreSheet = false }
        )
    }

    if (showConnectionSheet) {
        ConnectionModeSheet(
            state = state,
            onDismiss = { showConnectionSheet = false },
            onSwitchMode = onSwitchConnectionMode,
            onUpdatePlayerName = onUpdatePlayerName,
            onHostLan = onHostLan,
            onJoinLanManual = onJoinLanManual,
            onJoinLanDiscovered = onJoinLanDiscovered,
            onCreateOnline = onCreateOnline,
            onJoinOnline = onJoinOnline,
            onStartOnline = onStartOnline,
            onLeaveOnline = onLeaveOnline,
            onAuthError = onAuthError
        )
    }
}

@Composable
private fun TopHeaderBar(
    state: CafeUiState,
    onModeBadgeClick: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleMute: () -> Unit
) {
    val cafe = LocalCafeColors.current
    val modeIcon = when (state.connectionMode) {
        ConnectionMode.OFFLINE -> Icons.Rounded.WifiOff
        ConnectionMode.LAN -> Icons.Rounded.Wifi
        ConnectionMode.ONLINE -> Icons.Rounded.Public
    }
    val modeColor = when (state.connectionMode) {
        ConnectionMode.OFFLINE -> cafe.statusGreen
        ConnectionMode.LAN -> if (state.lanRoom.isConnected) cafe.statusGreen else cafe.statusAmber
        ConnectionMode.ONLINE -> if (state.onlineRoom.isConnected && state.onlineRoom.code.isNotBlank()) cafe.statusBlue else cafe.statusAmber
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Brand emblem + Title + Interactive Connection Mode Indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onModeBadgeClick)
                .padding(vertical = 4.dp)
                .testTag("connection_mode_badge")
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_custom_logo),
                    contentDescription = "شعار أوراق المقهى",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column {
                Text(
                    text = "أوراق المقهى",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = null,
                        tint = modeColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = state.statusPillText,
                        style = MaterialTheme.typography.labelMedium,
                        color = modeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Theme & Sound circular icon buttons (full 48.dp touch target)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, cafe.cardBorder)
            ) {
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("header_sound_toggle")
                ) {
                    Icon(
                        imageVector = if (state.settings.soundVolume <= 0.01f) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = if (state.settings.soundVolume <= 0.01f) "تشغيل الصوت" else "كتم الصوت",
                        tint = if (state.settings.soundVolume <= 0.01f) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else cafe.statusGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, cafe.cardBorder)
            ) {
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.testTag("header_theme_toggle")
                ) {
                    Icon(
                        imageVector = if (state.settings.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "تبديل المظهر",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TopPillActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, cafe.cardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    highlight: Boolean = false,
    compactValue: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    Surface(
        modifier = modifier.height(66.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlight) MaterialTheme.colorScheme.primary else cafe.cardBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = if (compactValue) {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                },
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BottomShowdownBar(
    state: CafeUiState,
    onRevealShowdown: () -> Unit,
    onNextRound: () -> Unit
) {
    val cafe = LocalCafeColors.current
    val isPlaying = state.phase == RoundPhase.PLAYING
    val canNext = state.phase == RoundPhase.REVEALED || state.phase == RoundPhase.FINISHED
    val votePolicy = state.connectionMode != ConnectionMode.OFFLINE && state.settings.controlPolicy == ControlPolicy.VOTE
    val revealLabel = if (votePolicy && state.onlineRoom.revealVotes.isNotEmpty()) {
        "كشف (${state.onlineRoom.revealVotes.size})"
    } else "كشف المواجهة"
    val nextLabel = when {
        state.phase == RoundPhase.FINISHED -> "مباراة جديدة"
        votePolicy && state.onlineRoom.nextVotes.isNotEmpty() -> "التالية (${state.onlineRoom.nextVotes.size})"
        else -> "الجولة التالية"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, cafe.cardBorder),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRevealShowdown,
                enabled = isPlaying,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier
                    .weight(1.15f)
                    .height(54.dp)
                    .testTag("reveal_showdown_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = revealLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = onNextRound,
                enabled = canNext,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (canNext) MaterialTheme.colorScheme.primary else cafe.cardBorder
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (canNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier
                    .weight(0.95f)
                    .height(54.dp)
                    .testTag("next_round_button")
            ) {
                Text(
                    text = nextLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            }
        }
    }
}
