package com.example.ui.sheets

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.data.firebase.onGoogleSignInClicked
import com.example.data.firebase.signOutGoogle
import com.example.game.CafeUiState
import com.example.game.ConnectionMode
import com.example.game.DiscoveredLanRoom
import com.example.game.RoundPhase
import com.example.ui.theme.LocalCafeColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionModeSheet(
    state: CafeUiState,
    onDismiss: () -> Unit,
    onSwitchMode: (ConnectionMode) -> Unit,
    onUpdatePlayerName: (String) -> Unit,
    onHostLan: () -> Unit,
    onJoinLanManual: (String) -> Unit,
    onJoinLanDiscovered: (DiscoveredLanRoom) -> Unit,
    onCreateOnline: () -> Unit,
    onJoinOnline: (String) -> Unit,
    onStartOnline: () -> Unit,
    onLeaveOnline: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cafe = LocalCafeColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var nameInput by remember(state.playerName) { mutableStateOf(state.playerName) }
    var lanAddressInput by remember { mutableStateOf("") }
    var onlineCodeInput by remember { mutableStateOf("") }
    var isSigningIn by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "أوضاع الاتصال واللعب الجماعي",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            // 3 Switchable Connection Mode Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeSwitchTab(
                    label = "أوفلاين",
                    icon = Icons.Rounded.WifiOff,
                    selected = state.connectionMode == ConnectionMode.OFFLINE,
                    onClick = { onSwitchMode(ConnectionMode.OFFLINE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("conn_mode_offline")
                )
                ModeSwitchTab(
                    label = "Wi-Fi محلي",
                    icon = Icons.Rounded.Wifi,
                    selected = state.connectionMode == ConnectionMode.LAN,
                    onClick = { onSwitchMode(ConnectionMode.LAN) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("conn_mode_lan")
                )
                ModeSwitchTab(
                    label = "أونلاين",
                    icon = Icons.Rounded.Public,
                    selected = state.connectionMode == ConnectionMode.ONLINE,
                    onClick = { onSwitchMode(ConnectionMode.ONLINE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("conn_mode_online")
                )
            }

            // Content per active mode
            when (state.connectionMode) {
                ConnectionMode.OFFLINE -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, cafe.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "محلي بدون إنترنت (جهاز واحد)",
                                style = MaterialTheme.typography.titleMedium,
                                color = cafe.statusGreen
                            )
                            Text(
                                text = "تعمل اللعبة محلياً بالكامل بدون أي اتصال بالشبكة. يتم حفظ إعدادات الطاولة وسجل المباريات على هذا الجهاز فقط.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text("متابعة اللعب المحلي", style = MaterialTheme.typography.titleSmall)
                    }
                }

                ConnectionMode.LAN -> {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                            onUpdatePlayerName(it)
                        },
                        label = { Text("اسمك على الشبكة") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (state.lanRoom.code.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "غرفة Wi-Fi نشطة: ${state.lanRoom.code}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (state.lanRoom.hostIp.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "العنوان: ${state.lanRoom.hostIp}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(onClick = {
                                            clipboard.setText(AnnotatedString(state.lanRoom.hostIp))
                                        }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ العنوان")
                                        }
                                    }
                                }
                                Text(
                                    text = "تُخفى أرقام أوراق الخصوم تلقائياً حتى «كشف المواجهة».",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onHostLan,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("lan_host_button")
                    ) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("إنشاء غرفة Wi-Fi جديدة", style = MaterialTheme.typography.titleSmall)
                    }

                    // Auto-discovered rooms on same Wi-Fi
                    if (state.lanRoom.discoveredRooms.isNotEmpty()) {
                        Text(
                            text = "غرف قريبة على نفس الشبكة",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        state.lanRoom.discoveredRooms.forEach { room ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, cafe.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJoinLanDiscovered(room) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "غرفة ${room.code} • ${room.hostName}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "${room.hostAddress}:${room.port}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "انضمام",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // Manual IP:PORT fallback
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = lanAddressInput,
                            onValueChange = { lanAddressInput = it },
                            label = { Text("IP:PORT المضيف") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { onJoinLanManual(lanAddressInput) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("lan_join_button")
                        ) {
                            Text("انضمام")
                        }
                    }
                }

                ConnectionMode.ONLINE -> {
                    if (!state.isSignedIn) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, cafe.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "سجّل الدخول للعب أونلاين",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "أنشئ غرفاً خاصة برمز دعوة أو رابط مشاركة مع مزامنة فورية وحماية كاملة لأوراقك السرية.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        isSigningIn = true
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            onAuthSuccess = { isSigningIn = false },
                                            onAuthError = { msg ->
                                                isSigningIn = false
                                                onAuthError(msg)
                                            },
                                            scope = scope,
                                            onAuthCancelled = { isSigningIn = false }
                                        )
                                    },
                                    enabled = !isSigningIn,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("google_sign_in_button")
                                ) {
                                    if (isSigningIn) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Text(
                                            text = "تسجيل الدخول بحساب Google",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Signed-in online account bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.signedInName ?: "حساب متصل",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = state.signedInEmail.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    signOutGoogle(credentialManager, scope) {
                                        onSwitchMode(ConnectionMode.OFFLINE)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "تسجيل الخروج"
                                )
                            }
                        }

                        if (state.onlineRoom.code.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "رمز الغرفة: ${state.onlineRoom.code}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row {
                                            IconButton(onClick = {
                                                clipboard.setText(AnnotatedString(state.onlineRoom.code))
                                            }) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "نسخ الرمز")
                                            }
                                            IconButton(onClick = {
                                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        "انضم إلى طاولة أوراق المقهى! رمز الغرفة: ${state.onlineRoom.code}\n${state.onlineRoom.shareLink}"
                                                    )
                                                }
                                                context.startActivity(Intent.createChooser(shareIntent, "مشاركة دعوة الغرفة"))
                                            }) {
                                                Icon(Icons.Rounded.Share, contentDescription = "مشاركة الدعوة")
                                            }
                                        }
                                    }
                                    Text(
                                        text = "اللاعبون المنضمون: ${state.onlineRoom.memberUids.size} / ${state.settings.groupMode.seatCount}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (state.onlineRoom.phase == RoundPhase.WAITING &&
                                        state.onlineRoom.hostUid == state.currentUserId
                                    ) {
                                        Button(
                                            onClick = {
                                                onStartOnline()
                                                onDismiss()
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("online_start_button")
                                        ) {
                                            Text("ابدأ المواجهة الآن")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onLeaveOnline()
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        Text("مغادرة الغرفة والعودة للأوفلاين")
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = onCreateOnline,
                                enabled = !state.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("online_create_button")
                            ) {
                                if (state.isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("إنشاء غرفة أونلاين جديدة")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = onlineCodeInput,
                                    onValueChange = { onlineCodeInput = it.uppercase().take(10) },
                                    label = { Text("رمز الدعوة (مثال: MQH482)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("online_code_input")
                                )
                                OutlinedButton(
                                    onClick = { onJoinOnline(onlineCodeInput) },
                                    enabled = onlineCodeInput.length >= 4 && !state.isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("online_join_button")
                                ) {
                                    Text("انضمام")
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
private fun ModeSwitchTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    Surface(
        modifier = modifier
            .height(62.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else cafe.cardBorder
        )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
