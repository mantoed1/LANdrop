package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ActiveTransferState
import com.example.data.model.AppSettings
import com.example.data.model.LanPeer
import com.example.data.model.LocalNetworkInfo
import com.example.network.LanProtocol
import com.example.ui.components.ActiveTransferBanner
import com.example.ui.components.LocalRadarHeroCard
import com.example.ui.components.PeerCard
import com.example.ui.theme.MonoFontFamily

@Composable
fun ReceiveScreen(
    settings: AppSettings,
    networkInfo: LocalNetworkInfo,
    serverRunning: Boolean,
    boundPort: Int,
    tlsActive: Boolean,
    peers: List<LanPeer>,
    isScanningSubnet: Boolean,
    subnetScanProgress: Float,
    activeTransfer: ActiveTransferState?,
    onEditAlias: () -> Unit,
    onShowQr: () -> Unit,
    onCopyAddress: () -> Unit,
    onToggleAutoAccept: () -> Unit,
    onConfigurePin: () -> Unit,
    onToggleTls: () -> Unit,
    onRescanMulticast: () -> Unit,
    onScanSubnet: () -> Unit,
    onOpenManualConnect: () -> Unit,
    onPeerClick: (LanPeer) -> Unit,
    onToggleTrustPeer: (LanPeer) -> Unit,
    onCancelTransfer: () -> Unit,
    onOpenSaveFolderSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (activeTransfer != null) {
            item(key = "active_transfer") {
                ActiveTransferBanner(
                    state = activeTransfer,
                    onCancel = onCancelTransfer
                )
            }
        }

        if (!networkInfo.isConnectedToLan) {
            item(key = "offline_banner") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hubungkan ke Wi-Fi atau Hotspot",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "LanDrop bekerja 100% lokal tanpa kuota internet. Aktifkan Wi-Fi atau Mobile Hotspot untuk mulai.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        item(key = "radar_hero") {
            LocalRadarHeroCard(
                deviceAlias = settings.deviceAlias,
                deviceType = settings.deviceType,
                networkInfo = networkInfo,
                serverRunning = serverRunning,
                serverPort = boundPort,
                tlsActive = tlsActive,
                pinEnabled = settings.isPinEnabled,
                peers = peers,
                onEditAlias = onEditAlias,
                onShowQr = onShowQr,
                onCopyAddress = onCopyAddress,
                onPeerClick = onPeerClick
            )
        }

        // Quick-access security & reception toggles
        item(key = "quick_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = settings.autoAcceptAll,
                    onClick = onToggleAutoAccept,
                    modifier = Modifier.testTag("chip_auto_accept"),
                    label = { Text("Auto-Terima") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = settings.isPinEnabled,
                    onClick = onConfigurePin,
                    modifier = Modifier.testTag("chip_pin"),
                    label = { Text(if (settings.isPinEnabled) "PIN Aktif" else "Atur PIN") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (settings.isPinEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = tlsActive,
                    onClick = onToggleTls,
                    modifier = Modifier.testTag("chip_tls"),
                    label = { Text(if (tlsActive) "HTTPS (TLS)" else "HTTP Lokal") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        // Compact save destination bar
        item(key = "save_folder_bar") {
            Surface(
                onClick = onOpenSaveFolderSettings,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Simpan ke:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = settings.saveFolderLabel,
                        fontFamily = MonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Ubah",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Discovered Peers section header + fallback controls
        item(key = "peers_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Perangkat di Jaringan (${peers.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "UDP ${LanProtocol.MULTICAST_GROUP}:${LanProtocol.MULTICAST_PORT} • mDNS",
                            fontFamily = MonoFontFamily,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenManualConnect,
                        modifier = Modifier.testTag("receive_manual_ip_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("IP Manual", style = MaterialTheme.typography.labelMedium)
                    }
                }

                AnimatedVisibility(visible = isScanningSubnet) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { subnetScanProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                        Text(
                            text = "Memindai subnet lokal ${(subnetScanProgress * 100).toInt()}%…",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        if (peers.isEmpty()) {
            item(key = "no_peers_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Radar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Belum ada perangkat lain terdeteksi",
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Buka LanDrop di HP atau Laptop lain pada Wi-Fi / Hotspot yang sama. Jika router memblokir multicast, coba Pindai Subnet atau IP Manual.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(
                                onClick = onRescanMulticast,
                                modifier = Modifier.testTag("rescan_multicast_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pindai Ulang")
                            }
                            OutlinedButton(
                                onClick = onScanSubnet,
                                enabled = !isScanningSubnet && networkInfo.isConnectedToLan,
                                modifier = Modifier.testTag("subnet_scan_button")
                            ) {
                                Text(if (isScanningSubnet) "Memindai…" else "Pindai Subnet")
                            }
                        }
                    }
                }
            }
        } else {
            items(peers, key = { it.id }) { peer ->
                PeerCard(
                    peer = peer,
                    actionLabel = "Kirim",
                    onClick = { onPeerClick(peer) },
                    onToggleTrust = { onToggleTrustPeer(peer) }
                )
            }
            item(key = "peer_scan_footer") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRescanMulticast,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pindai Ulang")
                    }
                    OutlinedButton(
                        onClick = onScanSubnet,
                        enabled = !isScanningSubnet && networkInfo.isConnectedToLan,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isScanningSubnet) "Memindai…" else "Pindai Subnet")
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
