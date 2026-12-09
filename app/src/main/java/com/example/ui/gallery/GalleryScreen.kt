package com.example.ui.gallery

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.rememberAsyncImagePainter
import com.example.gallery.GalleryCategory
import com.example.gallery.MediaItem
import com.example.ui.AppScreen
import com.example.ui.CinemaUiState
import com.example.ui.CinemaViewModel
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaCharcoal
import com.example.ui.theme.CinemaDanger
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaOutline
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.CinemaTextMuted
import com.example.ui.theme.CinemaTextSecondary
import com.example.ui.theme.CinemaWhite
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import com.example.ui.theme.HudGlassStrong
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GalleryScreen(
    state: CinemaUiState,
    viewModel: CinemaViewModel
) {
    BackHandler {
        if (state.selectedGalleryItem != null) {
            viewModel.openGalleryItem(null)
        } else {
            viewModel.navigateTo(AppScreen.CAMERA)
        }
    }

    val selected = state.selectedGalleryItem
    if (selected != null) {
        MediaDetailViewer(
            item = selected,
            viewModel = viewModel,
            onBack = { viewModel.openGalleryItem(null) }
        )
        return
    }

    val filteredItems = remember(state.galleryItems, state.galleryCategory) {
        if (state.galleryCategory == GalleryCategory.ALL) {
            state.galleryItems
        } else {
            state.galleryItems.filter { state.galleryCategory in it.tags }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(
                onClick = { viewModel.navigateTo(AppScreen.CAMERA) },
                modifier = Modifier.size(48.dp).testTag("gallery_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Camera",
                    tint = CinemaWhite
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "V60 Cinema Gallery",
                    style = MaterialTheme.typography.headlineSmall,
                    color = CinemaWhite
                )
                Text(
                    text = "${filteredItems.size} items · Movies & Pictures/V60CINEMAPRO",
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaTextSecondary
                )
            }
        }

        // Category Filter Pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 6.dp)
        ) {
            items(GalleryCategory.entries) { cat ->
                val isSel = state.galleryCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isSel) ElectricBlueContainer else CinemaCharcoal)
                        .border(
                            width = 1.dp,
                            color = if (isSel) ElectricBlue else CinemaOutline,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { viewModel.selectGalleryCategory(cat) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("gallery_tab_${cat.name.lowercase()}")
                ) {
                    Text(
                        text = cat.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSel) CinemaWhite else CinemaTextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (filteredItems.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(32.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        tint = CinemaTextMuted,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No Captured Media Yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinemaWhite
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Photos and cinema recordings saved to V60CINEMAPRO will appear here with full codec, FPS, and bitrate metadata.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CinemaTextSecondary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredItems, key = { "${it.isVideo}_${it.id}" }) { item ->
                    GalleryGridTile(
                        item = item,
                        onClick = { viewModel.openGalleryItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryGridTile(
    item: MediaItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var videoThumb by remember(item.uri) { mutableStateOf<Bitmap?>(null) }

    if (item.isVideo) {
        LaunchedEffect(item.uri) {
            videoThumb = loadVideoThumbnail(context, item)
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(CinemaCharcoal)
            .border(1.dp, CinemaOutline.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        if (item.isVideo) {
            val bmp = videoThumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Movie,
                    contentDescription = item.displayName,
                    tint = CinemaTextMuted,
                    modifier = Modifier.align(Alignment.Center).size(30.dp)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = CinemaWhite,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            Image(
                painter = rememberAsyncImagePainter(item.uri),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Badge top-left
        item.badgeText?.let { badge ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ElectricBlue.copy(alpha = 0.9f))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = CinemaWhite,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Duration / Resolution bottom-right
        val footerText = if (item.isVideo && item.durationMs > 0L) {
            formatShortDuration(item.durationMs)
        } else {
            item.resolutionLabel
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = footerText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = CinemaWhite
            )
        }
    }
}

@Composable
private fun MediaDetailViewer(
    item: MediaItem,
    viewModel: CinemaViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showInfoDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var renameInput by remember(item.displayName) {
        mutableStateOf(item.displayName.substringBeforeLast("."))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinemaBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(CinemaSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = CinemaWhite)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = CinemaWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${item.width}×${item.height} · ${formatFileSize(item.sizeBytes)}" +
                        if (item.codec.isNotBlank()) " · ${item.codec}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = CinemaTextSecondary
                )
            }
            IconButton(onClick = { showInfoDialog = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Info, "View Media Technical Info", tint = ElectricBlue)
            }
        }

        // Media viewport
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black)
        ) {
            if (item.isVideo) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(item.uri)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = rememberAsyncImagePainter(item.uri),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Action Bar (Share / Rename / Info / Delete)
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(CinemaSurface)
                .padding(vertical = 8.dp)
        ) {
            MediaActionButton(Icons.Default.Share, "Share") {
                val intent = viewModel.galleryRepo.createShareIntent(item)
                context.startActivity(intent)
            }
            MediaActionButton(Icons.Default.Edit, "Rename") {
                showRenameDialog = true
            }
            MediaActionButton(Icons.Default.Info, "Details") {
                showInfoDialog = true
            }
            MediaActionButton(Icons.Default.Delete, "Delete", tint = CinemaDanger) {
                showDeleteDialog = true
            }
        }
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            containerColor = CinemaCharcoal,
            title = { Text("Technical File Info", color = CinemaWhite) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoRow("File Name", item.displayName)
                    InfoRow("Resolution", "${item.width} × ${item.height}")
                    if (item.isVideo) {
                        InfoRow("Frame Rate", if (item.fps > 0) "${item.fps} FPS" else "Dynamic")
                        InfoRow(
                            "Bitrate",
                            if (item.bitrateBps > 0) "${"%.1f".format(item.bitrateBps / 1_000_000.0)} Mbps" else "Variable"
                        )
                        InfoRow("Duration", formatShortDuration(item.durationMs))
                    }
                    InfoRow("Codec", item.codec.ifBlank { item.mimeType })
                    InfoRow("File Size", formatFileSize(item.sizeBytes))
                    InfoRow("Folder", item.relativePath.ifBlank { "V60CINEMAPRO" })
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("Close", color = ElectricBlue)
                }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = CinemaCharcoal,
            title = { Text("Rename File", color = CinemaWhite) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("New Name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameGalleryItem(item, renameInput)
                    showRenameDialog = false
                }) { Text("Rename", color = ElectricBlue) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = CinemaTextSecondary)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = CinemaCharcoal,
            title = { Text("Delete Media?", color = CinemaWhite) },
            text = {
                Text(
                    "Permanently delete ${item.displayName} from device storage?",
                    color = CinemaTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteGalleryItem(item)
                    showDeleteDialog = false
                }) { Text("Delete", color = CinemaDanger) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = CinemaTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MediaActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = CinemaWhite,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = CinemaTextSecondary)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                value,
                style = MaterialTheme.typography.labelMedium,
                color = CinemaWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = CinemaOutline.copy(alpha = 0.5f))
    }
}

private suspend fun loadVideoThumbnail(context: Context, item: MediaItem): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(item.uri, Size(320, 320), null)
            } else {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, item.uri)
                val frame = retriever.getFrameAtTime(0)
                retriever.release()
                frame
            }
        }.getOrNull()
    }

private fun formatShortDuration(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L)
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "${"%.2f".format(bytes / 1_073_741_824.0)} GB"
    bytes >= 1_048_576L -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}
