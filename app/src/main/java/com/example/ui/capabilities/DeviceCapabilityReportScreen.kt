package com.example.ui.capabilities

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.devicecapabilities.CameraLensCapabilities
import com.example.devicecapabilities.DeviceCapabilityReport
import com.example.devicecapabilities.FeatureCapabilityItem
import com.example.devicecapabilities.SupportStatus
import com.example.ui.AppScreen
import com.example.ui.CinemaViewModel
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaCharcoal
import com.example.ui.theme.CinemaDanger
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaEmerald
import com.example.ui.theme.CinemaOutline
import com.example.ui.theme.CinemaTextSecondary
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import kotlin.math.roundToInt

@Composable
fun DeviceCapabilityReportScreen(
    report: DeviceCapabilityReport?,
    viewModel: CinemaViewModel
) {
    BackHandler { viewModel.navigateTo(AppScreen.SETTINGS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(
                onClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = CinemaWhite)
            }
            Column {
                Text(
                    text = "DEVICE CAPABILITY REPORT",
                    style = MaterialTheme.typography.titleMedium,
                    color = CinemaWhite,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Live Camera2 & MediaCodec Hardware Verification",
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaTextSecondary
                )
            }
        }

        if (report == null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text("Scanning hardware capabilities...", color = CinemaTextSecondary)
            }
            return
        }

        val grouped = report.featureItems.groupBy { it.category }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp)
        ) {
            // Device Identity Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ElectricBlueContainer)
                        .border(1.dp, ElectricBlue, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Memory, null, tint = ElectricBlue, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${report.manufacturer} ${report.model}".trim(),
                            style = MaterialTheme.typography.titleMedium,
                            color = CinemaWhite
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "SoC: ${report.socName} · Android ${report.androidVersion} (API ${report.apiLevel})",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaWhite.copy(alpha = 0.9f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (report.isVivoV60eTarget) {
                            "Target device Vivo V60e (V2513) matched — all hardware probes verified live."
                        } else {
                            "Optimized for Vivo V60e (V2513) · Dynamically adapted to live Camera2 & MediaCodec capabilities on this device."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaTextSecondary
                    )
                }
            }

            // Detected Camera2 Sensors
            if (report.lenses.isNotEmpty()) {
                item {
                    Text(
                        text = "DETECTED CAMERA2 SENSORS (${report.lenses.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(report.lenses, key = { it.cameraId }) { lens ->
                    LensHardwareCard(lens)
                }
            }

            // Categorized Feature Support Matrix
            grouped.forEach { (category, items) ->
                item {
                    Text(
                        text = category.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(items) { feat ->
                    FeatureSupportCard(feat)
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LensHardwareCard(lens: CameraLensCapabilities) {
    val mp = (lens.maxPhotoMegapixels * 10).roundToInt() / 10.0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaCharcoal)
            .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CameraAlt, null, tint = ElectricBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${lens.role.label} (ID ${lens.cameraId})",
                    style = MaterialTheme.typography.titleSmall,
                    color = CinemaWhite
                )
            }
            Text(
                text = lens.hardwareLevelName,
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlue
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Max Still: ${lens.maxPhotoSize.width}×${lens.maxPhotoSize.height} (${mp}MP) · Focal ${"%.2f".format(lens.focalLengthMm)}mm · Orient ${lens.sensorOrientation}°",
            style = MaterialTheme.typography.bodySmall,
            color = CinemaTextSecondary
        )
        val fpsSummary = lens.supportedFpsRanges.joinToString(", ") { "[${it.lower}-${it.upper}]" }
        Text(
            text = "FPS Ranges: $fpsSummary · Zoom ${"%.1f".format(lens.zoomRange.start)}x–${"%.1f".format(lens.zoomRange.endInclusive)}x",
            style = MaterialTheme.typography.bodySmall,
            color = CinemaTextSecondary
        )
        Text(
            text = "OIS: ${if (lens.supportsOis) "Yes" else "No"} · EIS: ${if (lens.supportsEis) "Yes" else "No"} · RAW: ${if (lens.supportsRawDng) "Yes" else "No"} · Formats: ${lens.supportedFormats.take(4).joinToString(", ")}",
            style = MaterialTheme.typography.bodySmall,
            color = CinemaTextSecondary
        )
    }
}

@Composable
private fun FeatureSupportCard(item: FeatureCapabilityItem) {
    val (badgeColor, badgeBg) = when (item.status) {
        SupportStatus.SUPPORTED -> CinemaEmerald to CinemaEmerald.copy(alpha = 0.16f)
        SupportStatus.LIMITED -> CinemaAmber to CinemaAmber.copy(alpha = 0.16f)
        SupportStatus.NOT_SUPPORTED -> CinemaDanger to CinemaDanger.copy(alpha = 0.16f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CinemaCharcoal)
            .border(1.dp, CinemaOutline, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, color = CinemaWhite, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(item.details, style = MaterialTheme.typography.bodySmall, color = CinemaTextSecondary)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(badgeBg)
                .border(1.dp, badgeColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = item.status.label,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
