package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.TransferType
import com.example.ui.components.ApkPickerBottomSheet
import com.example.ui.components.DeviceQrDialog
import com.example.ui.components.EditIdentityDialog
import com.example.ui.components.IncomingTransferDialog
import com.example.ui.components.ManualConnectDialog
import com.example.ui.components.PinDialog
import com.example.ui.components.TextShareDialog
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ReceiveScreen
import com.example.ui.screens.SendScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WebShareScreen
import com.example.ui.theme.LanDropTheme
import com.example.util.FileHelper
import com.example.viewmodel.AppTab
import com.example.viewmodel.LanDropViewModel
import com.example.viewmodel.PickerTarget

class MainActivity : ComponentActivity() {

    private val viewModel: LanDropViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.handleIncomingShareIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val activeTransfer by viewModel.activeTransfer.collectAsStateWithLifecycle()

            // Keep screen awake during active large transfers if enabled in settings
            val keepOn = settings.keepScreenOn && activeTransfer != null
            DisposableEffect(keepOn) {
                if (keepOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LanDropTheme(themeMode = settings.themeMode) {
                LanDropAppRoot(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshNetworkInfo()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanDropAppRoot(viewModel: LanDropViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val networkInfo by viewModel.networkInfo.collectAsStateWithLifecycle()
    val serverRunning by viewModel.serverRunning.collectAsStateWithLifecycle()
    val boundPort by viewModel.boundPort.collectAsStateWithLifecycle()
    val tlsActive by viewModel.tlsActive.collectAsStateWithLifecycle()
    val certFingerprint by viewModel.certFingerprint.collectAsStateWithLifecycle()
    val peers by viewModel.peers.collectAsStateWithLifecycle()
    val isScanningSubnet by viewModel.isScanningSubnet.collectAsStateWithLifecycle()
    val subnetScanProgress by viewModel.subnetScanProgress.collectAsStateWithLifecycle()
    val sendQueue by viewModel.sendQueue.collectAsStateWithLifecycle()
    val webShareItems by viewModel.webShareItems.collectAsStateWithLifecycle()
    val activeTransfer by viewModel.activeTransfer.collectAsStateWithLifecycle()
    val incomingRequest by viewModel.incomingRequest.collectAsStateWithLifecycle()
    val manualConnecting by viewModel.manualConnecting.collectAsStateWithLifecycle()
    val manualError by viewModel.manualError.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val loadingApps by viewModel.loadingApps.collectAsStateWithLifecycle()
    val pendingPinPeer by viewModel.pendingPinPeer.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val trustedDevices by viewModel.trustedDevices.collectAsStateWithLifecycle()

    // Dialog states
    var showEditIdentity by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showManualConnect by remember { mutableStateOf(false) }
    var showConfigurePin by remember { mutableStateOf(false) }
    var textDialogTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var apkSheetTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var activePickerTarget by remember { mutableStateOf(PickerTarget.SEND_QUEUE) }

    // Snackbar messages
    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Zero-permission Android Photo Picker (Play Policy compliant!)
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addUris(uris, TransferType.MEDIA, activePickerTarget)
        }
    }

    // Zero-permission SAF Multi-file picker
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addUris(uris, TransferType.FILE, activePickerTarget)
        }
    }

    // Zero-permission SAF Folder picker (for sending entire folder)
    val folderSendLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { viewModel.addFolderTree(it, activePickerTarget) }
    }

    // Zero-permission SAF Custom Save Folder picker
    val saveFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri?.let { viewModel.setCustomSaveFolder(it) }
    }

    // Runtime notification permission on Android 13+ for foreground Web Share / large transfer progress
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Foreground service continues even if user denies notification display */ }

    fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun copyToClipboard(text: String, feedback: String) {
        clipboard.setText(AnnotatedString(text))
        viewModel.notifyMessage(feedback)
    }

    // ---- Modal Dialogs & Sheets ----

    incomingRequest?.let { req ->
        IncomingTransferDialog(
            request = req,
            onAccept = { trust -> viewModel.respondToIncomingRequest(accept = true, trustSender = trust) },
            onReject = { viewModel.respondToIncomingRequest(accept = false) }
        )
    }

    if (showEditIdentity) {
        EditIdentityDialog(
            currentAlias = settings.deviceAlias,
            currentType = settings.deviceType,
            onRandomize = { viewModel.generateRandomAliasPreview() },
            onSave = { alias, type ->
                viewModel.updateIdentity(alias, type)
                showEditIdentity = false
            },
            onDismiss = { showEditIdentity = false }
        )
    }

    if (showQrDialog) {
        DeviceQrDialog(
            alias = settings.deviceAlias,
            url = viewModel.currentLocalUrl(),
            pinEnabled = settings.isPinEnabled,
            webShareEnabled = settings.webShareEnabled,
            onCopyUrl = { url -> copyToClipboard(url, "URL disalin: $url") },
            onEnableWebShare = {
                maybeRequestNotificationPermission()
                viewModel.setWebShareEnabled(true)
            },
            onDismiss = { showQrDialog = false }
        )
    }

    if (showManualConnect) {
        ManualConnectDialog(
            defaultPort = settings.serverPort,
            isConnecting = manualConnecting,
            errorMessage = manualError,
            onConnect = { raw, portTxt ->
                viewModel.connectManualPeer(raw, portTxt) {
                    showManualConnect = false
                }
            },
            onDismiss = {
                viewModel.clearManualError()
                showManualConnect = false
            }
        )
    }

    if (showConfigurePin) {
        PinDialog(
            title = "PIN Keamanan Perangkat",
            subtitle = "Jika aktif, pengirim LAN & pengunjung browser Web Share wajib memasukkan PIN ini.",
            initialPin = settings.securityPin,
            allowClear = true,
            onConfirm = { newPin ->
                viewModel.setSecurityPin(newPin)
                showConfigurePin = false
            },
            onDismiss = { showConfigurePin = false }
        )
    }

    pendingPinPeer?.let { targetPeer ->
        PinDialog(
            title = "Masukkan PIN • ${targetPeer.alias}",
            subtitle = "Perangkat tujuan dilindungi PIN keamanan.",
            allowClear = false,
            onConfirm = { entered -> viewModel.submitPinForPendingPeer(entered) },
            onDismiss = { viewModel.dismissPinPrompt() }
        )
    }

    textDialogTarget?.let { tgt ->
        TextShareDialog(
            title = if (tgt == PickerTarget.WEB_SHARE) "Publikasikan Teks ke Browser" else "Kirim Teks / Tautan",
            onConfirm = { txt ->
                viewModel.addTextItem(txt, tgt)
                textDialogTarget = null
            },
            onDismiss = { textDialogTarget = null }
        )
    }

    apkSheetTarget?.let { tgt ->
        ApkPickerBottomSheet(
            apps = installedApps,
            isLoading = loadingApps,
            onConfirm = { chosen ->
                viewModel.addApks(chosen, tgt)
                apkSheetTarget = null
            },
            onDismiss = { apkSheetTarget = null }
        )
    }

    // ---- Adaptive Shell (Bottom NavigationBar on Compact, Side NavigationRail on Medium/Expanded) ----

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        val navItems = listOf(
            NavSpec(AppTab.RECEIVE, Icons.Rounded.Radar, Icons.Outlined.Radar, badgeCount = peers.size),
            NavSpec(AppTab.SEND, Icons.AutoMirrored.Rounded.Send, Icons.Outlined.Send, badgeCount = sendQueue.size),
            NavSpec(AppTab.WEB_SHARE, Icons.Rounded.Language, Icons.Outlined.Language, badgeDot = settings.webShareEnabled),
            NavSpec(AppTab.HISTORY, Icons.Rounded.History, Icons.Outlined.History)
        )

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        if (showSettings) {
                            IconButton(
                                onClick = { viewModel.closeSettings() },
                                modifier = Modifier.testTag("settings_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Kembali"
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .padding(start = 14.dp, end = 4.dp)
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(Color(0xFF06B6D4), Color(0xFF0284C7))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Radar,
                                    contentDescription = null,
                                    tint = Color(0xFF041421),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    title = {
                        if (showSettings) {
                            Text(
                                text = "Pengaturan",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "LanDrop",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = currentTab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        if (!showSettings) {
                            IconButton(
                                onClick = { viewModel.openSettings() },
                                modifier = Modifier.testTag("top_bar_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Buka Pengaturan"
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail && !showSettings) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        navItems.forEach { spec ->
                            val selected = currentTab == spec.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(spec.tab) },
                                modifier = Modifier.testTag("nav_${spec.tab.name.lowercase()}"),
                                icon = { NavIconWithBadge(spec, selected) },
                                label = {
                                    Text(
                                        text = spec.tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !showSettings) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navItems.forEach { spec ->
                            val selected = currentTab == spec.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(spec.tab) },
                                modifier = Modifier.testTag("rail_${spec.tab.name.lowercase()}"),
                                icon = { NavIconWithBadge(spec, selected) },
                                label = { Text(spec.tab.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }

                // Centered responsive container (max 760dp on tablets/foldables)
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth()
                            .widthIn(max = 760.dp)
                    ) {
                        if (showSettings) {
                            SettingsScreen(
                                settings = settings,
                                boundPort = boundPort,
                                tlsActive = tlsActive,
                                certFingerprint = certFingerprint,
                                trustedDevices = trustedDevices,
                                onBack = { viewModel.closeSettings() },
                                onEditIdentity = { showEditIdentity = true },
                                onUpdatePort = { viewModel.updateServerPort(it) },
                                onRestartServer = { viewModel.restartLocalServices(notifyUser = true) },
                                onToggleTls = { viewModel.setUseTls(it) },
                                onConfigurePin = { showConfigurePin = true },
                                onToggleAutoAcceptAll = { viewModel.setAutoAcceptAll(it) },
                                onToggleAutoAcceptTrusted = { viewModel.setAutoAcceptTrusted(it) },
                                onToggleTrustedDeviceAuto = { id, auto -> viewModel.setTrustedDeviceAutoAccept(id, auto) },
                                onRemoveTrustedDevice = { id -> viewModel.removeTrustedDevice(id) },
                                onPickSaveFolder = { saveFolderLauncher.launch(null) },
                                onResetSaveFolder = { viewModel.resetSaveFolder() },
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) }
                            )
                        } else {
                            Crossfade(targetState = currentTab, label = "tab_crossfade") { tab ->
                                when (tab) {
                                    AppTab.RECEIVE -> ReceiveScreen(
                                        settings = settings,
                                        networkInfo = networkInfo,
                                        serverRunning = serverRunning,
                                        boundPort = boundPort,
                                        tlsActive = tlsActive,
                                        peers = peers,
                                        isScanningSubnet = isScanningSubnet,
                                        subnetScanProgress = subnetScanProgress,
                                        activeTransfer = activeTransfer,
                                        onEditAlias = { showEditIdentity = true },
                                        onShowQr = { showQrDialog = true },
                                        onCopyAddress = {
                                            val url = viewModel.currentLocalUrl()
                                            if (url != null) copyToClipboard(url, "Alamat disalin: $url")
                                            else viewModel.notifyMessage("Hubungkan ke Wi-Fi / Hotspot dulu")
                                        },
                                        onToggleAutoAccept = { viewModel.setAutoAcceptAll(!settings.autoAcceptAll) },
                                        onConfigurePin = { showConfigurePin = true },
                                        onToggleTls = { viewModel.setUseTls(!settings.useTls) },
                                        onRescanMulticast = { viewModel.rescanMulticast() },
                                        onScanSubnet = { viewModel.runSubnetScan() },
                                        onOpenManualConnect = {
                                            viewModel.clearManualError()
                                            showManualConnect = true
                                        },
                                        onPeerClick = { peer -> viewModel.onPeerClickedFromReceive(peer) },
                                        onToggleTrustPeer = { peer -> viewModel.toggleTrustPeer(peer) },
                                        onCancelTransfer = { viewModel.cancelActiveTransfer() },
                                        onOpenSaveFolderSettings = { saveFolderLauncher.launch(null) }
                                    )

                                    AppTab.SEND -> SendScreen(
                                        queue = sendQueue,
                                        peers = peers,
                                        activeTransfer = activeTransfer,
                                        isScanningSubnet = isScanningSubnet,
                                        onPickMedia = {
                                            activePickerTarget = PickerTarget.SEND_QUEUE
                                            mediaPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                            )
                                        },
                                        onPickFiles = {
                                            activePickerTarget = PickerTarget.SEND_QUEUE
                                            filePickerLauncher.launch(arrayOf("*/*"))
                                        },
                                        onPickFolder = {
                                            activePickerTarget = PickerTarget.SEND_QUEUE
                                            folderSendLauncher.launch(null)
                                        },
                                        onPickApk = {
                                            apkSheetTarget = PickerTarget.SEND_QUEUE
                                            viewModel.loadInstalledAppsIfNeeded()
                                        },
                                        onAddText = { textDialogTarget = PickerTarget.SEND_QUEUE },
                                        onRemoveQueuedItem = { viewModel.removeSendQueueItem(it) },
                                        onClearQueue = { viewModel.clearSendQueue() },
                                        onSendToPeer = { peer ->
                                            maybeRequestNotificationPermission()
                                            viewModel.sendQueueToPeer(peer)
                                        },
                                        onToggleTrustPeer = { viewModel.toggleTrustPeer(it) },
                                        onShareViaWebMode = {
                                            maybeRequestNotificationPermission()
                                            viewModel.moveSendQueueToWebShare()
                                        },
                                        onOpenManualConnect = {
                                            viewModel.clearManualError()
                                            showManualConnect = true
                                        },
                                        onRescan = { viewModel.rescanMulticast() },
                                        onCancelTransfer = { viewModel.cancelActiveTransfer() }
                                    )

                                    AppTab.WEB_SHARE -> WebShareScreen(
                                        settings = settings,
                                        networkInfo = networkInfo,
                                        boundPort = boundPort,
                                        tlsActive = tlsActive,
                                        webItems = webShareItems,
                                        activeTransfer = activeTransfer,
                                        onToggleWebShare = { enabled ->
                                            if (enabled) maybeRequestNotificationPermission()
                                            viewModel.setWebShareEnabled(enabled)
                                        },
                                        onToggleAllowUpload = { viewModel.setWebShareAllowUpload(it) },
                                        onCopyUrl = { url -> copyToClipboard(url, "URL Web Share disalin: $url") },
                                        onShareUrl = { url ->
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Buka LanDrop Web Share di browser (Wi-Fi sama): $url")
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Bagikan URL Web Share"))
                                        },
                                        onPickMedia = {
                                            activePickerTarget = PickerTarget.WEB_SHARE
                                            mediaPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                            )
                                        },
                                        onPickFiles = {
                                            activePickerTarget = PickerTarget.WEB_SHARE
                                            filePickerLauncher.launch(arrayOf("*/*"))
                                        },
                                        onPickApk = {
                                            apkSheetTarget = PickerTarget.WEB_SHARE
                                            viewModel.loadInstalledAppsIfNeeded()
                                        },
                                        onAddText = { textDialogTarget = PickerTarget.WEB_SHARE },
                                        onRemoveItem = { viewModel.removeWebShareItem(it) },
                                        onClearItems = { viewModel.clearWebShareItems() },
                                        onConfigurePin = { showConfigurePin = true },
                                        onCancelTransfer = { viewModel.cancelActiveTransfer() }
                                    )

                                    AppTab.HISTORY -> HistoryScreen(
                                        history = history,
                                        stats = stats,
                                        onOpenFile = { entity ->
                                            val ok = entity.localUri?.let {
                                                FileHelper.openUri(context, it, entity.mimeType)
                                            } ?: false
                                            if (!ok) viewModel.notifyMessage("File tidak ditemukan atau tidak ada aplikasi pembuka")
                                        },
                                        onShareFile = { entity ->
                                            val ok = entity.localUri?.let {
                                                FileHelper.shareUri(context, it, entity.mimeType, entity.fileName)
                                            } ?: false
                                            if (!ok) viewModel.notifyMessage("Gagal membagikan file")
                                        },
                                        onCopyText = { txt -> copyToClipboard(txt, "Teks disalin ke clipboard") },
                                        onDeleteItem = { viewModel.deleteHistoryItem(it) },
                                        onClearAll = { viewModel.clearAllHistory() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class NavSpec(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0,
    val badgeDot: Boolean = false
)

@Composable
private fun NavIconWithBadge(spec: NavSpec, selected: Boolean) {
    val icon = if (selected) spec.selectedIcon else spec.unselectedIcon
    when {
        spec.badgeCount > 0 -> BadgedBox(
            badge = { Badge { Text(if (spec.badgeCount > 99) "99+" else "${spec.badgeCount}") } }
        ) {
            Icon(icon, contentDescription = spec.tab.label)
        }
        spec.badgeDot -> BadgedBox(
            badge = { Badge(containerColor = MaterialTheme.colorScheme.secondary) }
        ) {
            Icon(icon, contentDescription = spec.tab.label)
        }
        else -> Icon(icon, contentDescription = spec.tab.label)
    }
}
