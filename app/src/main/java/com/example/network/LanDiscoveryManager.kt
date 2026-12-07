package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.data.local.AppPreferencesRepository
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.DiscoverySource
import com.example.data.model.LanPeer
import com.example.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

/**
 * Dual-protocol automatic local network discovery:
 * 1) UDP Multicast on 224.0.0.167:53317 with WifiManager.MulticastLock
 * 2) Android NSD (mDNS / _landrop._tcp.)
 * 3) On-demand concurrent /24 subnet HTTP fallback scan for routers blocking multicast
 */
class LanDiscoveryManager(
    private val context: Context,
    private val transferClient: LanTransferClient,
    private val settingsProvider: () -> AppSettings,
    private val activePortProvider: () -> Int,
    private val activeTlsProvider: () -> Boolean
) {
    private val peersMap = ConcurrentHashMap<String, LanPeer>()
    private val _peers = MutableStateFlow<List<LanPeer>>(emptyList())
    val peers: StateFlow<List<LanPeer>> = _peers.asStateFlow()

    private val _isScanningSubnet = MutableStateFlow(false)
    val isScanningSubnet: StateFlow<Boolean> = _isScanningSubnet.asStateFlow()

    private val _subnetScanProgress = MutableStateFlow(0f)
    val subnetScanProgress: StateFlow<Float> = _subnetScanProgress.asStateFlow()

    private var scopeJob: Job? = null
    private var multicastSocket: MulticastSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var subnetScanJob: Job? = null

    fun start(parentScope: CoroutineScope) {
        stop()
        acquireMulticastLock()
        val job = parentScope.launch(Dispatchers.IO) {
            launch { runMulticastListener() }
            launch { runPeriodicAnnouncer() }
            launch { runPeerPruner() }
        }
        scopeJob = job
        startNsd()
    }

    fun stop() {
        subnetScanJob?.cancel()
        subnetScanJob = null
        scopeJob?.cancel()
        scopeJob = null
        runCatching { multicastSocket?.close() }
        multicastSocket = null
        stopNsd()
        releaseMulticastLock()
    }

    fun sendBurstAnnouncement(parentScope: CoroutineScope) {
        parentScope.launch(Dispatchers.IO) {
            repeat(3) {
                sendMulticastPacket(isAnnouncement = true)
                delay(220)
            }
        }
    }

    fun addOrUpdatePeer(peer: LanPeer) {
        val myId = settingsProvider().deviceId
        if (peer.id.isNotBlank() && peer.id == myId) return
        val existing = peersMap[peer.id]
        val merged = if (existing != null && existing.source == DiscoverySource.MANUAL && peer.source != DiscoverySource.MANUAL) {
            peer.copy(isTrusted = existing.isTrusted)
        } else {
            peer.copy(isTrusted = existing?.isTrusted ?: peer.isTrusted)
        }
        peersMap[peer.id] = merged
        publishPeers()
    }

    fun removePeer(peerId: String) {
        peersMap.remove(peerId)
        publishPeers()
    }

    /**
     * Fallback HTTP quick-scan across the active /24 subnet when campus/office routers block multicast.
     */
    fun runSubnetScan(parentScope: CoroutineScope, port: Int, onFinished: (foundCount: Int) -> Unit) {
        if (_isScanningSubnet.value) return
        val netInfo = NetworkUtils.inspectLocalNetwork(context)
        val prefix = netInfo.subnetPrefix
        val myIp = netInfo.primaryIp
        if (prefix == null || myIp == null) {
            onFinished(0)
            return
        }

        subnetScanJob?.cancel()
        subnetScanJob = parentScope.launch(Dispatchers.IO) {
            _isScanningSubnet.value = true
            _subnetScanProgress.value = 0f
            var found = 0
            try {
                val hosts = (1..254).map { "$prefix$it" }.filter { it != myIp }
                val semaphore = Semaphore(28)
                var completed = 0
                coroutineScope {
                    hosts.map { ip ->
                        async {
                            semaphore.withPermit {
                                val peer = transferClient.probePeer(
                                    host = ip,
                                    port = port,
                                    source = DiscoverySource.SUBNET_SCAN,
                                    timeoutMs = 380L
                                )
                                if (peer != null && peer.id != settingsProvider().deviceId) {
                                    addOrUpdatePeer(peer)
                                    synchronized(this@LanDiscoveryManager) { found++ }
                                }
                                synchronized(this@LanDiscoveryManager) {
                                    completed++
                                    _subnetScanProgress.value = completed.toFloat() / hosts.size
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                _isScanningSubnet.value = false
                _subnetScanProgress.value = 1f
                onFinished(found)
            }
        }
    }

    private suspend fun runMulticastListener() {
        while (true) {
            val socket = runCatching {
                MulticastSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 2500
                    bind(InetSocketAddress(LanProtocol.MULTICAST_PORT))
                    val group = InetAddress.getByName(LanProtocol.MULTICAST_GROUP)
                    val iface: NetworkInterface? = NetworkUtils.findBestMulticastInterface()
                    if (iface != null) {
                        runCatching {
                            joinGroup(InetSocketAddress(group, LanProtocol.MULTICAST_PORT), iface)
                        }.onFailure {
                            @Suppress("DEPRECATION")
                            joinGroup(group)
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        joinGroup(group)
                    }
                }
            }.getOrNull()

            if (socket == null) {
                delay(3000)
                continue
            }
            multicastSocket = socket

            val buffer = ByteArray(4096)
            try {
                while (!socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: java.net.SocketTimeoutException) {
                        continue
                    }
                    val senderIp = packet.address?.hostAddress ?: continue
                    val payload = String(packet.data, packet.offset, packet.length, Charsets.UTF_8)
                    handleIncomingPacket(payload, senderIp)
                }
            } catch (_: Exception) {
                if (socket.isClosed) break
            } finally {
                runCatching { socket.close() }
            }
            delay(1500)
        }
    }

    private fun handleIncomingPacket(raw: String, senderIp: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val id = json.optString("id")
        val myId = settingsProvider().deviceId
        if (id.isBlank() || id == myId) return

        val alias = json.optString("alias").ifBlank { "Perangkat LanDrop" }
        val model = json.optString("deviceModel").ifBlank { "Perangkat" }
        val type = DeviceType.fromWire(json.optString("deviceType"))
        val port = json.optInt("port", LanProtocol.DEFAULT_HTTP_PORT).coerceIn(1024, 65535)
        val useTls = json.optString("protocol").equals("https", ignoreCase = true)
        val pinRequired = json.optBoolean("pinRequired", false)
        val version = json.optString("version", LanProtocol.VERSION)
        val announce = json.optBoolean("announce", false)

        addOrUpdatePeer(
            LanPeer(
                id = id,
                alias = alias,
                deviceModel = model,
                deviceType = type,
                ipAddress = senderIp,
                port = port,
                useTls = useTls,
                pinRequired = pinRequired,
                version = version,
                source = DiscoverySource.MULTICAST,
                lastSeenAt = System.currentTimeMillis()
            )
        )

        if (announce) {
            // Reply immediately so sender discovers this device in < 1 second
            sendMulticastPacket(isAnnouncement = false, targetAddress = senderIp)
        }
    }

    private suspend fun runPeriodicAnnouncer() {
        delay(250)
        // Quick initial burst for sub-2s discovery
        repeat(3) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) return
            sendMulticastPacket(isAnnouncement = true)
            delay(400)
        }
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            delay(4500)
            sendMulticastPacket(isAnnouncement = true)
        }
    }

    private fun sendMulticastPacket(isAnnouncement: Boolean, targetAddress: String? = null) {
        val settings = settingsProvider()
        if (settings.deviceId.isBlank()) return
        val json = JSONObject().apply {
            put("id", settings.deviceId)
            put("alias", settings.deviceAlias)
            put("deviceModel", AppPreferencesRepository.shortDeviceModel())
            put("deviceType", settings.deviceType.name)
            put("port", activePortProvider())
            put("protocol", if (activeTlsProvider()) "https" else "http")
            put("pinRequired", settings.isPinEnabled)
            put("version", LanProtocol.VERSION)
            put("announce", isAnnouncement)
        }
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        runCatching {
            val dest = InetAddress.getByName(targetAddress ?: LanProtocol.MULTICAST_GROUP)
            val pkt = DatagramPacket(bytes, bytes.size, dest, LanProtocol.MULTICAST_PORT)
            val sock = multicastSocket
            if (sock != null && !sock.isClosed) {
                sock.send(pkt)
            } else {
                MulticastSocket().use { temp ->
                    temp.timeToLive = 4
                    temp.send(pkt)
                }
            }
        }
    }

    private suspend fun runPeerPruner() {
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            delay(6000)
            val now = System.currentTimeMillis()
            var removed = false
            val iterator = peersMap.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val peer = entry.value
                // Keep manual & subnet-scanned peers longer; prune stale multicast peers after 22s
                val ttl = when (peer.source) {
                    DiscoverySource.MANUAL -> Long.MAX_VALUE
                    DiscoverySource.SUBNET_SCAN -> 120_000L
                    DiscoverySource.MULTICAST, DiscoverySource.MDNS -> 22_000L
                }
                if (ttl != Long.MAX_VALUE && now - peer.lastSeenAt > ttl) {
                    iterator.remove()
                    removed = true
                }
            }
            if (removed) publishPeers()
        }
    }

    private fun startNsd() {
        runCatching {
            val mgr = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = mgr
            val settings = settingsProvider()
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "LanDrop-${settings.deviceId.take(8)}"
                serviceType = LanProtocol.NSD_SERVICE_TYPE
                port = activePortProvider()
                setAttribute("id", settings.deviceId)
                setAttribute("alias", settings.deviceAlias.take(36))
                setAttribute("type", settings.deviceType.name)
                setAttribute("proto", if (activeTlsProvider()) "https" else "http")
            }

            val regListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsdRegistrationListener = regListener
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, regListener)

            val discListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(info: NsdServiceInfo) {
                    if (info.serviceName.contains(settings.deviceId.take(8), ignoreCase = true)) return
                    resolveNsdService(mgr, info)
                }
                override fun onServiceLost(info: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            nsdDiscoveryListener = discListener
            mgr.discoverServices(LanProtocol.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discListener)
        }
    }

    private fun resolveNsdService(mgr: NsdManager, info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                mgr.registerServiceInfoCallback(
                    info,
                    { it.run() },
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                        override fun onServiceUpdated(resolved: NsdServiceInfo) {
                            val ip = resolved.hostAddresses.firstOrNull { it is java.net.Inet4Address }?.hostAddress
                            if (!ip.isNullOrBlank()) {
                                val idAttr = resolved.attributes["id"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                                val aliasAttr = resolved.attributes["alias"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                                val typeAttr = resolved.attributes["type"]?.toString(Charsets.UTF_8)
                                val protoAttr = resolved.attributes["proto"]?.toString(Charsets.UTF_8)
                                addOrUpdatePeer(
                                    LanPeer(
                                        id = idAttr,
                                        alias = aliasAttr,
                                        deviceModel = "mDNS Peer",
                                        deviceType = DeviceType.fromWire(typeAttr),
                                        ipAddress = ip,
                                        port = resolved.port,
                                        useTls = protoAttr.equals("https", true),
                                        source = DiscoverySource.MDNS
                                    )
                                )
                            }
                            runCatching { mgr.unregisterServiceInfoCallback(this) }
                        }
                        override fun onServiceLost() = Unit
                        override fun onServiceInfoCallbackUnregistered() = Unit
                    }
                )
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                mgr.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        val ip = resolved.host?.hostAddress ?: return
                        val idAttr = resolved.attributes["id"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                        val aliasAttr = resolved.attributes["alias"]?.toString(Charsets.UTF_8) ?: resolved.serviceName
                        val typeAttr = resolved.attributes["type"]?.toString(Charsets.UTF_8)
                        val protoAttr = resolved.attributes["proto"]?.toString(Charsets.UTF_8)
                        addOrUpdatePeer(
                            LanPeer(
                                id = idAttr,
                                alias = aliasAttr,
                                deviceModel = "mDNS Peer",
                                deviceType = DeviceType.fromWire(typeAttr),
                                ipAddress = ip,
                                port = resolved.port,
                                useTls = protoAttr.equals("https", true),
                                source = DiscoverySource.MDNS
                            )
                        )
                    }
                })
            }
        }
    }

    private fun stopNsd() {
        val mgr = nsdManager ?: return
        nsdDiscoveryListener?.let { runCatching { mgr.stopServiceDiscovery(it) } }
        nsdRegistrationListener?.let { runCatching { mgr.unregisterService(it) } }
        nsdDiscoveryListener = null
        nsdRegistrationListener = null
        nsdManager = null
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = wm?.createMulticastLock("landrop_multicast_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = lock
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            multicastLock?.let { if (it.isHeld) it.release() }
        }
        multicastLock = null
    }

    private fun publishPeers() {
        _peers.value = peersMap.values.sortedWith(
            compareByDescending<LanPeer> { it.isTrusted }
                .thenBy { it.alias.lowercase() }
        )
    }
}
