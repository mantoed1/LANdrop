package com.example.network

import android.content.Context
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.TransferHistoryEntity
import com.example.data.model.ActiveTransferState
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.DiscoverySource
import com.example.data.model.LanPeer
import com.example.data.model.QueuedItem
import com.example.data.model.TransferDirection
import com.example.data.model.TransferStatus
import com.example.util.LocalTlsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class SendBatchResult {
    data class Success(val count: Int) : SendBatchResult()
    data object PinRequired : SendBatchResult()
    data object Rejected : SendBatchResult()
    data object Cancelled : SendBatchResult()
    data class Error(val message: String) : SendBatchResult()
}

/**
 * Streaming HTTP/HTTPS transfer client using OkHttp with constant 64 KB chunk streaming.
 */
class LanTransferClient(private val context: Context) {

    private val baseClient: OkHttpClient by lazy {
        val (sslCtx, trustMgr) = LocalTlsHelper.createLocalPeerClientTrust()
        OkHttpClient.Builder()
            .sslSocketFactory(sslCtx.socketFactory, trustMgr)
            .hostnameVerifier { _, _ -> true } // Direct LAN IP self-signed peer certs
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(70, TimeUnit.SECONDS) // Allow 60s for receiver approval prompt
            .writeTimeout(0, TimeUnit.SECONDS) // Unlimited for multi-GB local streams
            .retryOnConnectionFailure(false)
            .build()
    }

    @Volatile
    private var activeCall: Call? = null
    private val cancelFlag = AtomicBoolean(false)

    @Volatile
    private var activeSessionUrl: String? = null

    fun cancelOngoing() {
        cancelFlag.set(true)
        activeCall?.cancel()
        val cancelUrl = activeSessionUrl
        if (cancelUrl != null) {
            activeSessionUrl = null
            runCatching {
                val req = Request.Builder()
                    .url(cancelUrl)
                    .post("".toRequestBody(null))
                    .build()
                baseClient.newBuilder()
                    .connectTimeout(1, TimeUnit.SECONDS)
                    .readTimeout(1, TimeUnit.SECONDS)
                    .build()
                    .newCall(req)
                    .execute()
                    .close()
            }
        }
    }

    /**
     * Probes a local host:port trying HTTP first then HTTPS to verify a running LanDrop peer.
     */
    suspend fun probePeer(
        host: String,
        port: Int,
        source: DiscoverySource = DiscoverySource.MANUAL,
        timeoutMs: Long = 2000L
    ): LanPeer? = withContext(Dispatchers.IO) {
        val client = baseClient.newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

        for (scheme in listOf("http", "https")) {
            val url = "$scheme://$host:$port${LanProtocol.PATH_INFO}"
            val req = Request.Builder().url(url).get().build()
            val peer = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    val id = json.optString("id").ifBlank { "$host:$port" }
                    LanPeer(
                        id = id,
                        alias = json.optString("alias").ifBlank { "Perangkat $host" },
                        deviceModel = json.optString("deviceModel").ifBlank { "Perangkat LAN" },
                        deviceType = DeviceType.fromWire(json.optString("deviceType")),
                        ipAddress = host,
                        port = json.optInt("port", port),
                        useTls = scheme == "https" || json.optString("protocol").equals("https", true),
                        pinRequired = json.optBoolean("pinRequired", false),
                        version = json.optString("version", LanProtocol.VERSION),
                        source = source,
                        lastSeenAt = System.currentTimeMillis()
                    )
                }
            }.getOrNull()
            if (peer != null) return@withContext peer
        }
        null
    }

    suspend fun sendItems(
        peer: LanPeer,
        items: List<QueuedItem>,
        settings: AppSettings,
        activeServerPort: Int,
        pin: String?,
        onProgress: (ActiveTransferState?) -> Unit,
        onRecordHistory: suspend (TransferHistoryEntity) -> Unit
    ): SendBatchResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext SendBatchResult.Error("Antrean kirim kosong")
        cancelFlag.set(false)
        activeSessionUrl = null

        val totalBytes = items.sumOf { it.sizeBytes }
        onProgress(
            ActiveTransferState(
                sessionId = "pending",
                direction = TransferDirection.SENT,
                peerAlias = peer.alias,
                peerAddress = peer.hostPort,
                currentFileName = if (items.size == 1) items.first().name else "${items.size} item",
                currentFileIndex = 0,
                totalFiles = items.size,
                currentFileBytes = 0L,
                currentFileTotalBytes = totalBytes,
                totalBytesTransferred = 0L,
                totalBytes = totalBytes,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                phaseLabel = "Menunggu konfirmasi ${peer.alias}…",
                isWaitingApproval = true
            )
        )

        val payload = JSONObject().apply {
            put("info", JSONObject().apply {
                put("id", settings.deviceId)
                put("alias", settings.deviceAlias)
                put("deviceModel", AppPreferencesRepository.shortDeviceModel())
                put("deviceType", settings.deviceType.name)
                put("port", activeServerPort)
            })
            if (!pin.isNullOrBlank()) put("pin", pin)
            val arr = JSONArray()
            for (it in items) {
                arr.put(JSONObject().apply {
                    put("id", it.id)
                    put("fileName", it.name)
                    put("size", it.sizeBytes)
                    put("mimeType", it.mimeType)
                    if (!it.relativePath.isNullOrBlank()) put("relativePath", it.relativePath)
                    put("isText", it.isText)
                    if (it.isText && it.textContent != null) put("textContent", it.textContent)
                })
            }
            put("files", arr)
        }

        val prepareReqBuilder = Request.Builder()
            .url("${peer.baseUrl}${LanProtocol.PATH_PREPARE_UPLOAD}")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (!pin.isNullOrBlank()) {
            prepareReqBuilder.addHeader("X-LanDrop-Pin", pin)
        }

        val prepareCall = baseClient.newCall(prepareReqBuilder.build())
        activeCall = prepareCall

        val prepareJson: JSONObject
        try {
            prepareCall.execute().use { resp ->
                when (resp.code) {
                    200 -> {
                        val txt = resp.body?.string().orEmpty()
                        prepareJson = JSONObject(txt)
                    }
                    401 -> {
                        onProgress(null)
                        return@withContext SendBatchResult.PinRequired
                    }
                    403 -> {
                        onProgress(null)
                        onRecordHistory(
                            TransferHistoryEntity(
                                sessionId = "rejected-${System.currentTimeMillis()}",
                                fileName = if (items.size == 1) items.first().name else "${items.size} item",
                                fileSizeBytes = totalBytes,
                                mimeType = items.first().mimeType,
                                direction = TransferDirection.SENT.name,
                                transferType = items.first().type.name,
                                peerName = peer.alias,
                                peerAddress = peer.hostPort,
                                peerDeviceType = peer.deviceType.name,
                                localUri = items.first().uri?.toString(),
                                localPathDisplay = items.first().relativePath ?: items.first().name,
                                status = TransferStatus.REJECTED.name
                            )
                        )
                        return@withContext SendBatchResult.Rejected
                    }
                    else -> {
                        onProgress(null)
                        return@withContext SendBatchResult.Error("Gagal menghubungi penerima (HTTP ${resp.code})")
                    }
                }
            }
        } catch (e: Exception) {
            onProgress(null)
            return@withContext if (cancelFlag.get()) {
                SendBatchResult.Cancelled
            } else {
                SendBatchResult.Error("Tidak dapat terhubung ke ${peer.alias}: ${e.localizedMessage ?: "timeout"}")
            }
        }

        val sessionId = prepareJson.optString("sessionId")
        val tokensObj = prepareJson.optJSONObject("files") ?: JSONObject()
        activeSessionUrl = "${peer.baseUrl}${LanProtocol.PATH_CANCEL}?sessionId=${urlEnc(sessionId)}"

        val batchStart = System.currentTimeMillis()
        var completedBytesBeforeCurrent = 0L
        var sentCount = 0

        for ((index, item) in items.withIndex()) {
            if (cancelFlag.get()) {
                onProgress(null)
                return@withContext SendBatchResult.Cancelled
            }

            if (item.isText) {
                sentCount++
                completedBytesBeforeCurrent += item.sizeBytes
                onRecordHistory(
                    TransferHistoryEntity(
                        sessionId = sessionId,
                        fileName = item.name,
                        fileSizeBytes = item.sizeBytes,
                        mimeType = "text/plain",
                        direction = TransferDirection.SENT.name,
                        transferType = item.type.name,
                        peerName = peer.alias,
                        peerAddress = peer.hostPort,
                        peerDeviceType = peer.deviceType.name,
                        localUri = null,
                        localPathDisplay = "Clipboard / Teks",
                        textPreview = item.textContent,
                        status = TransferStatus.COMPLETED.name
                    )
                )
                continue
            }

            val token = tokensObj.optString(item.id)
            if (token.isBlank()) continue

            val fileStart = System.currentTimeMillis()
            val streamBody = StreamingFileRequestBody(
                openStream = {
                    when {
                        item.filePath != null -> FileInputStream(File(item.filePath))
                        item.uri != null -> context.contentResolver.openInputStream(item.uri)
                        else -> null
                    } ?: throw IOException("Tidak dapat membuka file ${item.name}")
                },
                lengthBytes = item.sizeBytes,
                mime = item.mimeType.ifBlank { "application/octet-stream" },
                isCancelled = { cancelFlag.get() },
                onBytesWritten = { fileWritten ->
                    val totalNow = completedBytesBeforeCurrent + fileWritten
                    val elapsedSec = ((System.currentTimeMillis() - batchStart).coerceAtLeast(1L)) / 1000.0
                    val speed = (totalNow / elapsedSec).toLong()
                    val remaining = (totalBytes - totalNow).coerceAtLeast(0L)
                    val eta = if (speed > 0) remaining / speed else -1L
                    onProgress(
                        ActiveTransferState(
                            sessionId = sessionId,
                            direction = TransferDirection.SENT,
                            peerAlias = peer.alias,
                            peerAddress = peer.hostPort,
                            currentFileName = item.name,
                            currentFileIndex = index + 1,
                            totalFiles = items.size,
                            currentFileBytes = fileWritten,
                            currentFileTotalBytes = item.sizeBytes.coerceAtLeast(fileWritten),
                            totalBytesTransferred = totalNow,
                            totalBytes = totalBytes.coerceAtLeast(totalNow),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            phaseLabel = "Mengirim ke ${peer.alias}…"
                        )
                    )
                }
            )

            val uploadUrl = "${peer.baseUrl}${LanProtocol.PATH_UPLOAD}?sessionId=${urlEnc(sessionId)}&fileId=${urlEnc(item.id)}&token=${urlEnc(token)}"
            val uploadReq = Request.Builder().url(uploadUrl).post(streamBody).build()
            val call = baseClient.newCall(uploadReq)
            activeCall = call

            try {
                call.execute().use { resp ->
                    val durationMs = (System.currentTimeMillis() - fileStart).coerceAtLeast(1L)
                    val avgSpeed = (item.sizeBytes * 1000L) / durationMs
                    if (resp.isSuccessful) {
                        sentCount++
                        completedBytesBeforeCurrent += item.sizeBytes
                        onRecordHistory(
                            TransferHistoryEntity(
                                sessionId = sessionId,
                                fileName = item.name,
                                fileSizeBytes = item.sizeBytes,
                                mimeType = item.mimeType,
                                direction = TransferDirection.SENT.name,
                                transferType = item.type.name,
                                peerName = peer.alias,
                                peerAddress = peer.hostPort,
                                peerDeviceType = peer.deviceType.name,
                                localUri = item.uri?.toString(),
                                localPathDisplay = item.relativePath ?: item.name,
                                status = TransferStatus.COMPLETED.name,
                                averageSpeedBytesPerSec = avgSpeed,
                                durationMillis = durationMs
                            )
                        )
                    } else {
                        onRecordHistory(
                            TransferHistoryEntity(
                                sessionId = sessionId,
                                fileName = item.name,
                                fileSizeBytes = item.sizeBytes,
                                mimeType = item.mimeType,
                                direction = TransferDirection.SENT.name,
                                transferType = item.type.name,
                                peerName = peer.alias,
                                peerAddress = peer.hostPort,
                                peerDeviceType = peer.deviceType.name,
                                localUri = item.uri?.toString(),
                                localPathDisplay = item.relativePath ?: item.name,
                                status = if (cancelFlag.get()) TransferStatus.CANCELLED.name else TransferStatus.FAILED.name,
                                durationMillis = durationMs
                            )
                        )
                        onProgress(null)
                        return@withContext if (cancelFlag.get()) SendBatchResult.Cancelled
                        else SendBatchResult.Error("Gagal mengirim ${item.name} (HTTP ${resp.code})")
                    }
                }
            } catch (e: Exception) {
                onRecordHistory(
                    TransferHistoryEntity(
                        sessionId = sessionId,
                        fileName = item.name,
                        fileSizeBytes = item.sizeBytes,
                        mimeType = item.mimeType,
                        direction = TransferDirection.SENT.name,
                        transferType = item.type.name,
                        peerName = peer.alias,
                        peerAddress = peer.hostPort,
                        peerDeviceType = peer.deviceType.name,
                        localUri = item.uri?.toString(),
                        localPathDisplay = item.relativePath ?: item.name,
                        status = if (cancelFlag.get()) TransferStatus.CANCELLED.name else TransferStatus.FAILED.name
                    )
                )
                onProgress(null)
                return@withContext if (cancelFlag.get()) SendBatchResult.Cancelled
                else SendBatchResult.Error("Koneksi terputus: ${e.localizedMessage ?: "error"}")
            }
        }

        activeCall = null
        activeSessionUrl = null
        onProgress(null)
        SendBatchResult.Success(sentCount)
    }

    private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private class StreamingFileRequestBody(
        private val openStream: () -> InputStream,
        private val lengthBytes: Long,
        private val mime: String,
        private val isCancelled: () -> Boolean,
        private val onBytesWritten: (Long) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType =
            runCatching { mime.toMediaType() }.getOrElse { "application/octet-stream".toMediaType() }

        override fun contentLength(): Long = if (lengthBytes >= 0L) lengthBytes else -1L

        override fun writeTo(sink: BufferedSink) {
            val buffer = ByteArray(LanProtocol.STREAM_BUFFER_BYTES)
            var total = 0L
            var lastEmit = 0L
            openStream().use { src ->
                while (true) {
                    if (isCancelled()) throw IOException("Transfer dibatalkan")
                    val read = src.read(buffer)
                    if (read == -1) break
                    sink.write(buffer, 0, read)
                    total += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 110L) {
                        lastEmit = now
                        onBytesWritten(total)
                    }
                }
                sink.flush()
                onBytesWritten(total)
            }
        }
    }
}
