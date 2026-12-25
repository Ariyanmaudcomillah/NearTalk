package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entities.TransferHistoryEntity
import com.example.messaging.FastShareHubState
import com.example.messaging.FastShareQueueItem
import com.example.messaging.QueueTransferStatus
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BrandEmerald
import com.example.ui.theme.BrandTeal
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.AppStrings
import com.example.util.ChatFileUtils
import com.example.util.DateTimeUtils
import com.example.util.ShareFileCategory

@Composable
fun FileSelectionStep(
    strings: AppStrings,
    hubState: FastShareHubState,
    onAddPickedUris: (List<Uri>) -> Unit,
    onAddNearTalkApk: () -> Unit,
    onRemoveSelected: (String) -> Unit,
    onClearAll: () -> Unit,
    onChangePeer: () -> Unit,
    onSendNow: () -> Unit,
    wifiRecoveryBanner: (@Composable () -> Unit)? = null,
) {
    val visualMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddPickedUris(uris)
    }

    val docsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddPickedUris(uris)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, BrandEmerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = BrandEmerald.copy(alpha = 0.16f),
                            modifier = Modifier.size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = BrandTeal)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = hubState.selectedPeerName ?: "Select receiver",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = hubState.selectedPeerTransport.ifBlank { "Wi-Fi High-Speed" },
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TextButton(
                            onClick = onChangePeer,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Change", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (wifiRecoveryBanner != null) {
                item { wifiRecoveryBanner() }
            }

            // Cohesive tonal 2x3 category grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ShareCategoryTile(
                            icon = Icons.Rounded.PhotoLibrary,
                            label = strings.sharePickPhotosVideos,
                            highlighted = true,
                            onClick = {
                                visualMediaPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                )
                            },
                            testTag = "pick_photos_videos_btn",
                            modifier = Modifier.weight(1f),
                        )
                        ShareCategoryTile(
                            icon = Icons.Rounded.AudioFile,
                            label = strings.sharePickAudio,
                            highlighted = false,
                            onClick = { docsPicker.launch(arrayOf("audio/*")) },
                            testTag = "pick_audio_btn",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ShareCategoryTile(
                            icon = Icons.Rounded.PictureAsPdf,
                            label = strings.sharePickPdfDocs,
                            highlighted = false,
                            onClick = {
                                docsPicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/*",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.ms-excel",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    ),
                                )
                            },
                            testTag = "pick_pdf_docs_btn",
                            modifier = Modifier.weight(1f),
                        )
                        ShareCategoryTile(
                            icon = Icons.Rounded.Android,
                            label = strings.sharePickApkArchive,
                            highlighted = false,
                            onClick = {
                                docsPicker.launch(
                                    arrayOf(
                                        "application/vnd.android.package-archive",
                                        "application/zip",
                                        "application/x-rar-compressed",
                                        "application/x-7z-compressed",
                                        "application/octet-stream",
                                    ),
                                )
                            },
                            testTag = "pick_apk_zip_btn",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ShareCategoryTile(
                            icon = Icons.Rounded.FolderOpen,
                            label = strings.sharePickAllFiles,
                            highlighted = false,
                            onClick = { docsPicker.launch(arrayOf("*/*")) },
                            testTag = "pick_all_files_btn",
                            modifier = Modifier.weight(1f),
                        )
                        ShareCategoryTile(
                            icon = Icons.Rounded.Send,
                            label = strings.shareAddNearTalkApk,
                            highlighted = true,
                            onClick = onAddNearTalkApk,
                            testTag = "pick_neartalk_apk_btn",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${strings.shareSelectedCountLabel} (${hubState.selectedBasket.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (hubState.selectedBasket.isNotEmpty()) {
                        TextButton(
                            onClick = onClearAll,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text(strings.clearAll, color = CrimsonError)
                        }
                    }
                }
            }

            if (hubState.selectedBasket.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Tap a category above to pick photos, videos, audio, PDFs, APKs, or documents.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            } else {
                items(hubState.selectedBasket, key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = iconForCategory(item.category),
                                        contentDescription = null,
                                        tint = BrandTeal,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.category.name} • ${ChatFileUtils.formatFileSize(item.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onRemoveSelected(item.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }

        Surface(
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${hubState.selectedBasket.size} items",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = ChatFileUtils.formatFileSize(hubState.totalSelectedBytes),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onSendNow,
                    enabled = hubState.selectedBasket.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandTeal,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("fast_share_send_now_btn"),
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.shareSendNowButton, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ShareCategoryTile(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) BrandEmerald.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .height(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (highlighted) BrandTeal else MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (highlighted) androidx.compose.ui.graphics.Color.White else BrandTeal,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun TransferProgressStep(
    strings: AppStrings,
    hubState: FastShareHubState,
    onPauseItem: (String) -> Unit,
    onResumeItem: (String) -> Unit,
    onCancelItem: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onRetryFailed: () -> Unit,
) {
    val totalFraction = if (hubState.batchTotalBytes > 0L) {
        (hubState.batchTransferredBytes.toFloat() / hubState.batchTotalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, BrandEmerald.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${hubState.completedCount}/${hubState.queueItems.size} • ${hubState.selectedPeerName.orEmpty()}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${ChatFileUtils.formatFileSize(hubState.batchTransferredBytes)} / ${ChatFileUtils.formatFileSize(hubState.batchTotalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = ChatFileUtils.formatSpeed(hubState.batchSpeedBytesPerSec),
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = BrandTeal,
                            )
                            Text(
                                text = "ETA ${ChatFileUtils.formatEta(hubState.batchEtaSeconds)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { totalFraction },
                        color = BrandEmerald,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { if (hubState.isBatchPaused) onResumeAll() else onPauseAll() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("batch_pause_resume_btn"),
                        ) {
                            Text(if (hubState.isBatchPaused) strings.shareResumeAll else strings.sharePauseAll, maxLines = 1)
                        }
                        if (hubState.failedCount > 0 && !hubState.isBatchRunning) {
                            Button(
                                onClick = onRetryFailed,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("batch_retry_btn"),
                            ) {
                                Text(strings.shareRetryFailed, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onCancelAll,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("batch_cancel_btn"),
                            ) {
                                Text(strings.shareCancelAll, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        items(hubState.queueItems, key = { it.id }) { item ->
            QueueItemProgressCard(
                item = item,
                strings = strings,
                onPause = { onPauseItem(item.id) },
                onResume = { onResumeItem(item.id) },
                onCancel = { onCancelItem(item.id) },
            )
        }
    }
}

@Composable
private fun QueueItemProgressCard(
    item: FastShareQueueItem,
    strings: AppStrings,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(iconForCategory(item.category), contentDescription = null, tint = BrandTeal)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val statusSub = when {
                        item.status == QueueTransferStatus.COMPLETED ->
                            "${ChatFileUtils.formatFileSize(item.sizeBytes)} • ${strings.shareShaVerifiedBadge}"
                        item.isWaitingApproval ->
                            strings.shareWaitingApproval
                        item.status == QueueTransferStatus.RECOVERING ->
                            item.recoveryNote ?: "Recovering link..."
                        item.status == QueueTransferStatus.FAILED ->
                            item.errorReason ?: "Failed"
                        item.status == QueueTransferStatus.CANCELLED ->
                            "Cancelled"
                        item.status == QueueTransferStatus.PAUSED ->
                            "Paused • ${ChatFileUtils.formatFileSize(item.bytesTransferred)} / ${ChatFileUtils.formatFileSize(item.sizeBytes)}"
                        else ->
                            "${ChatFileUtils.formatFileSize(item.bytesTransferred)} / ${ChatFileUtils.formatFileSize(item.sizeBytes)} • ${ChatFileUtils.formatSpeed(item.speedBytesPerSec)}"
                    }
                    Text(
                        text = statusSub,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = when {
                            item.status == QueueTransferStatus.COMPLETED -> EmeraldSuccess
                            item.isWaitingApproval || item.status == QueueTransferStatus.RECOVERING -> AmberWarning
                            item.status == QueueTransferStatus.FAILED -> CrimsonError
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                when (item.status) {
                    QueueTransferStatus.TRANSFERRING,
                    QueueTransferStatus.RECOVERING,
                    QueueTransferStatus.QUEUED,
                    -> {
                        IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                        IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = CrimsonError)
                        }
                    }
                    QueueTransferStatus.PAUSED -> {
                        IconButton(onClick = onResume, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = BrandTeal)
                        }
                        IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = CrimsonError)
                        }
                    }
                    QueueTransferStatus.COMPLETED -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess)
                    else -> Unit
                }
            }

            if (item.status == QueueTransferStatus.TRANSFERRING ||
                item.status == QueueTransferStatus.PAUSED ||
                item.status == QueueTransferStatus.RECOVERING
            ) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    color = BrandEmerald,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                )
            }
        }
    }
}

@Composable
fun TransferCompletedStep(
    strings: AppStrings,
    hubState: FastShareHubState,
    onOpenFile: (String, String?) -> Unit,
    onSaveToDownloads: (String, String, String?) -> Unit,
    onSendMore: () -> Unit,
    onDone: () -> Unit,
) {
    val completedItems = remember(hubState.queueItems) {
        hubState.queueItems.filter { it.status == QueueTransferStatus.COMPLETED }
    }
    val totalBytes = completedItems.sumOf { it.sizeBytes }
    val avgSpeed = completedItems.map { it.speedBytesPerSec }.filter { it > 0L }.let { list ->
        if (list.isEmpty()) 0L else list.sum() / list.size
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, BrandEmerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().testTag("transfer_completed_summary"),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = BrandEmerald.copy(alpha = 0.16f),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(38.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.shareCompletedTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "${completedItems.size} files • ${ChatFileUtils.formatFileSize(totalBytes)} • ${ChatFileUtils.formatSpeed(avgSpeed)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                        Text(
                            text = strings.shareShaVerifiedBadge,
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldSuccess,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onSendMore,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("completed_send_more_btn"),
                        ) {
                            Text(strings.shareSendMore, maxLines = 1)
                        }
                        Button(
                            onClick = onDone,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandTeal),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("completed_done_btn"),
                        ) {
                            Text(strings.shareDone, maxLines = 1)
                        }
                    }
                }
            }
        }

        items(completedItems, key = { "done_${it.id}" }) { item ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(iconForCategory(item.category), contentDescription = null, tint = BrandTeal)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${ChatFileUtils.formatFileSize(item.sizeBytes)} • ${item.transportLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { onOpenFile(item.localPath, item.mimeType) },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Open")
                    }
                }
            }
        }
    }
}

@Composable
fun TransferHistoryStep(
    strings: AppStrings,
    historyItems: List<TransferHistoryEntity>,
    onOpenFile: (String, String?) -> Unit,
    onSaveToDownloads: (String, String, String?) -> Unit,
    onDeleteItem: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    var filterTab by remember { mutableIntStateOf(0) }
    val filtered = remember(historyItems, filterTab) {
        when (filterTab) {
            1 -> historyItems.filter { it.isOutgoing }
            2 -> historyItems.filter { !it.isOutgoing }
            else -> historyItems
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to strings.shareHistoryAll,
                        1 to strings.shareHistorySent,
                        2 to strings.shareHistoryReceived,
                    ).forEach { (idx, label) ->
                        FilterChip(
                            selected = filterTab == idx,
                            onClick = { filterTab = idx },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BrandTeal,
                                selectedLabelColor = androidx.compose.ui.graphics.Color.White,
                            ),
                        )
                    }
                }
                if (historyItems.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text(strings.clearAll, color = CrimsonError)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = strings.shareHistoryEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (entry.isOutgoing) Icons.Rounded.Upload else Icons.Rounded.Download,
                                contentDescription = null,
                                tint = if (entry.isOutgoing) BrandTeal else EmeraldSuccess,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${if (entry.isOutgoing) "To" else "From"} ${entry.peerName} • ${ChatFileUtils.formatFileSize(entry.sizeBytes)} • ${entry.transportMedium}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (entry.sha256Verified) {
                                Icon(Icons.Rounded.Shield, contentDescription = strings.shareShaVerifiedBadge, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onDeleteItem(entry.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (entry.localPath.isNotBlank() && entry.status == "COMPLETED") {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = DateTimeUtils.formatConversationTime(entry.completedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { onOpenFile(entry.localPath, entry.mimeType) },
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Text("Open")
                                    }
                                    TextButton(
                                        onClick = { onSaveToDownloads(entry.localPath, entry.fileName, entry.mimeType) },
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Text(strings.shareSaveDownloads)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun iconForCategory(category: ShareFileCategory): ImageVector = when (category) {
    ShareFileCategory.IMAGE -> Icons.Rounded.Image
    ShareFileCategory.VIDEO -> Icons.Rounded.VideoLibrary
    ShareFileCategory.AUDIO -> Icons.Rounded.AudioFile
    ShareFileCategory.PDF -> Icons.Rounded.PictureAsPdf
    ShareFileCategory.DOCUMENT -> Icons.Rounded.Description
    ShareFileCategory.APK -> Icons.Rounded.Android
    ShareFileCategory.ARCHIVE -> Icons.Rounded.Archive
    ShareFileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}
