package com.example.data.model

import android.net.Uri

enum class DeviceType(val labelId: String) {
    PHONE("Ponsel"),
    TABLET("Tablet"),
    LAPTOP("Laptop"),
    DESKTOP("PC Desktop"),
    WEB("Browser Web");

    companion object {
        fun fromWire(value: String?): DeviceType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PHONE
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("Ikuti Sistem"),
    LIGHT("Terang"),
    DARK("Gelap")
}

enum class TransferDirection(val label: String) {
    SENT("Terkirim"),
    RECEIVED("Diterima")
}

enum class TransferType(val label: String) {
    FILE("File"),
    MEDIA("Media"),
    FOLDER_ITEM("Folder"),
    APK("APK"),
    TEXT("Teks"),
    WEB_DOWNLOAD("Web Unduh"),
    WEB_UPLOAD("Web Unggah")
}

enum class TransferStatus(val label: String) {
    COMPLETED("Selesai"),
    FAILED("Gagal"),
    CANCELLED("Dibatalkan"),
    REJECTED("Ditolak")
}

enum class DiscoverySource(val label: String) {
    MULTICAST("Multicast"),
    MDNS("mDNS"),
    SUBNET_SCAN("Subnet"),
    MANUAL("Manual")
}

data class LanPeer(
    val id: String,
    val alias: String,
    val deviceModel: String,
    val deviceType: DeviceType,
    val ipAddress: String,
    val port: Int,
    val useTls: Boolean = false,
    val pinRequired: Boolean = false,
    val version: String = "1.0",
    val source: DiscoverySource = DiscoverySource.MULTICAST,
    val lastSeenAt: Long = System.currentTimeMillis(),
    val isTrusted: Boolean = false
) {
    val protocol: String get() = if (useTls) "https" else "http"
    val baseUrl: String get() = "$protocol://$ipAddress:$port"
    val hostPort: String get() = "$ipAddress:$port"
}

data class QueuedItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val type: TransferType,
    val uri: Uri? = null,
    val filePath: String? = null,
    val relativePath: String? = null,
    val textContent: String? = null,
    val packageName: String? = null
) {
    val isText: Boolean get() = type == TransferType.TEXT && textContent != null
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val apkPath: String,
    val apkSizeBytes: Long,
    val isSystemApp: Boolean
)

data class IncomingFileMeta(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val relativePath: String? = null,
    val isText: Boolean = false,
    val textContent: String? = null
)

data class IncomingTransferRequest(
    val sessionId: String,
    val senderId: String,
    val senderAlias: String,
    val senderModel: String,
    val senderDeviceType: DeviceType,
    val senderIp: String,
    val senderPort: Int,
    val files: List<IncomingFileMeta>,
    val receivedAt: Long = System.currentTimeMillis()
) {
    val totalSizeBytes: Long get() = files.sumOf { it.sizeBytes }
    val itemCount: Int get() = files.size
}

data class ActiveTransferState(
    val sessionId: String,
    val direction: TransferDirection,
    val peerAlias: String,
    val peerAddress: String,
    val currentFileName: String,
    val currentFileIndex: Int,
    val totalFiles: Int,
    val currentFileBytes: Long,
    val currentFileTotalBytes: Long,
    val totalBytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val phaseLabel: String,
    val isWaitingApproval: Boolean = false,
    val isCancelling: Boolean = false
) {
    val progressFraction: Float
        get() = when {
            isWaitingApproval -> 0f
            totalBytes <= 0L -> if (totalFiles > 0) currentFileIndex.toFloat() / totalFiles else 0f
            else -> (totalBytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        }
    val progressPercent: Int get() = (progressFraction * 100f).toInt()
}

data class LocalNetworkInfo(
    val primaryIp: String?,
    val allIps: List<String> = emptyList(),
    val interfaceLabel: String = "Tidak terhubung",
    val isHotspot: Boolean = false,
    val isConnectedToLan: Boolean = false
) {
    val subnetPrefix: String?
        get() = primaryIp?.let { ip ->
            val lastDot = ip.lastIndexOf('.')
            if (lastDot > 0) ip.substring(0, lastDot + 1) else null
        }
}

data class AppSettings(
    val deviceId: String = "",
    val deviceAlias: String = "Android - Elang Biru",
    val deviceType: DeviceType = DeviceType.PHONE,
    val serverPort: Int = 53317,
    val useTls: Boolean = false,
    val autoAcceptAll: Boolean = false,
    val autoAcceptTrusted: Boolean = true,
    val securityPin: String = "",
    val saveFolderUri: String = "",
    val saveFolderLabel: String = "Download/LanDrop",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val keepScreenOn: Boolean = true,
    val webShareEnabled: Boolean = false,
    val webShareAllowUpload: Boolean = true
) {
    val isPinEnabled: Boolean get() = securityPin.isNotBlank()
}

data class TransferStats(
    val totalCount: Int = 0,
    val sentBytes: Long = 0L,
    val receivedBytes: Long = 0L
)
