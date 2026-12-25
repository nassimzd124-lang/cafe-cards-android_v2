package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.CarryRule
import com.example.game.ControlPolicy
import com.example.game.GameSettings
import com.example.game.GroupMode
import com.example.ui.theme.LocalCafeColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    currentSettings: GameSettings,
    onDismiss: () -> Unit,
    onSaveAndRestart: (GameSettings) -> Unit
) {
    val cafe = LocalCafeColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(currentSettings) { mutableStateOf(currentSettings) }
    var flipSlider by remember(currentSettings) { mutableFloatStateOf(currentSettings.flipDurationMs.toFloat()) }
    var volumeSlider by remember(currentSettings) { mutableFloatStateOf(currentSettings.soundVolume) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "إعدادات الطاولة",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, cafe.cardBorder),
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .testTag("settings_close_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "إغلاق",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "إغلاق",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 1. Group modes (2, 3, 4, 2v2 teams)
            SectionLabel("عدد المجموعات / النظام")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GroupMode.entries.forEach { mode ->
                    val selected = draft.groupMode == mode
                    GroupModeCard(
                        mode = mode,
                        selected = selected,
                        onClick = { draft = draft.copy(groupMode = mode) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_option_${mode.name.lowercase()}")
                    )
                }
            }

            // 2. Theme toggle (Dark / Light)
            SectionLabel("المظهر (داكن / فاتح)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemeChoiceButton(
                    label = "فاتح",
                    selected = !draft.darkTheme,
                    icon = Icons.Rounded.LightMode,
                    onClick = { draft = draft.copy(darkTheme = false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_light_option")
                )
                ThemeChoiceButton(
                    label = "داكن",
                    selected = draft.darkTheme,
                    icon = Icons.Rounded.DarkMode,
                    onClick = { draft = draft.copy(darkTheme = true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_dark_option")
                )
            }

            // 3. Hand size (6 / 8 / 12)
            SectionLabel("عدد أوراق اليد")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(6, 8, 12).forEach { count ->
                    val selected = draft.handSize == count
                    SegmentedGoldChip(
                        label = "$count أوراق",
                        selected = selected,
                        onClick = {
                            val updated = draft.copy(handSize = count)
                            val valid = updated.validRoundOptions()
                            draft = if (updated.totalRounds in valid) updated else updated.copy(totalRounds = count)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("hand_size_$count")
                    )
                }
            }

            // 4. Total rounds (dynamic per hand size)
            val roundOptions = draft.validRoundOptions()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("عدد جولات المباراة")
                GoldBadgePill(
                    text = if (draft.totalRounds == 0) "مفتوح" else "${draft.totalRounds} جولات"
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                roundOptions.forEach { rounds ->
                    val label = if (rounds == 0) "مفتوح" else rounds.toString()
                    SegmentedGoldChip(
                        label = label,
                        selected = draft.totalRounds == rounds,
                        onClick = { draft = draft.copy(totalRounds = rounds) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("round_count_$rounds")
                    )
                }
            }
            Text(
                text = "خيارات منطقية لـ ${draft.handSize} أوراق: من ${roundOptions.first()} إلى ${draft.handSize} جولات، أو «مفتوح» حتى خروج المنافسين.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 5. Tie pot / carry rule
            SectionLabel("قاعدة المحجوز عند التعادل")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CarryRule.entries.forEach { rule ->
                    SegmentedGoldChip(
                        label = rule.labelAr,
                        selected = draft.carryRule == rule,
                        onClick = { draft = draft.copy(carryRule = rule) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("carry_rule_${rule.name.lowercase()}")
                    )
                }
            }
            Text(
                text = draft.carryRule.descriptionAr,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 6. Control policy for multiplayer
            SectionLabel("صلاحية كشف المواجهة (اللعب الجماعي)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ControlPolicy.entries.forEach { policy ->
                    SegmentedGoldChip(
                        label = policy.labelAr,
                        selected = draft.controlPolicy == policy,
                        onClick = { draft = draft.copy(controlPolicy = policy) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 7. 3D flip speed slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("سرعة قلب 3D")
                GoldBadgePill(
                    text = if (flipSlider.roundToInt() == 0) "0ms (فوري)" else "${flipSlider.roundToInt()}ms"
                )
            }
            Slider(
                value = flipSlider,
                onValueChange = {
                    flipSlider = it
                    draft = draft.copy(flipDurationMs = it.roundToInt())
                },
                valueRange = 0f..900f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                modifier = Modifier.testTag("flip_speed_slider")
            )

            // 8. Sound effects slider (no music)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SectionLabel("المؤثرات الصوتية (بدون موسيقى)")
                    Text(
                        text = "أصوات ورق ولمس واقعية خالية من الموسيقى.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .clickable {
                            volumeSlider = if (volumeSlider > 0.01f) 0f else 1f
                            draft = draft.copy(soundVolume = volumeSlider)
                        }
                        .testTag("sound_quick_mute")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (volumeSlider <= 0.01f) Icons.AutoMirrored.Rounded.VolumeOff
                            else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (volumeSlider <= 0.01f) "تفعيل" else "خفض إلى 0",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${(volumeSlider * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(48.dp)
                )
                Slider(
                    value = volumeSlider,
                    onValueChange = {
                        volumeSlider = it
                        draft = draft.copy(soundVolume = it)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    modifier = Modifier.weight(1f)
                )
            }

            // Save & restart CTA
            Button(
                onClick = { onSaveAndRestart(draft) },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("settings_save_restart_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "حفظ وبدء من جديد",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun GoldBadgePill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun GroupModeCard(
    mode: GroupMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    val bgColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
    val fgColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val dotColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier
            .height(92.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else cafe.cardBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Pip dot emblem mirroring the settings screenshot
            when (mode) {
                GroupMode.TWO -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    DotPip(dotColor); DotPip(dotColor)
                }

                GroupMode.THREE -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DotPip(dotColor)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        DotPip(dotColor); DotPip(dotColor)
                    }
                }

                GroupMode.FOUR -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        DotPip(dotColor); DotPip(dotColor)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        DotPip(dotColor); DotPip(dotColor)
                    }
                }

                GroupMode.TEAMS -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        DotPip(dotColor); DotPip(dotColor)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        DotPip(dotColor.copy(alpha = 0.65f)); DotPip(dotColor.copy(alpha = 0.65f))
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (mode == GroupMode.TEAMS) "2×2" else mode.seatCount.toString(),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor
            )
            Text(
                text = if (mode == GroupMode.TEAMS) "فرق" else mode.labelAr.replace("${mode.seatCount} ", ""),
                style = MaterialTheme.typography.labelSmall,
                color = fgColor.copy(alpha = 0.9f),
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DotPip(color: Color) {
    Box(
        modifier = Modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun ThemeChoiceButton(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    Surface(
        modifier = modifier
            .height(50.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else cafe.cardBorder
        )
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SegmentedGoldChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else cafe.cardBorder
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
