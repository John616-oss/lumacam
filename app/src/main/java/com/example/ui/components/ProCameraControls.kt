package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HdrStrong
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraMode
import com.example.model.HardwareCapabilitiesInfo
import com.example.model.ProControlParam
import com.example.model.ProManualState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.TextSecondary
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun ViewfinderQuickQualityBar(
    cameraMode: CameraMode,
    hdrPlusEnabled: Boolean,
    clarityEnabled: Boolean,
    timerSeconds: Int,
    proState: ProManualState,
    isAeAfLocked: Boolean,
    isBusy: Boolean,
    onToggleHdrPlus: () -> Unit,
    onToggleClarity: () -> Unit,
    onCycleTimer: () -> Unit,
    onTogglePro: () -> Unit,
    onUnlockAeAf: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (cameraMode == CameraMode.PHOTO) {
            QuickToggleChip(
                icon = Icons.Rounded.HdrStrong,
                label = "HDR+",
                active = hdrPlusEnabled,
                enabled = !isBusy,
                onClick = onToggleHdrPlus,
                testTag = "hdr_plus_toggle"
            )
        }

        if (cameraMode != CameraMode.VIDEO) {
            QuickToggleChip(
                icon = Icons.Rounded.AutoFixHigh,
                label = "CRISP",
                active = clarityEnabled,
                enabled = !isBusy,
                onClick = onToggleClarity,
                testTag = "clarity_toggle"
            )
        }

        QuickToggleChip(
            icon = Icons.Rounded.Timer,
            label = if (timerSeconds > 0) "${timerSeconds}s" else "TMR",
            active = timerSeconds > 0,
            enabled = !isBusy,
            onClick = onCycleTimer,
            testTag = "timer_toggle"
        )

        if (cameraMode != CameraMode.VIDEO) {
            QuickToggleChip(
                icon = Icons.Rounded.Tune,
                label = if (proState.hasActiveOverride) "PRO*" else "PRO",
                active = proState.isEnabled || proState.hasActiveOverride,
                enabled = !isBusy,
                onClick = onTogglePro,
                testTag = "pro_controls_toggle"
            )
        }

        if (isAeAfLocked) {
            QuickToggleChip(
                icon = Icons.Rounded.Lock,
                label = "AE/AF",
                active = true,
                activeColor = EmeraldSync,
                enabled = !isBusy,
                onClick = onUnlockAeAf,
                testTag = "aeaf_lock_chip"
            )
        }
    }
}

@Composable
private fun QuickToggleChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    activeColor: Color = AmberGold,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (active) activeColor else ObsidianBg.copy(alpha = 0.72f),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
            .border(
                width = 1.dp,
                color = if (active) activeColor else SlateBorder.copy(alpha = 0.85f),
                shape = RoundedCornerShape(999.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) ObsidianBg else TextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                color = if (active) ObsidianBg else Color.White
            )
        }
    }
}

@Composable
fun ProManualControlDrawer(
    visible: Boolean,
    proState: ProManualState,
    hardwareInfo: HardwareCapabilitiesInfo,
    onSelectParam: (ProControlParam) -> Unit,
    onUpdateState: (ProManualState) -> Unit,
    onResetAuto: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            color = ObsidianBg.copy(alpha = 0.82f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProParamPill(
                            title = "ISO",
                            value = proState.iso?.toString() ?: "AUTO",
                            selected = proState.activeParam == ProControlParam.ISO,
                            isManual = proState.iso != null,
                            onClick = { onSelectParam(ProControlParam.ISO) },
                            testTag = "pro_tab_iso"
                        )
                        ProParamPill(
                            title = "S",
                            value = proState.exposureTimeNs?.let(::formatShutterSpeed) ?: "AUTO",
                            selected = proState.activeParam == ProControlParam.SHUTTER,
                            isManual = proState.exposureTimeNs != null,
                            onClick = { onSelectParam(ProControlParam.SHUTTER) },
                            testTag = "pro_tab_shutter"
                        )
                        ProParamPill(
                            title = "MF",
                            value = proState.focusDistanceDiopters?.let(::formatFocusDistance) ?: "AUTO",
                            selected = proState.activeParam == ProControlParam.FOCUS,
                            isManual = proState.focusDistanceDiopters != null,
                            onClick = { onSelectParam(ProControlParam.FOCUS) },
                            testTag = "pro_tab_focus"
                        )
                    }

                    Surface(
                        color = SlateSurfaceVariant,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clickable(onClick = onResetAuto)
                            .testTag("pro_reset_auto_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset Pro controls to Auto",
                                tint = AmberGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "AUTO",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = AmberGold
                            )
                        }
                    }
                }

                when (proState.activeParam) {
                    ProControlParam.ISO -> {
                        if (!hardwareInfo.supportsManualSensor) {
                            Text(
                                text = "Manual ISO requires Camera2 MANUAL_SENSOR support (using Auto AE on this virtual lens)",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        } else {
                            val minIso = hardwareInfo.isoMin.coerceAtLeast(50)
                            val maxIso = hardwareInfo.isoMax.coerceAtLeast(minIso + 100)
                            val currentIso = (proState.iso ?: minIso.coerceAtLeast(100)).coerceIn(minIso, maxIso)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "ISO $currentIso",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = AmberGold
                                )
                                Slider(
                                    value = currentIso.toFloat(),
                                    onValueChange = { raw ->
                                        val snapped = snapIso(raw.roundToInt(), minIso, maxIso)
                                        onUpdateState(proState.copy(iso = snapped))
                                    },
                                    valueRange = minIso.toFloat()..maxIso.toFloat(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = AmberGold,
                                        activeTrackColor = AmberGold
                                    ),
                                    modifier = Modifier.weight(1f).testTag("pro_iso_slider")
                                )
                            }
                        }
                    }

                    ProControlParam.SHUTTER -> {
                        if (!hardwareInfo.supportsManualSensor) {
                            Text(
                                text = "Manual shutter requires Camera2 MANUAL_SENSOR support (using Auto AE on this virtual lens)",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        } else {
                            val minNs = hardwareInfo.exposureMinNs.coerceAtLeast(50_000L)
                            val maxNs = hardwareInfo.exposureMaxNs.coerceAtLeast(minNs * 2L)
                            val currentNs = (proState.exposureTimeNs ?: 16_666_666L).coerceIn(minNs, maxNs)
                            val logMin = ln(minNs.toDouble()).toFloat()
                            val logMax = ln(maxNs.toDouble()).toFloat()
                            val progress = ((ln(currentNs.toDouble()).toFloat() - logMin) / (logMax - logMin).coerceAtLeast(0.01f))
                                .coerceIn(0f, 1f)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = formatShutterSpeed(currentNs),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = AmberGold
                                )
                                Slider(
                                    value = progress,
                                    onValueChange = { p ->
                                        val targetNs = exp((logMin + p * (logMax - logMin)).toDouble())
                                            .roundToLong()
                                            .coerceIn(minNs, maxNs)
                                        onUpdateState(proState.copy(exposureTimeNs = targetNs))
                                    },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AmberGold,
                                        activeTrackColor = AmberGold
                                    ),
                                    modifier = Modifier.weight(1f).testTag("pro_shutter_slider")
                                )
                            }
                        }
                    }

                    ProControlParam.FOCUS -> {
                        if (!hardwareInfo.supportsManualFocus) {
                            Text(
                                text = "Fixed-focus lens detected — autofocus distance control unavailable",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        } else {
                            val maxDiopters = hardwareInfo.minFocusDistance.coerceAtLeast(1.0f)
                            val currentDiopters = (proState.focusDistanceDiopters ?: 0f).coerceIn(0f, maxDiopters)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = formatFocusDistance(currentDiopters),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = AmberGold
                                )
                                Slider(
                                    value = currentDiopters,
                                    onValueChange = { d ->
                                        onUpdateState(proState.copy(focusDistanceDiopters = d.coerceIn(0f, maxDiopters)))
                                    },
                                    valueRange = 0f..maxDiopters,
                                    colors = SliderDefaults.colors(
                                        thumbColor = AmberGold,
                                        activeTrackColor = AmberGold
                                    ),
                                    modifier = Modifier.weight(1f).testTag("pro_focus_slider")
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
private fun ProParamPill(
    title: String,
    value: String,
    selected: Boolean,
    isManual: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = when {
            selected -> AmberGold
            isManual -> AmberGold.copy(alpha = 0.22f)
            else -> GunmetalSurface
        },
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .border(
                width = 1.dp,
                color = if (selected || isManual) AmberGold else SlateBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (selected) ObsidianBg else TextSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                color = if (selected) ObsidianBg else if (isManual) AmberGold else Color.White
            )
        }
    }
}

@Composable
fun TimerCountdownOverlay(
    secondsRemaining: Int,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = secondsRemaining > 0,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(ObsidianBg.copy(alpha = 0.78f))
                    .border(3.dp, AmberGold, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = secondsRemaining.toString(),
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 48.sp
                    ),
                    color = AmberGold
                )
            }

            Surface(
                color = ObsidianBg.copy(alpha = 0.84f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .border(1.dp, SlateBorder, RoundedCornerShape(999.dp))
                    .clickable(onClick = onCancel)
                    .testTag("cancel_timer_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel timer",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Cancel Timer",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

private fun snapIso(raw: Int, minIso: Int, maxIso: Int): Int {
    val stops = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 6400, 12800)
        .filter { it in minIso..maxIso }
    if (stops.isEmpty()) return raw.coerceIn(minIso, maxIso)
    return stops.minByOrNull { kotlin.math.abs(it - raw) } ?: raw.coerceIn(minIso, maxIso)
}

fun formatShutterSpeed(exposureNs: Long): String {
    if (exposureNs >= 1_000_000_000L) {
        val sec = exposureNs / 1_000_000_000.0
        return "%.1fs".format(sec)
    }
    if (exposureNs >= 250_000_000L) {
        val sec = exposureNs / 1_000_000_000.0
        return "%.2fs".format(sec)
    }
    val denom = (1_000_000_000.0 / exposureNs.coerceAtLeast(1L)).roundToInt().coerceAtLeast(1)
    return "1/${denom}s"
}

fun formatFocusDistance(diopters: Float): String {
    if (diopters <= 0.08f) return "∞"
    val meters = 1f / diopters
    return if (meters < 1.0f) {
        "${(meters * 100f).roundToInt()}cm"
    } else {
        "%.1fm".format(meters)
    }
}
