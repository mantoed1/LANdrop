package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.ActiveTransferState
import com.example.data.model.LanPeer
import com.example.data.model.QueuedItem
import com.example.data.model.TransferType
import com.example.ui.components.ActiveTransferBanner
import com.example.ui.components.PeerCard
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatFileColor
import com.example.ui.theme.CatFolderColor
import com.example.ui.theme.CatMediaColor
import com.example.ui.theme.CatTextColor
import com.example.ui.theme.MonoFontFamily
import com.example.util.FormatUtils

@Composable
fun SendScreen(
    queue: List<QueuedItem>,
    peers: List<LanPeer>,
    activeTransfer: ActiveTransferState?,
    isScanningSubnet: Boolean,
    onPickMedia: () -> Unit,
    onPickFiles: () -> Unit,
    onPickFolder: () -> Unit,
    onPickApk: () -> Unit,
    onAddText: () -> Unit,
    onRemoveQueuedItem: (String) -> Unit,
    onClearQueue: () -> Unit,
    onSendToPeer: (LanPeer) -> Unit,
    onToggleTrustPeer: (LanPeer) -> Unit,
    onShareViaWebMode: () -> Unit,
    onOpenManualConnect: () -> Unit,
    onRescan: () -> Unit,
    onCancelTransfer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalBytes = queue.sumOf { it.sizeBytes }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (activeTransfer != null) {
            item(key = "send_active_banner") {
                ActiveTransferBanner(state = activeTransfer, onCancel = onCancelTransfer)
            }
        }

        item(key = "picker_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column {
                    Text(
                        text = "Pilih Konten untuk Dikirim",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Dikirim bit-per-bit sesuai aslinya • Tanpa kompresi & batas ukuran",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Asymmetric 2 + 3 tactile picker grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PickerTileLarge(
                        title = "Foto & Video",
                        subtitle = "Resolusi asli RAW/4K",
                        icon = Icons.Rounded.PermMedia,
                        accent = CatMediaColor,
                        onClick = onPickMedia,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_media_button")
                    )
                    PickerTileLarge(
                        title = "File & Dokumen",
                        subtitle = "Tunggal atau batch",
                        icon = Icons.Rounded.Description,
                        accent = CatFileColor,
                        onClick = onPickFiles,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_files_button")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PickerTileCompact(
                        title = "Folder",
                        icon = Icons.Rounded.FolderZip,
                        accent = CatFolderColor,
                        onClick = onPickFolder,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_folder_button")
                    )
                    PickerTileCompact(
                        title = "Aplikasi APK",
                        icon = Icons.Rounded.Android,
                        accent = CatApkColor,
                        onClick = onPickApk,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_apk_button")
                    )
                    PickerTileCompact(
                        title = "Teks / Link",
                        icon = Icons.Rounded.Notes,
                        accent = CatTextColor,
                        onClick = onAddText,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_text_button")
                    )
                }
            }
        }

        // Staged Queue
        item(key = "queue_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Antrean Kirim",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (queue.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${queue.size} item • ${FormatUtils.formatBytes(totalBytes)}",
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                if (queue.isNotEmpty()) {
                    TextButton(
                        onClick = onClearQueue,
                        modifier = Modifier.testTag("clear_queue_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kosongkan")
                    }
                }
            }
        }

        if (queue.isEmpty()) {
            item(key = "queue_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "Belum ada item dipilih. Ketuk salah satu kategori di atas, atau bagikan langsung dari Galeri / File Manager ke LanDrop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        } else {
            items(queue, key = { it.id }) { item ->
                QueuedItemRow(
                    item = item,
                    onRemove = { onRemoveQueuedItem(item.id) }
                )
            }

            item(key = "web_share_shortcut") {
                FilledTonalButton(
                    onClick = onShareViaWebMode,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("send_to_web_share_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Bagikan ${queue.size} item via Browser (Web Share)")
                }
            }
        }

        // Target Peer List
        item(key = "targets_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pilih Perangkat Tujuan",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onRescan, modifier = Modifier.testTag("send_rescan_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Pindai ulang perangkat")
                    }
                    OutlinedButton(
                        onClick = onOpenManualConnect,
                        modifier = Modifier.testTag("send_manual_ip_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("IP Manual", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (peers.isEmpty()) {
            item(key = "send_no_peers") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isScanningSubnet) "Sedang memindai subnet lokal…" else "Belum ada perangkat penerima di radar",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Jika perangkat tujuan tidak menginstal LanDrop (misal PC kantor), gunakan tombol Bagikan via Browser di atas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenManualConnect,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Masukkan IP Tujuan")
                        }
                    }
                }
            }
        } else {
            items(peers, key = { "send_${it.id}" }) { peer ->
                PeerCard(
                    peer = peer,
                    actionLabel = if (queue.isEmpty()) "Pilih" else "Kirim",
                    onClick = { onSendToPeer(peer) },
                    onToggleTrust = { onToggleTrustPeer(peer) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PickerTileLarge(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(104.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PickerTileCompact(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(82.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun QueuedItemRow(
    item: QueuedItem,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (item.type) {
        TransferType.MEDIA -> CatMediaColor
        TransferType.FOLDER_ITEM -> CatFolderColor
        TransferType.APK -> CatApkColor
        TransferType.TEXT -> CatTextColor
        else -> CatFileColor
    }
    val isImage = item.mimeType.startsWith("image/") && item.uri != null

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isImage) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                val icon = when {
                    item.isText -> Icons.Rounded.Notes
                    item.type == TransferType.APK -> Icons.Rounded.Android
                    item.type == TransferType.FOLDER_ITEM -> Icons.Rounded.FolderZip
                    item.mimeType.startsWith("video/") -> Icons.Rounded.VideoFile
                    else -> Icons.Rounded.InsertDriveFile
                }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.relativePath ?: item.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.isText) {
                        item.textContent.orEmpty().replace('\n', ' ').take(60)
                    } else {
                        "${FormatUtils.formatBytes(item.sizeBytes)} • ${item.type.label}"
                    },
                    fontFamily = if (item.isText) MaterialTheme.typography.bodySmall.fontFamily else MonoFontFamily,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Hapus ${item.name}",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
