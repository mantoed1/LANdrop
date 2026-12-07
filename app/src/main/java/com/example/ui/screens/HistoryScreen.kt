package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.TransferHistoryEntity
import com.example.data.model.TransferDirection
import com.example.data.model.TransferStats
import com.example.data.model.TransferStatus
import com.example.data.model.TransferType
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatFileColor
import com.example.ui.theme.CatFolderColor
import com.example.ui.theme.CatMediaColor
import com.example.ui.theme.CatTextColor
import com.example.ui.theme.MonoFontFamily
import com.example.util.FormatUtils

private enum class HistoryFilter(val label: String) {
    ALL("Semua"),
    RECEIVED("Diterima"),
    SENT("Terkirim"),
    TEXT("Teks"),
    FAILED("Gagal / Ditolak")
}

@Composable
fun HistoryScreen(
    history: List<TransferHistoryEntity>,
    stats: TransferStats,
    onOpenFile: (TransferHistoryEntity) -> Unit,
    onShareFile: (TransferHistoryEntity) -> Unit,
    onCopyText: (String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var showClearDialog by remember { mutableStateOf(false) }

    val filtered = remember(history, searchQuery, activeFilter) {
        history.filter { item ->
            val matchesFilter = when (activeFilter) {
                HistoryFilter.ALL -> true
                HistoryFilter.RECEIVED -> item.direction == TransferDirection.RECEIVED.name
                HistoryFilter.SENT -> item.direction == TransferDirection.SENT.name
                HistoryFilter.TEXT -> item.transferType == TransferType.TEXT.name
                HistoryFilter.FAILED -> item.status != TransferStatus.COMPLETED.name
            }
            val matchesQuery = searchQuery.isBlank() ||
                item.fileName.contains(searchQuery, ignoreCase = true) ||
                item.peerName.contains(searchQuery, ignoreCase = true) ||
                item.textPreview.orEmpty().contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val grouped = remember(filtered) {
        filtered.groupBy { FormatUtils.formatDateGroup(it.timestamp) }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Bersihkan Semua Riwayat?") },
            text = {
                Text("Hanya log database SQLite lokal yang akan dihapus. File asli yang tersimpan di penyimpanan perangkat tetap aman.")
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Batal") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Bersihkan")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary Stats Row from SQLite
        item(key = "history_stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatChipCard(
                    label = "Total Selesai",
                    value = "${stats.totalCount}",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatChipCard(
                    label = "Diterima",
                    value = FormatUtils.formatBytes(stats.receivedBytes),
                    accent = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                StatChipCard(
                    label = "Terkirim",
                    value = FormatUtils.formatBytes(stats.sentBytes),
                    accent = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (history.isNotEmpty()) {
            item(key = "history_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cari file, perangkat, atau teks…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("history_search_input")
                )
            }

            item(key = "history_filters") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryFilter.entries.forEach { f ->
                            FilterChip(
                                selected = activeFilter == f,
                                onClick = { activeFilter = f },
                                label = { Text(f.label) }
                            )
                        }
                    }
                    IconButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier.testTag("history_clear_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Bersihkan semua riwayat",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item(key = "history_empty_illustration") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_history_1796605639775),
                            contentDescription = "Ilustrasi transfer file lokal antar ponsel dan laptop",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(186.dp)
                                .clip(RoundedCornerShape(18.dp))
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Riwayat transfer masih kosong",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Semua file, folder, APK, dan teks yang dikirim atau diterima via LAN & Web Share akan tercatat otomatis di database SQLite lokal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item(key = "history_no_match") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Text(
                        text = "Tidak ada riwayat yang cocok dengan filter atau pencarian.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    )
                }
            }
        } else {
            grouped.forEach { (dateLabel, itemsInGroup) ->
                item(key = "group_$dateLabel") {
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                }
                items(itemsInGroup, key = { it.id }) { entity ->
                    HistoryItemCard(
                        entity = entity,
                        onOpen = { onOpenFile(entity) },
                        onShare = { onShareFile(entity) },
                        onCopyText = { entity.textPreview?.let(onCopyText) },
                        onDelete = { onDeleteItem(entity.id) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatChipCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                fontFamily = MonoFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HistoryItemCard(
    entity: TransferHistoryEntity,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopyText: () -> Unit,
    onDelete: () -> Unit
) {
    val isSent = entity.direction == TransferDirection.SENT.name
    val isText = entity.transferType == TransferType.TEXT.name
    val isOk = entity.status == TransferStatus.COMPLETED.name

    val typeAccent = when (entity.transferType) {
        TransferType.MEDIA.name -> CatMediaColor
        TransferType.FOLDER_ITEM.name -> CatFolderColor
        TransferType.APK.name -> CatApkColor
        TransferType.TEXT.name -> CatTextColor
        else -> CatFileColor
    }
    val typeIcon = when (entity.transferType) {
        TransferType.MEDIA.name -> Icons.Rounded.PermMedia
        TransferType.FOLDER_ITEM.name -> Icons.Rounded.FolderZip
        TransferType.APK.name -> Icons.Rounded.Android
        TransferType.TEXT.name -> Icons.Rounded.Notes
        else -> Icons.Rounded.InsertDriveFile
    }
    val statusColor = when (entity.status) {
        TransferStatus.COMPLETED.name -> MaterialTheme.colorScheme.secondary
        TransferStatus.CANCELLED.name -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }
    val statusLabel = runCatching { TransferStatus.valueOf(entity.status).label }.getOrDefault(entity.status)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(typeAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(typeIcon, contentDescription = null, tint = typeAccent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isSent) Icons.Rounded.Upload else Icons.Rounded.Download,
                            contentDescription = if (isSent) "Terkirim" else "Diterima",
                            tint = if (isSent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "${if (isSent) "Ke" else "Dari"} ${entity.peerName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = statusLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (isText && !entity.textPreview.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = entity.textPreview,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val speedText = if (isOk && !isText && entity.averageSpeedBytesPerSec > 0) {
                    " • ${FormatUtils.formatSpeed(entity.averageSpeedBytesPerSec)}"
                } else ""
                Text(
                    text = "${FormatUtils.formatBytes(entity.fileSizeBytes)}$speedText • ${FormatUtils.formatTimestampShort(entity.timestamp)}",
                    fontFamily = MonoFontFamily,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isText && !entity.textPreview.isNullOrBlank()) {
                        IconButton(onClick = onCopyText, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Salin teks", modifier = Modifier.size(18.dp))
                        }
                    } else if (isOk && !entity.localUri.isNullOrBlank()) {
                        IconButton(onClick = onOpen, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Buka file", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Share, contentDescription = "Bagikan file", modifier = Modifier.size(18.dp))
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Hapus log riwayat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
