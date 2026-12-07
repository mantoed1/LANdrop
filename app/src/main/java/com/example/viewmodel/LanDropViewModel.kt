package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.LanDropDatabase
import com.example.data.local.LanDropRepository
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TrustedDeviceEntity
import com.example.data.model.ActiveTransferState
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.DiscoverySource
import com.example.data.model.IncomingTransferRequest
import com.example.data.model.InstalledAppInfo
import com.example.data.model.LanPeer
import com.example.data.model.LocalNetworkInfo
import com.example.data.model.QueuedItem
import com.example.data.model.ThemeMode
import com.example.data.model.TransferDirection
import com.example.data.model.TransferStats
import com.example.data.model.TransferType
import com.example.network.LanDiscoveryManager
import com.example.network.LanHttpServer
import com.example.network.LanProtocol
import com.example.network.LanTransferClient
import com.example.network.SendBatchResult
import com.example.service.TransferForegroundService
import com.example.util.FileHelper
import com.example.util.FormatUtils
import com.example.util.LocalTlsHelper
import com.example.util.NetworkUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class AppTab(val label: String) {
    RECEIVE("Terima"),
    SEND("Kirim"),
    WEB_SHARE("Web Share"),
    HISTORY("Riwayat")
}

enum class PickerTarget {
    SEND_QUEUE,
    WEB_SHARE
}

class LanDropViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val database = LanDropDatabase.getInstance(appContext)
    private val preferences = AppPreferencesRepository(appContext)
    private val repository = LanDropRepository(
        historyDao = database.transferHistoryDao(),
        trustedDao = database.trustedDeviceDao(),
        preferences = preferences
    )

    private val transferClient = LanTransferClient(appContext)

    private val _currentTab = MutableStateFlow(AppTab.RECEIVE)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _networkInfo = MutableStateFlow(NetworkUtils.inspectLocalNetwork(appContext))
    val networkInfo: StateFlow<LocalNetworkInfo> = _networkInfo.asStateFlow()

    private val _serverRunning = MutableStateFlow(false)
    val serverRunning: StateFlow<Boolean> = _serverRunning.asStateFlow()

    private val _boundPort = MutableStateFlow(LanProtocol.DEFAULT_HTTP_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _tlsActive = MutableStateFlow(false)
    val tlsActive: StateFlow<Boolean> = _tlsActive.asStateFlow()

    private val _certFingerprint = MutableStateFlow<String?>(null)
    val certFingerprint: StateFlow<String?> = _certFingerprint.asStateFlow()

    private val _sendQueue = MutableStateFlow<List<QueuedItem>>(emptyList())
    val sendQueue: StateFlow<List<QueuedItem>> = _sendQueue.asStateFlow()

    private val _webShareItems = MutableStateFlow<List<QueuedItem>>(emptyList())
    val webShareItems: StateFlow<List<QueuedItem>> = _webShareItems.asStateFlow()

    private val _activeTransfer = MutableStateFlow<ActiveTransferState?>(null)
    val activeTransfer: StateFlow<ActiveTransferState?> = _activeTransfer.asStateFlow()

    private val _incomingRequest = MutableStateFlow<IncomingTransferRequest?>(null)
    val incomingRequest: StateFlow<IncomingTransferRequest?> = _incomingRequest.asStateFlow()
    private val pendingApprovals = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    private val _manualConnecting = MutableStateFlow(false)
    val manualConnecting: StateFlow<Boolean> = _manualConnecting.asStateFlow()

    private val _manualError = MutableStateFlow<String?>(null)
    val manualError: StateFlow<String?> = _manualError.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _loadingApps = MutableStateFlow(false)
    val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

    private val _pendingPinPeer = MutableStateFlow<LanPeer?>(null)
    val pendingPinPeer: StateFlow<LanPeer?> = _pendingPinPeer.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val history: StateFlow<List<TransferHistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stats: StateFlow<TransferStats> = repository.statsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TransferStats())

    val trustedDevices: StateFlow<List<TrustedDeviceEntity>> = repository.trustedDevicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val discoveryManager = LanDiscoveryManager(
        context = appContext,
        transferClient = transferClient,
        settingsProvider = { _settings.value },
        activePortProvider = { _boundPort.value },
        activeTlsProvider = { _tlsActive.value }
    )

    val peers: StateFlow<List<LanPeer>> = combine(
        discoveryManager.peers,
        trustedDevices
    ) { rawPeers, trusted ->
        val trustedIds = trusted.map { it.deviceId }.toSet()
        rawPeers.map { p -> p.copy(isTrusted = p.id in trustedIds) }
            .sortedWith(compareByDescending<LanPeer> { it.isTrusted }.thenBy { it.alias.lowercase() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isScanningSubnet: StateFlow<Boolean> = discoveryManager.isScanningSubnet
    val subnetScanProgress: StateFlow<Float> = discoveryManager.subnetScanProgress

    private val httpServer = LanHttpServer(
        context = appContext,
        settingsProvider = { _settings.value },
        webShareItemsProvider = { _webShareItems.value },
        isTrustedDeviceCheck = { senderId -> repository.isDeviceTrustedForAutoAccept(senderId) },
        onIncomingRequestPrompt = { req, deferred ->
            pendingApprovals[req.sessionId] = deferred
            _incomingRequest.value = req
        },
        onRequestDismissed = { sessionId ->
            pendingApprovals.remove(sessionId)
            if (_incomingRequest.value?.sessionId == sessionId) {
                _incomingRequest.value = null
            }
        },
        onProgressUpdate = { state ->
            _activeTransfer.value = state
            syncForegroundNotification(state)
        },
        onHistoryRecorded = { entity ->
            repository.recordHistory(entity)
        },
        onToastEvent = { msg ->
            _messages.tryEmit(msg)
        }
    )

    private var sendJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        registerNetworkWatcher()
        viewModelScope.launch {
            val initial = preferences.ensureInitialized()
            _settings.value = initial
            launch(Dispatchers.IO) {
                _certFingerprint.value = LocalTlsHelper.getFingerprintOrNull()
            }
            restartLocalServices(initial.serverPort, initial.useTls)

            repository.settingsFlow.collect { updated ->
                val previous = _settings.value
                _settings.value = updated
                val needServerRestart = previous.deviceId.isNotBlank() &&
                    (previous.serverPort != updated.serverPort || previous.useTls != updated.useTls)
                if (needServerRestart) {
                    restartLocalServices(updated.serverPort, updated.useTls)
                } else if (previous.deviceAlias != updated.deviceAlias ||
                    previous.deviceType != updated.deviceType ||
                    previous.securityPin != updated.securityPin
                ) {
                    discoveryManager.sendBurstAnnouncement(viewModelScope)
                }
                if (previous.webShareEnabled != updated.webShareEnabled) {
                    syncForegroundNotification(_activeTransfer.value)
                }
            }
        }
    }

    private fun registerNetworkWatcher() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = refreshNetworkInfo()
                override fun onLost(network: Network) = refreshNetworkInfo()
                override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) = refreshNetworkInfo()
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    fun refreshNetworkInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            _networkInfo.value = NetworkUtils.inspectLocalNetwork(appContext)
        }
    }

    fun restartLocalServices(
        port: Int = _settings.value.serverPort,
        useTls: Boolean = _settings.value.useTls,
        notifyUser: Boolean = false
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _networkInfo.value = NetworkUtils.inspectLocalNetwork(appContext)
            val result = httpServer.start(viewModelScope, port, useTls)
            _serverRunning.value = result.running
            _boundPort.value = result.boundPort
            _tlsActive.value = result.tlsActive
            if (result.certFingerprint != null) {
                _certFingerprint.value = result.certFingerprint
            }
            if (result.errorMessage != null) {
                _messages.tryEmit(result.errorMessage)
            } else if (notifyUser && result.running) {
                _messages.tryEmit("Server lokal aktif di port ${result.boundPort}")
            }
            if (result.running) {
                discoveryManager.start(viewModelScope)
            }
        }
    }

    // ---- Navigation ----

    fun selectTab(tab: AppTab) {
        _showSettings.value = false
        _currentTab.value = tab
        if (tab == AppTab.RECEIVE || tab == AppTab.WEB_SHARE) {
            refreshNetworkInfo()
        }
    }

    fun openSettings() {
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    // ---- Incoming Transfer Authorization ----

    fun respondToIncomingRequest(accept: Boolean, trustSender: Boolean = false) {
        val req = _incomingRequest.value ?: return
        _incomingRequest.value = null
        if (accept && trustSender && req.senderId.isNotBlank()) {
            viewModelScope.launch {
                repository.trustSender(
                    deviceId = req.senderId,
                    alias = req.senderAlias,
                    model = req.senderModel,
                    deviceType = req.senderDeviceType.name,
                    ip = req.senderIp,
                    port = req.senderPort
                )
                _messages.tryEmit("${req.senderAlias} ditambahkan ke Perangkat Tepercaya")
            }
        }
        pendingApprovals.remove(req.sessionId)?.complete(accept)
    }

    // ---- Discovery & Manual Fallback ----

    fun rescanMulticast() {
        refreshNetworkInfo()
        discoveryManager.sendBurstAnnouncement(viewModelScope)
        _messages.tryEmit("Memindai perangkat di jaringan lokal…")
    }

    fun runSubnetScan() {
        refreshNetworkInfo()
        discoveryManager.runSubnetScan(viewModelScope, _settings.value.serverPort) { found ->
            val msg = if (found > 0) "Ditemukan $found perangkat pada subnet lokal"
            else "Pemindaian subnet selesai — tidak ada perangkat baru ditemukan"
            _messages.tryEmit(msg)
        }
    }

    fun clearManualError() {
        _manualError.value = null
    }

    fun connectManualPeer(rawInput: String, portText: String, onSuccess: (LanPeer) -> Unit) {
        val defaultPort = portText.toIntOrNull()?.takeIf { it in 1024..65535 } ?: _settings.value.serverPort
        val parsed = FormatUtils.parseIpAndPort(rawInput, defaultPort)
        if (parsed == null) {
            _manualError.value = "Format IP atau port tidak valid (contoh: 192.168.1.15)."
            return
        }
        val (host, port) = parsed
        _manualConnecting.value = true
        _manualError.value = null
        viewModelScope.launch {
            val peer = transferClient.probePeer(host, port, DiscoverySource.MANUAL, timeoutMs = 2500L)
            _manualConnecting.value = false
            if (peer == null) {
                _manualError.value = "Perangkat $host:$port tidak merespons. Pastikan LanDrop terbuka di Wi-Fi yang sama."
            } else {
                discoveryManager.addOrUpdatePeer(peer)
                _messages.tryEmit("Terhubung ke ${peer.alias} ($host:$port)")
                onSuccess(peer)
            }
        }
    }

    fun toggleTrustPeer(peer: LanPeer) {
        viewModelScope.launch {
            if (peer.isTrusted) {
                repository.removeTrustedDevice(peer.id)
                _messages.tryEmit("${peer.alias} dihapus dari tepercaya")
            } else {
                repository.trustPeer(peer, autoAccept = true)
                _messages.tryEmit("${peer.alias} ditandai tepercaya (Auto-Terima)")
            }
        }
    }

    // ---- Staging Items (Media, Files, Folder, APK, Text, Share Intent) ----

    fun addUris(uris: List<Uri>, typeHint: TransferType, target: PickerTarget) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val resolved = uris.mapNotNull { uri ->
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                FileHelper.queryQueuedItemFromUri(appContext, uri, typeHint)
            }
            if (resolved.isNotEmpty()) {
                appendToTarget(resolved, target)
                _messages.tryEmit("${resolved.size} item ditambahkan")
            }
        }
    }

    fun addFolderTree(treeUri: Uri, target: PickerTarget) {
        viewModelScope.launch(Dispatchers.IO) {
            val items = FileHelper.collectFolderItems(appContext, treeUri)
            if (items.isEmpty()) {
                _messages.tryEmit("Folder kosong atau tidak dapat dibaca")
            } else {
                appendToTarget(items, target)
                _messages.tryEmit("${items.size} file dari folder ditambahkan")
            }
        }
    }

    fun loadInstalledAppsIfNeeded() {
        if (_loadingApps.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _loadingApps.value = true
            _installedApps.value = FileHelper.loadLaunchableApps(appContext)
            _loadingApps.value = false
        }
    }

    fun addApks(apps: List<InstalledAppInfo>, target: PickerTarget) {
        if (apps.isEmpty()) return
        val items = apps.map { app ->
            val safeName = FormatUtils.sanitizeFileName("${app.appName}_v${app.versionName}.apk")
            QueuedItem(
                id = UUID.randomUUID().toString(),
                name = safeName,
                sizeBytes = app.apkSizeBytes,
                mimeType = "application/vnd.android.package-archive",
                type = TransferType.APK,
                filePath = app.apkPath,
                packageName = app.packageName
            )
        }
        appendToTarget(items, target)
        _messages.tryEmit("${items.size} APK siap dikirim")
    }

    fun addTextItem(text: String, target: PickerTarget) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val title = cleaned.lineSequence().firstOrNull()?.take(42)?.ifBlank { "Pesan Teks" } ?: "Pesan Teks"
        val item = QueuedItem(
            id = UUID.randomUUID().toString(),
            name = title,
            sizeBytes = cleaned.toByteArray(Charsets.UTF_8).size.toLong(),
            mimeType = "text/plain",
            type = TransferType.TEXT,
            textContent = cleaned
        )
        appendToTarget(listOf(item), target)
        _messages.tryEmit("Teks ditambahkan ke ${if (target == PickerTarget.WEB_SHARE) "Web Share" else "antrean kirim"}")
    }

    private fun appendToTarget(items: List<QueuedItem>, target: PickerTarget) {
        when (target) {
            PickerTarget.SEND_QUEUE -> _sendQueue.value = _sendQueue.value + items
            PickerTarget.WEB_SHARE -> _webShareItems.value = _webShareItems.value + items
        }
    }

    fun removeSendQueueItem(id: String) {
        _sendQueue.value = _sendQueue.value.filterNot { it.id == id }
    }

    fun clearSendQueue() {
        _sendQueue.value = emptyList()
    }

    fun removeWebShareItem(id: String) {
        _webShareItems.value = _webShareItems.value.filterNot { it.id == id }
    }

    fun clearWebShareItems() {
        _webShareItems.value = emptyList()
    }

    fun moveSendQueueToWebShare() {
        val queued = _sendQueue.value
        if (queued.isNotEmpty()) {
            val existingIds = _webShareItems.value.map { it.id }.toSet()
            _webShareItems.value = _webShareItems.value + queued.filterNot { it.id in existingIds }
        }
        setWebShareEnabled(true)
        selectTab(AppTab.WEB_SHARE)
        _messages.tryEmit("Web Share diaktifkan dengan ${_webShareItems.value.size} item")
    }

    fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        when (action) {
            Intent.ACTION_SEND -> {
                val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (streamUri != null) {
                    addUris(listOf(streamUri), TransferType.FILE, PickerTarget.SEND_QUEUE)
                    selectTab(AppTab.SEND)
                } else if (!sharedText.isNullOrBlank()) {
                    addTextItem(sharedText, PickerTarget.SEND_QUEUE)
                    selectTab(AppTab.SEND)
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
                if (uris.isNotEmpty()) {
                    addUris(uris, TransferType.FILE, PickerTarget.SEND_QUEUE)
                    selectTab(AppTab.SEND)
                }
            }
        }
    }

    // ---- Sending Files ----

    fun onPeerClickedFromReceive(peer: LanPeer) {
        if (_sendQueue.value.isNotEmpty()) {
            sendQueueToPeer(peer)
        } else {
            selectTab(AppTab.SEND)
            _messages.tryEmit("Pilih file untuk dikirim ke ${peer.alias}")
        }
    }

    fun sendQueueToPeer(peer: LanPeer, pin: String? = null) {
        val items = _sendQueue.value
        if (items.isEmpty()) {
            _messages.tryEmit("Pilih minimal 1 file, folder, APK, atau teks terlebih dahulu")
            return
        }
        if (_activeTransfer.value != null) {
            _messages.tryEmit("Tunggu transfer yang sedang berjalan selesai atau batalkan dulu")
            return
        }
        if (peer.pinRequired && pin.isNullOrBlank()) {
            _pendingPinPeer.value = peer
            return
        }

        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            val result = transferClient.sendItems(
                peer = peer,
                items = items,
                settings = _settings.value,
                activeServerPort = _boundPort.value,
                pin = pin,
                onProgress = { st ->
                    _activeTransfer.value = st
                    syncForegroundNotification(st)
                },
                onRecordHistory = { entity ->
                    repository.recordHistory(entity)
                }
            )
            when (result) {
                is SendBatchResult.Success -> {
                    _sendQueue.value = emptyList()
                    _messages.tryEmit("Berhasil mengirim ${result.count} item ke ${peer.alias}")
                }
                SendBatchResult.PinRequired -> {
                    _pendingPinPeer.value = peer
                    _messages.tryEmit("${peer.alias} memerlukan PIN keamanan")
                }
                SendBatchResult.Rejected -> {
                    _messages.tryEmit("Transfer ditolak oleh ${peer.alias}")
                }
                SendBatchResult.Cancelled -> {
                    _messages.tryEmit("Transfer dibatalkan")
                }
                is SendBatchResult.Error -> {
                    _messages.tryEmit(result.message)
                }
            }
        }
    }

    fun dismissPinPrompt() {
        _pendingPinPeer.value = null
    }

    fun submitPinForPendingPeer(pin: String) {
        val target = _pendingPinPeer.value ?: return
        _pendingPinPeer.value = null
        sendQueueToPeer(target, pin = pin)
    }

    fun cancelActiveTransfer() {
        val current = _activeTransfer.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            if (current.direction == TransferDirection.SENT) {
                transferClient.cancelOngoing()
            } else {
                httpServer.cancelSession(current.sessionId)
            }
            withContext(Dispatchers.Main) {
                _activeTransfer.value = null
                syncForegroundNotification(null)
            }
        }
    }

    // ---- History & Trusted Devices ----

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAllHistory()
            _messages.tryEmit("Riwayat transfer dibersihkan")
        }
    }

    fun setTrustedDeviceAutoAccept(deviceId: String, autoAccept: Boolean) {
        viewModelScope.launch { repository.setTrustedAutoAccept(deviceId, autoAccept) }
    }

    fun removeTrustedDevice(deviceId: String) {
        viewModelScope.launch { repository.removeTrustedDevice(deviceId) }
    }

    // ---- Settings ----

    fun updateIdentity(alias: String, type: DeviceType) {
        viewModelScope.launch {
            preferences.setDeviceAlias(alias)
            preferences.setDeviceType(type)
            _messages.tryEmit("Identitas diperbarui: $alias")
        }
    }

    fun generateRandomAliasPreview(): String = AppPreferencesRepository.generateFriendlyAlias()

    fun updateServerPort(port: Int) {
        viewModelScope.launch { preferences.setServerPort(port) }
    }

    fun setUseTls(enabled: Boolean) {
        viewModelScope.launch { preferences.setUseTls(enabled) }
    }

    fun setAutoAcceptAll(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoAcceptAll(enabled) }
    }

    fun setAutoAcceptTrusted(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoAcceptTrusted(enabled) }
    }

    fun setSecurityPin(pin: String) {
        viewModelScope.launch {
            preferences.setSecurityPin(pin)
            _messages.tryEmit(if (pin.isBlank()) "PIN keamanan dinonaktifkan" else "PIN keamanan diaktifkan")
        }
    }

    fun setCustomSaveFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { appContext.contentResolver.takePersistableUriPermission(treeUri, flags) }
            val label = FileHelper.resolveTreeFolderLabel(appContext, treeUri)
            preferences.setSaveFolder(treeUri.toString(), label)
            _messages.tryEmit("Folder tujuan diubah ke $label")
        }
    }

    fun resetSaveFolder() {
        viewModelScope.launch {
            preferences.resetSaveFolder()
            _messages.tryEmit("Folder tujuan dikembalikan ke Download/LanDrop")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { preferences.setKeepScreenOn(enabled) }
    }

    fun setWebShareEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setWebShareEnabled(enabled) }
    }

    fun setWebShareAllowUpload(allow: Boolean) {
        viewModelScope.launch { preferences.setWebShareAllowUpload(allow) }
    }

    fun notifyMessage(message: String) {
        _messages.tryEmit(message)
    }

    fun currentLocalUrl(): String? {
        val ip = _networkInfo.value.primaryIp ?: return null
        val scheme = if (_tlsActive.value) "https" else "http"
        return "$scheme://$ip:${_boundPort.value}"
    }

    private fun syncForegroundNotification(transfer: ActiveTransferState?) {
        val webOn = _settings.value.webShareEnabled
        when {
            transfer != null -> {
                val pct = if (transfer.isWaitingApproval) -1 else transfer.progressPercent
                val body = if (transfer.isWaitingApproval) {
                    transfer.phaseLabel
                } else {
                    "${transfer.currentFileName} • ${transfer.progressPercent}% (${FormatUtils.formatSpeed(transfer.speedBytesPerSec)})"
                }
                TransferForegroundService.updateOrStart(
                    context = appContext,
                    title = if (transfer.direction == TransferDirection.SENT) "Mengirim via LanDrop" else "Menerima via LanDrop",
                    body = body,
                    progress = pct
                )
            }
            webOn -> {
                val url = currentLocalUrl() ?: "Port ${_boundPort.value}"
                TransferForegroundService.updateOrStart(
                    context = appContext,
                    title = "LanDrop Web Share Aktif",
                    body = "Buka $url di browser PC/HP",
                    progress = -1
                )
            }
            else -> TransferForegroundService.stop(appContext)
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkCallback?.let { cb ->
            runCatching {
                val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
        transferClient.cancelOngoing()
        discoveryManager.stop()
        httpServer.stop()
        TransferForegroundService.stop(appContext)
    }
}
