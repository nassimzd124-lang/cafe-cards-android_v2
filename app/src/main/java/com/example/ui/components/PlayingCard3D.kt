package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.PlayerActionStatus
import com.example.game.SeatState
import com.example.game.cardDisplayRank
import com.example.game.cardSuitSymbol
import com.example.game.isRedSuit
import com.example.ui.theme.CairoFontFamily
import com.example.ui.theme.CardCrimsonBottom
import com.example.ui.theme.CardCrimsonLattice
import com.example.ui.theme.CardCrimsonTop
import com.example.ui.theme.CardFaceCrimson
import com.example.ui.theme.CardFaceGold
import com.example.ui.theme.CardFaceInkDark
import com.example.ui.theme.CardPaperEdge
import com.example.ui.theme.CardPaperEdgeShadow
import com.example.ui.theme.LocalCafeColors
import kotlin.math.abs

@Composable
fun SeatCardPanel(
    seat: SeatState,
    flipDurationMs: Int,
    isMultiplayer: Boolean,
    canInteract: Boolean,
    onFlipClick: () -> Unit,
    onRedrawClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cafe = LocalCafeColors.current
    val borderColor by animateColorAsState(
        targetValue = if (seat.isWinnerHighlight) MaterialTheme.colorScheme.primary else cafe.cardBorder,
        animationSpec = tween(300),
        label = "seatBorder"
    )
    val panelElevation = if (seat.isWinnerHighlight) 12.dp else 4.dp
    val showPrivacyShield = isMultiplayer && !seat.isLocalPlayer && !seat.revealedToAll

    Surface(
        modifier = modifier
            .shadow(panelElevation, RoundedCornerShape(22.dp), ambientColor = borderColor.copy(alpha = 0.25f))
            .testTag("seat_panel_${seat.slot}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (seat.isWinnerHighlight) 2.dp else 1.dp,
            color = borderColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: group name + hand/wins badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = seat.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (seat.isWinnerHighlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.5.dp, cafe.cardBorder)
                ) {
                    Text(
                        text = if (isMultiplayer && !seat.isLocalPlayer) {
                            "${seat.status.labelAr} • ربح: ${seat.wins}"
                        } else {
                            "يد: ${seat.handRemaining} • ربح: ${seat.wins}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3D interactive stacked card
            PlayingCard3D(
                slot = seat.slot,
                cardValue = seat.currentCard,
                flipped = if (showPrivacyShield) false else seat.flipped,
                flipDurationMs = flipDurationMs,
                isWinnerHighlight = seat.isWinnerHighlight,
                showPrivacyShield = showPrivacyShield,
                statusLabel = seat.status,
                canFlip = canInteract && !showPrivacyShield,
                onFlipClick = onFlipClick,
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .aspectRatio(0.68f)
                    .testTag("card_flip_${seat.slot}")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Redraw button (min 48.dp touch target)
            OutlinedButton(
                onClick = onRedrawClick,
                enabled = canInteract && seat.isLocalPlayer && !seat.revealedToAll,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, cafe.cardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("redraw_button_${seat.slot}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "إعادة سحب",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "إعادة سحب",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun PlayingCard3D(
    slot: Int,
    cardValue: Int,
    flipped: Boolean,
    flipDurationMs: Int,
    isWinnerHighlight: Boolean,
    showPrivacyShield: Boolean,
    statusLabel: PlayerActionStatus,
    canFlip: Boolean,
    onFlipClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density

    val animatedRotationY by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(
            durationMillis = flipDurationMs.coerceIn(1, 900),
            easing = FastOutSlowInEasing
        ),
        label = "cardFlip"
    )
    // Instant zero-latency flip when flipDurationMs <= 0
    val rotationY = if (flipDurationMs <= 0) {
        if (flipped) 180f else 0f
    } else {
        animatedRotationY
    }

    // Subtle lift when flipping mid-air (zero overhead at rest)
    val midFlipProgress = if (flipDurationMs <= 0) 0f else 1f - abs(rotationY - 90f) / 90f
    val liftScale = 1f + (midFlipProgress * 0.06f)

    val interactionSource = remember { MutableInteractionSource() }
    val accessibilityText = when {
        showPrivacyShield -> "بطاقة خصم مخفية حتى كشف المواجهة"
        flipped -> "بطاقة مكشوفة رقم ${cardDisplayRank(cardValue)}، اضغط لإعادتها لظهرها"
        else -> "بطاقة مقلوبة، اضغط لقلبها"
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = accessibilityText
            }
            .clickable(
                enabled = canFlip,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 90.dp),
                onClick = onFlipClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Thick stacked cream paper edges underneath (3D deck depth)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val edgeRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
            val maxDepth = 9.dp.toPx()
            val layers = 5
            for (i in layers downTo 1) {
                val frac = i.toFloat() / layers
                val dx = frac * 4.dp.toPx()
                val dy = frac * maxDepth
                val layerColor = if (i % 2 == 0) CardPaperEdge else CardPaperEdgeShadow
                drawRoundRect(
                    color = layerColor,
                    topLeft = Offset(dx * 0.35f, dy),
                    size = Size(size.width - dx * 0.9f, size.height - maxDepth * 0.92f),
                    cornerRadius = edgeRadius
                )
            }
        }

        // Top flipping 3D card face/back
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 8.dp, end = 2.dp)
                .graphicsLayer {
                    cameraDistance = 14f * density
                    this.rotationY = rotationY
                    scaleX = liftScale
                    scaleY = liftScale
                    shadowElevation = (10f + midFlipProgress * 18f) * density
                    shape = RoundedCornerShape(18.dp)
                    clip = true
                }
        ) {
            if (rotationY <= 90f) {
                // Card back (face-down) — hidden automatically past 90 deg
                CardBackArtwork(
                    showPrivacyShield = showPrivacyShield,
                    statusLabel = statusLabel,
                    sheenOffset = 0f,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Card front (face-up) — mirrored to stay upright after 180 deg rotationY
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { this.rotationY = 180f }
                ) {
                    CardFrontArtwork(
                        slot = slot,
                        cardValue = cardValue,
                        isWinnerHighlight = isWinnerHighlight,
                        sheenOffset = 0f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun CardBackArtwork(
    showPrivacyShield: Boolean,
    statusLabel: PlayerActionStatus,
    sheenOffset: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xFFF6F1E6))
            .padding(5.dp)
            .clip(RoundedCornerShape(13.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Deep crimson gradient
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(CardCrimsonTop, CardCrimsonBottom)
                )
            )

            // Fine white diamond lattice clipped inside inner border
            val pad = 8.dp.toPx()
            val innerPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = pad,
                        top = pad,
                        right = size.width - pad,
                        bottom = size.height - pad,
                        cornerRadius = CornerRadius(9.dp.toPx())
                    )
                )
            }

            clipPath(innerPath) {
                val step = 14.dp.toPx()
                val diagLen = size.width + size.height
                var d = -size.height
                while (d < diagLen) {
                    drawLine(
                        color = CardCrimsonLattice,
                        start = Offset(d, 0f),
                        end = Offset(d + size.height, size.height),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = CardCrimsonLattice,
                        start = Offset(d, size.height),
                        end = Offset(d + size.height, 0f),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    d += step
                }

                // Subtle moving sheen highlight responding to tilt
                val sheenX = size.width * (0.5f + sheenOffset * 0.45f)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        start = Offset(sheenX - 60f, 0f),
                        end = Offset(sheenX + 60f, size.height)
                    )
                )
            }

            // Crisp ivory inner border line
            drawRoundRect(
                color = Color.White.copy(alpha = 0.65f),
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2, size.height - pad * 2),
                cornerRadius = CornerRadius(9.dp.toPx()),
                style = Stroke(width = 1.3.dp.toPx())
            )
        }

        // Center circular badge + prompt pill matching screenshot
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(46.dp),
                shape = CircleShape,
                color = Color(0xFFF6F1E6),
                shadowElevation = 4.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (showPrivacyShield) Icons.Rounded.Lock else Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = CardCrimsonBottom,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .background(
                        color = Color(0x803C070D),
                        shape = RoundedCornerShape(50)
                    )
                    .border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(50)
                    )
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (showPrivacyShield) statusLabel.labelAr else "اضغط للقلب",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CardFrontArtwork(
    slot: Int,
    cardValue: Int,
    isWinnerHighlight: Boolean,
    sheenOffset: Float,
    modifier: Modifier = Modifier
) {
    val isDominantOne = cardValue == 1
    val redSuit = isRedSuit(slot, cardValue)
    val inkColor = when {
        isDominantOne -> CardFaceGold
        redSuit -> CardFaceCrimson
        else -> CardFaceInkDark
    }
    val rankText = cardDisplayRank(cardValue)
    val suitText = cardSuitSymbol(slot, cardValue)

    val bgBrush = if (isDominantOne) {
        Brush.verticalGradient(
            colors = listOf(Color(0xFFFFF8DF), Color(0xFFF6E2A6))
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFDF8), Color(0xFFF5EFE2))
        )
    }

    Box(
        modifier = modifier
            .background(bgBrush)
            .border(
                width = if (isWinnerHighlight || isDominantOne) 2.dp else 1.dp,
                color = if (isWinnerHighlight || isDominantOne) CardFaceGold else Color(0xFFDAD0BA),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(10.dp)
    ) {
        // Subtle sheen responding to tilt
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sheenX = size.width * (0.5f + sheenOffset * 0.4f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.25f),
                        Color.Transparent
                    ),
                    start = Offset(sheenX - 70f, 0f),
                    end = Offset(sheenX + 70f, size.height)
                )
            )
        }

        // Top corner rank & suit
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = rankText,
                fontFamily = CairoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = inkColor,
                lineHeight = 18.sp
            )
            Text(
                text = suitText,
                fontSize = 13.sp,
                color = inkColor,
                lineHeight = 13.sp
            )
        }

        // Bottom corner rank & suit
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .graphicsLayer { rotationZ = 180f },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = rankText,
                fontFamily = CairoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = inkColor,
                lineHeight = 18.sp
            )
            Text(
                text = suitText,
                fontSize = 13.sp,
                color = inkColor,
                lineHeight = 13.sp
            )
        }

        // Center focal emblem
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isDominantOne) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFE5BD57).copy(alpha = 0.28f),
                    border = BorderStroke(1.5.dp, CardFaceGold),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "1",
                            fontFamily = CairoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 40.sp,
                            color = Color(0xFF8C610E)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(CardFaceGold, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "مهيمن",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            } else {
                Text(
                    text = rankText,
                    fontFamily = CairoFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 48.sp,
                    color = inkColor,
                    lineHeight = 48.sp
                )
                Text(
                    text = suitText,
                    fontSize = 26.sp,
                    color = inkColor.copy(alpha = 0.78f)
                )
            }
        }
    }
}
