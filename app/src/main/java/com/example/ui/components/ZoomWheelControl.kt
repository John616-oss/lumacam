package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberGold
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SapphireAi
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

private val ZOOM_PRESETS = listOf(0.5f, 1.0f, 2.0f, 5.0f, 10.0f, 20.0f)

@Composable
fun CompactZoomWheelDial(
    currentZoom: Float,
    hardwareMinZoom: Float,
    hardwareMaxZoom: Float,
    hasUltraWideLens: Boolean,
    onSelectPreset: (Float) -> Unit,
    onWheelZoomChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val minWheelZoom = remember(hardwareMinZoom, hasUltraWideLens) {
        if (hasUltraWideLens || hardwareMinZoom < 0.75f) {
            hardwareMinZoom.coerceIn(0.5f, 0.75f)
        } else {
            hardwareMinZoom.coerceIn(0.5f, 1.0f)
        }
    }
    val maxWheelZoom = 20.0f
    val isDigitalZone = currentZoom > hardwareMaxZoom + 0.05f

    val normalizedProgress = remember(currentZoom, minWheelZoom) {
        val clamped = currentZoom.coerceIn(minWheelZoom, maxWheelZoom)
        val denom = ln((maxWheelZoom / minWheelZoom).toDouble()).coerceAtLeast(0.0001)
        (ln((clamped / minWheelZoom).toDouble()) / denom).toFloat().coerceIn(0f, 1f)
    }

    var dialWidthPx by remember { mutableFloatStateOf(1f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Quick Zoom Presets + Live Magnification Readout
        Row(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(ObsidianBg.copy(alpha = 0.72f))
                    .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ZOOM_PRESETS.forEach { stop ->
                    val selected = when {
                        stop == 0.5f -> currentZoom < 0.78f
                        stop == 20.0f -> currentZoom >= 18.5f
                        else -> abs(currentZoom - stop) < (stop * 0.18f)
                    }
                    val label = when (stop) {
                        0.5f -> "0.5x"
                        1.0f -> if (selected && abs(currentZoom - 1.0f) > 0.12f) {
                            "${"%.1f".format(currentZoom)}x"
                        } else {
                            "1x"
                        }
                        else -> "${stop.toInt()}x"
                    }
                    Surface(
                        color = if (selected) AmberGold else Color.Transparent,
                        shape = CircleShape,
                        modifier = Modifier
                            .clickable { onSelectPreset(stop) }
                            .testTag("zoom_preset_${stop}")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ObsidianBg else Color.White.copy(alpha = 0.9f),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Compact Precision Logarithmic Zoom Wheel Dial
        Surface(
            color = GunmetalSurface.copy(alpha = 0.82f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.86f)
                .height(40.dp)
                .border(1.dp, SlateBorder.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                .onSizeChanged { size ->
                    dialWidthPx = size.width.toFloat().coerceAtLeast(1f)
                }
                .pointerInput(minWheelZoom, currentZoom) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val sensitivity = 1.15f
                        val deltaProgress = (-dragAmount / dialWidthPx) * sensitivity
                        val nextProgress = (normalizedProgress + deltaProgress).coerceIn(0f, 1f)
                        val nextZoom = (minWheelZoom * (maxWheelZoom / minWheelZoom).pow(nextProgress))
                            .coerceIn(minWheelZoom, maxWheelZoom)
                        onWheelZoomChanged(nextZoom)
                    }
                }
                .testTag("compact_zoom_wheel")
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                ) {
                    val totalSpan = size.width
                    val centerX = size.width / 2f
                    val tickCount = 40
                    val visibleFraction = 0.55f

                    for (i in 0..tickCount) {
                        val tickProg = i.toFloat() / tickCount.toFloat()
                        val relOffset = (tickProg - normalizedProgress) / visibleFraction
                        val x = centerX + relOffset * (totalSpan / 2f)
                        if (x < 0f || x > size.width) continue

                        val edgeAlpha = (1f - (abs(x - centerX) / (size.width / 2f))).coerceIn(0.15f, 1f)
                        val isMajor = i % 5 == 0
                        val tickTop = if (isMajor) size.height * 0.30f else size.height * 0.45f
                        val tickBottom = size.height * 0.82f
                        val tickColor = if (isMajor) {
                            AmberGold.copy(alpha = edgeAlpha * 0.9f)
                        } else {
                            Color.White.copy(alpha = edgeAlpha * 0.48f)
                        }
                        drawLine(
                            color = tickColor,
                            start = Offset(x, tickTop),
                            end = Offset(x, tickBottom),
                            strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx()
                        )
                    }

                    // Fixed Center Needle
                    drawLine(
                        color = AmberGold,
                        start = Offset(centerX, size.height * 0.16f),
                        end = Offset(centerX, size.height * 0.88f),
                        strokeWidth = 2.5.dp.toPx()
                    )
                }

                // Live Numeric Magnification & Digital Indicator Badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = ObsidianBg.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${"%.1f".format(currentZoom)}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberGold,
                                fontWeight = FontWeight.Bold
                            )
                            if (isDigitalZone) {
                                Text(
                                    text = "DIGI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SapphireAi,
                                    fontWeight = FontWeight.Bold
                                )
                            } else if (currentZoom < 0.78f) {
                                Text(
                                    text = "UW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
