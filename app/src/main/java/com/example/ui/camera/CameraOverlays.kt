package com.example.ui.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioMeterState
import com.example.camera.FocusPointUi
import com.example.camera.GridMode
import com.example.camera.LevelState
import com.example.camera.ThermalLevel
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaDanger
import com.example.ui.theme.CinemaEmerald
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HudGlass
import com.example.ui.theme.HudGlassStrong
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun CompositionGridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    if (gridMode == GridMode.NONE) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()
        when (gridMode) {
            GridMode.RULE_OF_THIRDS -> {
                val x1 = size.width / 3f
                val x2 = size.width * 2f / 3f
                val y1 = size.height / 3f
                val y2 = size.height * 2f / 3f
                drawLine(lineColor, Offset(x1, 0f), Offset(x1, size.height), stroke)
                drawLine(lineColor, Offset(x2, 0f), Offset(x2, size.height), stroke)
                drawLine(lineColor, Offset(0f, y1), Offset(size.width, y1), stroke)
                drawLine(lineColor, Offset(0f, y2), Offset(size.width, y2), stroke)
            }
            GridMode.GOLDEN_RATIO -> {
                val x1 = size.width * 0.382f
                val x2 = size.width * 0.618f
                val y1 = size.height * 0.382f
                val y2 = size.height * 0.618f
                drawLine(lineColor, Offset(x1, 0f), Offset(x1, size.height), stroke)
                drawLine(lineColor, Offset(x2, 0f), Offset(x2, size.height), stroke)
                drawLine(lineColor, Offset(0f, y1), Offset(size.width, y1), stroke)
                drawLine(lineColor, Offset(0f, y2), Offset(size.width, y2), stroke)
            }
            GridMode.CENTER_CROSSHAIR -> {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val arm = 22.dp.toPx()
                drawLine(lineColor, Offset(cx - arm, cy), Offset(cx + arm, cy), stroke * 1.4f)
                drawLine(lineColor, Offset(cx, cy - arm), Offset(cx, cy + arm), stroke * 1.4f)
                drawCircle(lineColor, radius = 32.dp.toPx(), center = Offset(cx, cy), style = Stroke(stroke))
            }
            GridMode.CINEMA_239 -> {
                val scopeHeight = size.width / 2.39f
                val topY = ((size.height - scopeHeight) / 2f).coerceAtLeast(0f)
                val botY = size.height - topY
                val maskColor = Color.Black.copy(alpha = 0.45f)
                drawRect(maskColor, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, topY))
                drawRect(maskColor, Offset(0f, botY), androidx.compose.ui.geometry.Size(size.width, topY))
                drawLine(ElectricBlue.copy(alpha = 0.6f), Offset(0f, topY), Offset(size.width, topY), stroke)
                drawLine(ElectricBlue.copy(alpha = 0.6f), Offset(0f, botY), Offset(size.width, botY), stroke)
            }
            GridMode.NONE -> Unit
        }
    }
}

@Composable
fun ElectronicLevelIndicator(
    levelState: LevelState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(120.dp, 28.dp)) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        val color = if (levelState.isLevel) ElectricBlue else Color.White.copy(alpha = 0.55f)

        // Fixed outer reference ticks
        drawLine(Color.White.copy(alpha = 0.4f), Offset(8.dp.toPx(), cy), Offset(24.dp.toPx(), cy), 1.5.dp.toPx())
        drawLine(Color.White.copy(alpha = 0.4f), Offset(size.width - 24.dp.toPx(), cy), Offset(size.width - 8.dp.toPx(), cy), 1.5.dp.toPx())

        // Rotating artificial horizon bar
        rotate(degrees = (-levelState.rollDegrees).coerceIn(-35f, 35f), pivot = Offset(cx, cy)) {
            drawLine(
                color = color,
                start = Offset(cx - 26.dp.toPx(), cy),
                end = Offset(cx + 26.dp.toPx(), cy),
                strokeWidth = if (levelState.isLevel) 2.5.dp.toPx() else 1.8.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = color, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

@Composable
fun FocusReticleOverlay(
    focusPoint: FocusPointUi?,
    exposureCompIndex: Int,
    exposureStep: Float,
    previewWidthPx: Int,
    previewHeightPx: Int
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(focusPoint?.timestampMs) {
        if (focusPoint != null) {
            visible = true
            delay(2800L)
            visible = false
        }
    }

    if (focusPoint == null || previewWidthPx <= 0 || previewHeightPx <= 0) return

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val px = (focusPoint.normalizedX * previewWidthPx).roundToInt()
        val py = (focusPoint.normalizedY * previewHeightPx).roundToInt()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .offset { IntOffset((px - 44).coerceAtLeast(12), (py - 44).coerceAtLeast(12)) }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .border(
                        width = 1.6.dp,
                        color = if (focusPoint.isLocked) CinemaAmber else ElectricBlue,
                        shape = RoundedCornerShape(10.dp)
                    )
            ) {
                if (focusPoint.isLocked) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(ElectricBlue)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(HudGlass)
                    .padding(horizontal = 5.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WbSunny,
                    contentDescription = null,
                    tint = CinemaAmber,
                    modifier = Modifier.size(13.dp)
                )
                val ev = exposureCompIndex * exposureStep
                Text(
                    text = if (ev >= 0f) "+${"%.1f".format(ev)}" else "${"%.1f".format(ev)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CinemaWhite
                )
            }
        }
    }
}

@Composable
fun LiveHistogramHud(
    bins: FloatArray,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(124.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(HudGlassStrong)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (bins.isEmpty()) return@Canvas
            val path = Path()
            val stepX = size.width / (bins.size - 1).coerceAtLeast(1)
            path.moveTo(0f, size.height)
            bins.forEachIndexed { idx, value ->
                val x = idx * stepX
                val y = size.height - (value.coerceIn(0f, 1f) * size.height)
                path.lineTo(x, y)
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(path, color = ElectricBlue.copy(alpha = 0.42f))
            drawPath(path, color = CinemaWhite.copy(alpha = 0.85f), style = Stroke(width = 1.2.dp.toPx()))
        }
        Text(
            text = "LUMA",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = CinemaWhite.copy(alpha = 0.65f),
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
}

@Composable
fun LiveAudioMeterHud(
    meter: AudioMeterState,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(HudGlass)
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Mic,
            contentDescription = null,
            tint = if (meter.isClipping) CinemaDanger else ElectricBlue,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val segments = 12
            val active = (meter.normalizedLevel * segments).roundToInt()
            for (i in 0 until segments) {
                val segColor = when {
                    i >= active -> Color.White.copy(alpha = 0.14f)
                    i >= 10 -> CinemaDanger
                    i >= 7 -> CinemaAmber
                    else -> CinemaEmerald
                }
                Box(
                    modifier = Modifier
                        .size(width = 3.5.dp, height = 10.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(segColor)
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (meter.isStereoActive) "ST" else "MN",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = CinemaWhite.copy(alpha = 0.8f)
        )
    }
}

@Composable
fun ThermalWarningBanner(
    thermalLevel: ThermalLevel,
    tempC: Float,
    onDowngrade: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaDanger.copy(alpha = 0.22f))
            .border(1.dp, CinemaDanger.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = CinemaAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "Thermal Alert: ${thermalLevel.label}" + if (tempC > 0f) " (${"%.1f".format(tempC)}°C)" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaWhite,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Lower recording resolution to prevent frame drops",
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaWhite.copy(alpha = 0.8f)
                )
            }
        }
        TextButton(
            onClick = onDowngrade,
            colors = ButtonDefaults.textButtonColors(contentColor = ElectricBlue),
            modifier = Modifier.testTag("thermal_downgrade_button")
        ) {
            Text("1080p 30", style = MaterialTheme.typography.labelMedium)
        }
    }
}
