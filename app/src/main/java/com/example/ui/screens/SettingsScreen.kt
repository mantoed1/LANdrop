package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.TrustedDeviceEntity
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.ThemeMode
import com.example.ui.components.deviceTypeIcon
import com.example.ui.theme.MonoFontFamily

@Composable
fun SettingsScreen(
    settings: AppSettings,
    boundPort: Int,
    tlsActive: Boolean,
    certFingerprint: String?,
    trustedDevices: List<TrustedDeviceEntity>,
    onBack: () -> Unit,
    onEditIdentity: () -> Unit,
    onUpdatePort: (Int) -> Unit,
    onRestartServer: () -> Unit,
    onToggleTls: (Boolean) -> Unit,
    onConfigurePin: () -> Unit,
    onToggleAutoAcceptAll: (Boolean) -> Unit,
    onToggleAutoAcceptTrusted: (Boolean) -> Unit,
    onToggleTrustedDeviceAuto: (String, Boolean) -> Unit,
    onRemoveTrustedDevice: (String) -> Unit,
    onPickSaveFolder: () -> Unit,
    onResetSaveFolder: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var showPortDialog by remember { mutableStateOf(false) }

    if (showPortDialog) {
        var portText by remember(settings.serverPort) { mutableStateOf(settings.serverPort.toString()) }
        val parsed = portText.toIntOrNull()
        AlertDialog(
            onDismissRequest = { showPortDialog = false },
            title = { Text("Ubah Port Server Lokal") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Port default LanDrop adalah 53317. Gunakan angka antara 1024–65535.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() }.take(5) },
                        label = { Text("Port TCP") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_port_input")
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPortDialog = false }) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsed != null && parsed in 1024..65535) {
                            onUpdatePort(parsed)
                            showPortDialog = false
                        }
                    },
                    enabled = parsed != null && parsed in 1024..65535
                ) {
                    Text("Simpan & Restart")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Identity
        item(key = "sec_identity") {
            SettingsGroup(title = "Identitas Perangkat") {
                SettingsRowClickable(
                    icon = Icons.Rounded.Badge,
                    title = settings.deviceAlias,
                    subtitle = "Jenis: ${settings.deviceType.labelId} • Ketuk untuk mengubah atau acak nama",
                    onClick = onEditIdentity,
                    testTag = "settings_identity_row"
                )
            }
        }

        // Network & Local Server
        item(key = "sec_network") {
            SettingsGroup(title = "Jaringan & Server Lokal") {
                SettingsRowClickable(
                    icon = Icons.Rounded.Router,
                    title = "Port Server Lokal",
                    subtitle = "Konfigurasi: ${settings.serverPort} • Aktif: $boundPort",
                    onClick = { showPortDialog = true },
                    testTag = "settings_port_row"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                SettingsRowClickable(
                    icon = Icons.Rounded.RestartAlt,
                    title = "Mulai Ulang Server & Radar",
                    subtitle = "Segarkan socket HTTP, UDP Multicast, dan mDNS",
                    onClick = onRestartServer,
                    testTag = "settings_restart_server_row"
                )
            }
        }

        // Security & Encryption
        item(key = "sec_security") {
            SettingsGroup(title = "Keamanan & Enkripsi") {
                SettingsRowSwitch(
                    icon = Icons.Rounded.VerifiedUser,
                    title = "Enkripsi HTTPS (TLS Lokal)",
                    subtitle = if (tlsActive) "Aktif — sertifikat self-signed RSA-2048 lokal"
                    else "Nonaktif — HTTP lokal (tercepat & mudah di browser)",
                    checked = settings.useTls,
                    onCheckedChange = onToggleTls,
                    testTag = "settings_tls_switch"
                )
                if (!certFingerprint.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "SHA-256 Sertifikat Perangkat (AndroidKeyStore)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = certFingerprint.take(47) + "…",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                SettingsRowClickable(
                    icon = Icons.Rounded.Lock,
                    title = "PIN Keamanan",
                    subtitle = if (settings.isPinEnabled) "Aktif (${settings.securityPin.length} digit) — ketuk untuk ubah/nonaktifkan"
                    else "Nonaktif — lindungi penerimaan file & Web Share",
                    onClick = onConfigurePin,
                    testTag = "settings_pin_row"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                SettingsRowSwitch(
                    icon = Icons.Rounded.Bolt,
                    title = "Auto-Terima Semua Perangkat",
                    subtitle = "Langsung simpan file masuk tanpa dialog konfirmasi",
                    checked = settings.autoAcceptAll,
                    onCheckedChange = onToggleAutoAcceptAll,
                    testTag = "settings_auto_accept_all_switch"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                SettingsRowSwitch(
                    icon = Icons.Rounded.Shield,
                    title = "Auto-Terima Perangkat Tepercaya",
                    subtitle = "Terima otomatis khusus perangkat di daftar favorit",
                    checked = settings.autoAcceptTrusted,
                    onCheckedChange = onToggleAutoAcceptTrusted,
                    testTag = "settings_auto_accept_trusted_switch"
                )
            }
        }

        // Trusted Devices (SQLite Room)
        item(key = "sec_trusted_header") {
            Text(
                text = "Perangkat Tepercaya (${trustedDevices.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        if (trustedDevices.isEmpty()) {
            item(key = "sec_trusted_empty") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "Belum ada perangkat tepercaya. Ketuk ikon bintang pada perangkat di radar atau centang \"Tandai perangkat tepercaya\" saat menerima file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(trustedDevices, key = { it.deviceId }) { dev ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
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
                            imageVector = deviceTypeIcon(DeviceType.fromWire(dev.deviceType)),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.alias,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${dev.lastKnownIp}:${dev.lastKnownPort}",
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = dev.autoAccept,
                            onCheckedChange = { onToggleTrustedDeviceAuto(dev.deviceId, it) }
                        )
                        IconButton(onClick = { onRemoveTrustedDevice(dev.deviceId) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Hapus ${dev.alias}",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Storage Destination
        item(key = "sec_storage") {
            SettingsGroup(title = "Penyimpanan Lokal") {
                SettingsRowClickable(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Folder Tujuan Default",
                    subtitle = settings.saveFolderLabel,
                    onClick = onPickSaveFolder,
                    testTag = "settings_save_folder_row"
                )
                if (settings.saveFolderUri.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                    TextButton(
                        onClick = onResetSaveFolder,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text("Kembalikan ke default (Download/LanDrop)")
                    }
                }
            }
        }

        // Appearance
        item(key = "sec_appearance") {
            SettingsGroup(title = "Tampilan & Daya") {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LightMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text("Tema Aplikasi", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label, fontSize = 12.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_chip_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                SettingsRowSwitch(
                    icon = Icons.Rounded.ScreenLockPortrait,
                    title = "Layar Tetap Menyala saat Transfer",
                    subtitle = "Mencegah pemutusan Wi-Fi pada transfer multi-GB",
                    checked = settings.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    testTag = "settings_keep_screen_on"
                )
            }
        }

        // Privacy guarantee card
        item(key = "sec_privacy") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "100% Lokal & Privat • v1.0",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "Nol telemetri, nol analitik cloud, nol login. Semua file ditransfer secara streaming (64 KB chunk) langsung melalui jaringan Wi-Fi atau Hotspot lokal Anda.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f)
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRowClickable(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SettingsRowSwitch(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
