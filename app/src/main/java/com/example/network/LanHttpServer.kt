package com.example.network

import android.content.Context
import com.example.data.local.AppPreferencesRepository
import com.example.data.local.TransferHistoryEntity
import com.example.data.model.ActiveTransferState
import com.example.data.model.AppSettings
import com.example.data.model.DeviceType
import com.example.data.model.IncomingFileMeta
import com.example.data.model.IncomingTransferRequest
import com.example.data.model.QueuedItem
import com.example.data.model.TransferDirection
import com.example.data.model.TransferStatus
import com.example.data.model.TransferType
import com.example.util.FileHelper
import com.example.util.FormatUtils
import com.example.util.LocalTlsHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class ServerStartResult(
    val running: Boolean,
    val boundPort: Int,
    val tlsActive: Boolean,
    val certFingerprint: String? = null,
    val errorMessage: String? = null
)

/**
 * Embedded local HTTP/HTTPS streaming server built on raw sockets + Coroutines.
 * Streams files in 64 KB chunks directly to MediaStore/SAF so 10GB+ files never cause OOM.
 */
class LanHttpServer(
    private val context: Context,
    private val settingsProvider: () -> AppSettings,
    private val webShareItemsProvider: () -> List<QueuedItem>,
    private val isTrustedDeviceCheck: suspend (String) -> Boolean,
    private val onIncomingRequestPrompt: (IncomingTransferRequest, CompletableDeferred<Boolean>) -> Unit,
    private val onRequestDismissed: (sessionId: String) -> Unit,
    private val onProgressUpdate: (ActiveTransferState?) -> Unit,
    private val onHistoryRecorded: suspend (TransferHistoryEntity) -> Unit,
    private val onToastEvent: (String) -> Unit
) {
    private data class ReceiveSession(
        val sessionId: String,
        val senderAlias: String,
        val senderIp: String,
        val senderDeviceType: DeviceType,
        val files: Map<String, IncomingFileMeta>,
        val tokens: Map<String, String>,
        val totalBytes: Long,
        val totalFiles: Int,
        val completedBytes: AtomicLong = AtomicLong(0L),
        val completedCount: java.util.concurrent.atomic.AtomicInteger = java.util.concurrent.atomic.AtomicInteger(0),
        val cancelled: AtomicBoolean = AtomicBoolean(false),
        val startedAt: Long = System.currentTimeMillis()
    )

    private val activeSessions = ConcurrentHashMap<String, ReceiveSession>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = LanProtocol.DEFAULT_HTTP_PORT
        private set

    @Volatile
    var isTlsActive: Boolean = false
        private set

    fun start(scope: CoroutineScope, preferredPort: Int, enableTls: Boolean): ServerStartResult {
        stop()

        var tlsBundle = if (enableTls) LocalTlsHelper.getOrCreateServerTls().getOrNull() else null
        val fallbackNote = if (enableTls && tlsBundle == null) {
            "Sertifikat TLS tidak didukung pada perangkat ini; dialihkan ke HTTP lokal."
        } else null

        val portsToTry = (preferredPort..(preferredPort + 10).coerceAtMost(65535)).toList()
        var createdSocket: ServerSocket? = null
        var chosenPort = preferredPort

        for (p in portsToTry) {
            val attempt = runCatching {
                val sock = if (tlsBundle != null) {
                    tlsBundle.sslContext.serverSocketFactory.createServerSocket()
                } else {
                    ServerSocket()
                }
                sock.reuseAddress = true
                sock.bind(InetSocketAddress("0.0.0.0", p), 50)
                sock
            }.getOrNull()
            if (attempt != null) {
                createdSocket = attempt
                chosenPort = p
                break
            }
        }

        if (createdSocket == null) {
            return ServerStartResult(
                running = false,
                boundPort = preferredPort,
                tlsActive = false,
                errorMessage = "Gagal membuka port lokal $preferredPort. Coba ubah port di Pengaturan."
            )
        }

        serverSocket = createdSocket
        boundPort = chosenPort
        isTlsActive = tlsBundle != null

        acceptJob = scope.launch(Dispatchers.IO) {
            val srv = createdSocket
            while (!srv.isClosed) {
                val client = try {
                    srv.accept()
                } catch (_: Exception) {
                    break
                }
                launch(Dispatchers.IO) {
                    handleClient(client)
                }
            }
        }

        return ServerStartResult(
            running = true,
            boundPort = chosenPort,
            tlsActive = isTlsActive,
            certFingerprint = tlsBundle?.sha256Fingerprint ?: LocalTlsHelper.getFingerprintOrNull(),
            errorMessage = fallbackNote
        )
    }

    fun stop() {
        activeSessions.values.forEach { it.cancelled.set(true) }
        activeSessions.clear()
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun cancelSession(sessionId: String) {
        activeSessions[sessionId]?.cancelled?.set(true)
        onProgressUpdate(null)
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 65_000
                sock.tcpNoDelay = true
                val input = BufferedInputStream(sock.getInputStream(), LanProtocol.STREAM_BUFFER_BYTES)
                val output = sock.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    sendTextResponse(output, 400, "Bad Request", "text/plain", "Permintaan tidak valid")
                    return
                }
                val method = parts[0].uppercase()
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')
                val query = parseQueryParams(rawTarget.substringAfter('?', ""))

                val headers = HashMap<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase()
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val remoteIp = sock.inetAddress?.hostAddress ?: "unknown"
                val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L

                when {
                    method == "OPTIONS" -> sendCorsPreflight(output)
                    method == "GET" && path == LanProtocol.PATH_INFO -> handleInfo(output)
                    method == "POST" && path == LanProtocol.PATH_PREPARE_UPLOAD ->
                        handlePrepareUpload(input, output, headers, contentLength, remoteIp)
                    method == "POST" && path == LanProtocol.PATH_UPLOAD ->
                        handleBinaryUpload(input, output, query, contentLength, remoteIp)
                    method == "POST" && path == LanProtocol.PATH_CANCEL ->
                        handleCancel(output, query)

                    // Web Share Mode routes
                    method == "GET" && (path == "/" || path == "/index.html") ->
                        handleWebIndex(output)
                    method == "GET" && path == LanProtocol.PATH_WEB_ITEMS ->
                        handleWebItems(output, headers, query)
                    method == "GET" && path.startsWith(LanProtocol.PATH_WEB_DOWNLOAD_PREFIX) ->
                        handleWebDownload(output, path.removePrefix(LanProtocol.PATH_WEB_DOWNLOAD_PREFIX), headers, query, remoteIp)
                    method == "POST" && path == LanProtocol.PATH_WEB_UPLOAD ->
                        handleWebUpload(input, output, headers, query, contentLength, remoteIp)
                    method == "POST" && path == LanProtocol.PATH_WEB_TEXT ->
                        handleWebText(input, output, headers, query, contentLength, remoteIp)

                    else -> sendTextResponse(output, 404, "Not Found", "application/json", """{"error":"Endpoint tidak ditemukan"}""")
                }
            }
        }
    }

    private fun handleInfo(output: OutputStream) {
        val settings = settingsProvider()
        val json = JSONObject().apply {
            put("id", settings.deviceId)
            put("alias", settings.deviceAlias)
            put("deviceModel", AppPreferencesRepository.shortDeviceModel())
            put("deviceType", settings.deviceType.name)
            put("port", boundPort)
            put("protocol", if (isTlsActive) "https" else "http")
            put("pinRequired", settings.isPinEnabled)
            put("webShareEnabled", settings.webShareEnabled)
            put("version", LanProtocol.VERSION)
        }
        sendJsonResponse(output, 200, "OK", json.toString())
    }

    private suspend fun handlePrepareUpload(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        contentLength: Long,
        remoteIp: String
    ) {
        val settings = settingsProvider()
        if (contentLength <= 0 || contentLength > 5 * 1024 * 1024) {
            sendJsonResponse(output, 400, "Bad Request", """{"error":"Payload tidak valid"}""")
            return
        }
        val bodyBytes = readFixedBytes(input, contentLength.toInt())
        val json = runCatching { JSONObject(String(bodyBytes, Charsets.UTF_8)) }.getOrNull()
        if (json == null) {
            sendJsonResponse(output, 400, "Bad Request", """{"error":"JSON tidak valid"}""")
            return
        }

        // Verify security PIN if enabled
        if (settings.isPinEnabled) {
            val suppliedPin = headers["x-landrop-pin"] ?: json.optString("pin")
            if (suppliedPin != settings.securityPin) {
                sendJsonResponse(output, 401, "Unauthorized", """{"error":"PIN keamanan salah"}""")
                return
            }
        }

        val infoObj = json.optJSONObject("info") ?: JSONObject()
        val senderId = infoObj.optString("id")
        val senderAlias = infoObj.optString("alias").ifBlank { "Perangkat $remoteIp" }
        val senderModel = infoObj.optString("deviceModel").ifBlank { "Perangkat LAN" }
        val senderType = DeviceType.fromWire(infoObj.optString("deviceType"))
        val senderPort = infoObj.optInt("port", LanProtocol.DEFAULT_HTTP_PORT)

        val filesArr = json.optJSONArray("files") ?: JSONArray()
        val parsedFiles = mutableListOf<IncomingFileMeta>()
        for (i in 0 until filesArr.length()) {
            val f = filesArr.optJSONObject(i) ?: continue
            val fid = f.optString("id").ifBlank { UUID.randomUUID().toString() }
            val isText = f.optBoolean("isText", false)
            val textContent = if (isText) f.optString("textContent") else null
            val rawName = f.optString("fileName").ifBlank { if (isText) "Pesan Teks" else "file_$i" }
            val safeName = if (isText) rawName.take(120) else FormatUtils.sanitizeFileName(rawName)
            val size = f.optLong("size", textContent?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L).coerceAtLeast(0L)
            val mime = f.optString("mimeType").ifBlank {
                if (isText) "text/plain" else FileHelper.guessMimeType(safeName)
            }
            val relPath = f.optString("relativePath").takeIf { it.isNotBlank() }
            parsedFiles.add(
                IncomingFileMeta(
                    id = fid,
                    fileName = safeName,
                    sizeBytes = size,
                    mimeType = mime,
                    relativePath = relPath,
                    isText = isText,
                    textContent = textContent
                )
            )
        }

        if (parsedFiles.isEmpty()) {
            sendJsonResponse(output, 400, "Bad Request", """{"error":"Daftar file kosong"}""")
            return
        }

        val sessionId = UUID.randomUUID().toString()
        val isTrusted = settings.autoAcceptTrusted && isTrustedDeviceCheck(senderId)
        val approved = if (settings.autoAcceptAll || isTrusted) {
            true
        } else {
            val deferred = CompletableDeferred<Boolean>()
            val request = IncomingTransferRequest(
                sessionId = sessionId,
                senderId = senderId,
                senderAlias = senderAlias,
                senderModel = senderModel,
                senderDeviceType = senderType,
                senderIp = remoteIp,
                senderPort = senderPort,
                files = parsedFiles
            )
            onIncomingRequestPrompt(request, deferred)
            val decision = withTimeoutOrNull(60_000L) { deferred.await() } ?: false
            onRequestDismissed(sessionId)
            decision
        }

        if (!approved) {
            onHistoryRecorded(
                TransferHistoryEntity(
                    sessionId = sessionId,
                    fileName = if (parsedFiles.size == 1) parsedFiles.first().fileName else "${parsedFiles.size} item",
                    fileSizeBytes = parsedFiles.sumOf { it.sizeBytes },
                    mimeType = parsedFiles.first().mimeType,
                    direction = TransferDirection.RECEIVED.name,
                    transferType = if (parsedFiles.first().isText) TransferType.TEXT.name else TransferType.FILE.name,
                    peerName = senderAlias,
                    peerAddress = remoteIp,
                    peerDeviceType = senderType.name,
                    localUri = null,
                    localPathDisplay = "-",
                    status = TransferStatus.REJECTED.name
                )
            )
            sendJsonResponse(output, 403, "Forbidden", """{"error":"Transfer ditolak penerima"}""")
            return
        }

        // Persist text/clipboard items right away
        val binaryFiles = mutableListOf<IncomingFileMeta>()
        for (item in parsedFiles) {
            if (item.isText && item.textContent != null) {
                onHistoryRecorded(
                    TransferHistoryEntity(
                        sessionId = sessionId,
                        fileName = item.fileName,
                        fileSizeBytes = item.textContent.toByteArray(Charsets.UTF_8).size.toLong(),
                        mimeType = "text/plain",
                        direction = TransferDirection.RECEIVED.name,
                        transferType = TransferType.TEXT.name,
                        peerName = senderAlias,
                        peerAddress = remoteIp,
                        peerDeviceType = senderType.name,
                        localUri = null,
                        localPathDisplay = "Clipboard / Riwayat Teks",
                        textPreview = item.textContent,
                        status = TransferStatus.COMPLETED.name
                    )
                )
                onToastEvent("Teks diterima dari $senderAlias")
            } else {
                binaryFiles.add(item)
            }
        }

        val tokensObj = JSONObject()
        val tokenMap = HashMap<String, String>()
        val fileMap = HashMap<String, IncomingFileMeta>()
        for (bf in binaryFiles) {
            val tok = UUID.randomUUID().toString().replace("-", "")
            tokenMap[bf.id] = tok
            fileMap[bf.id] = bf
            tokensObj.put(bf.id, tok)
        }

        if (binaryFiles.isNotEmpty()) {
            activeSessions[sessionId] = ReceiveSession(
                sessionId = sessionId,
                senderAlias = senderAlias,
                senderIp = remoteIp,
                senderDeviceType = senderType,
                files = fileMap,
                tokens = tokenMap,
                totalBytes = binaryFiles.sumOf { it.sizeBytes },
                totalFiles = binaryFiles.size
            )
        }

        val resp = JSONObject().apply {
            put("sessionId", sessionId)
            put("files", tokensObj)
        }
        sendJsonResponse(output, 200, "OK", resp.toString())
    }

    private suspend fun handleBinaryUpload(
        input: InputStream,
        output: OutputStream,
        query: Map<String, String>,
        contentLength: Long,
        remoteIp: String
    ) {
        val sessionId = query["sessionId"].orEmpty()
        val fileId = query["fileId"].orEmpty()
        val token = query["token"].orEmpty()
        val session = activeSessions[sessionId]
        if (session == null || session.tokens[fileId] != token) {
            sendJsonResponse(output, 403, "Forbidden", """{"error":"Sesi atau token tidak valid"}""")
            return
        }
        if (session.cancelled.get()) {
            sendJsonResponse(output, 409, "Conflict", """{"error":"Transfer dibatalkan"}""")
            return
        }
        val meta = session.files[fileId]
        if (meta == null) {
            sendJsonResponse(output, 404, "Not Found", """{"error":"Metadata file tidak ditemukan"}""")
            return
        }

        val settings = settingsProvider()
        val target = runCatching {
            FileHelper.createDestinationTarget(
                context = context,
                rawFileName = meta.fileName,
                mimeType = meta.mimeType,
                relativePath = meta.relativePath,
                customTreeUriString = settings.saveFolderUri,
                customFolderLabel = settings.saveFolderLabel
            )
        }.getOrElse { err ->
            sendJsonResponse(output, 500, "Internal Server Error", """{"error":"${err.message ?: "Gagal menyimpan"}"}""")
            return
        }

        val expectedSize = if (contentLength > 0) contentLength else meta.sizeBytes
        val fileIndex = session.completedCount.get() + 1
        val fileStart = System.currentTimeMillis()
        var written = 0L
        var lastEmit = 0L
        var success = false

        try {
            val buffer = ByteArray(LanProtocol.STREAM_BUFFER_BYTES)
            while (written < expectedSize) {
                if (session.cancelled.get()) {
                    throw InterruptedException("Dibatalkan oleh pengguna")
                }
                val toRead = minOf(buffer.size.toLong(), expectedSize - written).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read == -1) break
                target.outputStream.write(buffer, 0, read)
                written += read
                val totalNow = session.completedBytes.addAndGet(read.toLong())
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 120L || written == expectedSize) {
                    lastEmit = now
                    val elapsedSec = ((now - session.startedAt).coerceAtLeast(1L)) / 1000.0
                    val speed = (totalNow / elapsedSec).toLong()
                    val remaining = (session.totalBytes - totalNow).coerceAtLeast(0L)
                    val eta = if (speed > 0) remaining / speed else -1L
                    onProgressUpdate(
                        ActiveTransferState(
                            sessionId = sessionId,
                            direction = TransferDirection.RECEIVED,
                            peerAlias = session.senderAlias,
                            peerAddress = session.senderIp,
                            currentFileName = meta.fileName,
                            currentFileIndex = fileIndex,
                            totalFiles = session.totalFiles,
                            currentFileBytes = written,
                            currentFileTotalBytes = expectedSize,
                            totalBytesTransferred = totalNow,
                            totalBytes = session.totalBytes.coerceAtLeast(totalNow),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            phaseLabel = "Menerima file…"
                        )
                    )
                }
            }
            target.outputStream.flush()
            success = !session.cancelled.get() && (expectedSize == 0L || written == expectedSize)
        } catch (_: Exception) {
            success = false
        } finally {
            target.onFinalize(success)
        }

        val durationMs = (System.currentTimeMillis() - fileStart).coerceAtLeast(1L)
        val avgSpeed = (written * 1000L) / durationMs
        val status = when {
            success -> TransferStatus.COMPLETED
            session.cancelled.get() -> TransferStatus.CANCELLED
            else -> TransferStatus.FAILED
        }
        val tType = when {
            meta.relativePath != null -> TransferType.FOLDER_ITEM
            meta.fileName.endsWith(".apk", true) -> TransferType.APK
            meta.mimeType.startsWith("image/") || meta.mimeType.startsWith("video/") -> TransferType.MEDIA
            else -> TransferType.FILE
        }

        onHistoryRecorded(
            TransferHistoryEntity(
                sessionId = sessionId,
                fileName = meta.fileName,
                fileSizeBytes = if (success) written else expectedSize,
                mimeType = meta.mimeType,
                direction = TransferDirection.RECEIVED.name,
                transferType = tType.name,
                peerName = session.senderAlias,
                peerAddress = remoteIp,
                peerDeviceType = session.senderDeviceType.name,
                localUri = if (success) target.savedUriString else null,
                localPathDisplay = target.displayPath,
                status = status.name,
                averageSpeedBytesPerSec = avgSpeed,
                durationMillis = durationMs
            )
        )

        val doneCount = session.completedCount.incrementAndGet()
        if (doneCount >= session.totalFiles || session.cancelled.get()) {
            activeSessions.remove(sessionId)
            onProgressUpdate(null)
            if (success) {
                onToastEvent("Selesai menerima ${session.totalFiles} file dari ${session.senderAlias}")
            }
        }

        if (success) {
            sendJsonResponse(output, 200, "OK", """{"status":"ok","bytes":$written}""")
        } else {
            sendJsonResponse(output, 499, "Cancelled", """{"status":"${status.name.lowercase()}"}""")
        }
    }

    private fun handleCancel(output: OutputStream, query: Map<String, String>) {
        val sessionId = query["sessionId"].orEmpty()
        cancelSession(sessionId)
        sendJsonResponse(output, 200, "OK", """{"cancelled":true}""")
    }

    // ---- Web Share Mode ----

    private fun checkWebPin(headers: Map<String, String>, query: Map<String, String>): Boolean {
        val settings = settingsProvider()
        if (!settings.isPinEnabled) return true
        val pin = headers["x-landrop-pin"] ?: query["pin"]
        return pin == settings.securityPin
    }

    private fun handleWebIndex(output: OutputStream) {
        val settings = settingsProvider()
        if (!settings.webShareEnabled) {
            val disabledHtml = """
                <!DOCTYPE html><html lang="id"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>LanDrop Web Share</title>
                <style>body{font-family:sans-serif;background:#070d19;color:#e2e8f0;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;text-align:center}.box{max-width:420px;background:#0f172a;border:1px solid #24344f;border-radius:18px;padding:28px}</style>
                </head><body><div class="box"><h2>Web Share Nonaktif</h2><p>Aktifkan <b>Mode Web Share</b> pada aplikasi LanDrop di perangkat Android Anda untuk mengakses atau mengirim file lewat browser.</p></div></body></html>
            """.trimIndent()
            sendTextResponse(output, 503, "Service Unavailable", "text/html; charset=utf-8", disabledHtml)
            return
        }
        val html = WebShareHtmlBuilder.buildPage(
            deviceAlias = settings.deviceAlias,
            allowUpload = settings.webShareAllowUpload,
            pinRequired = settings.isPinEnabled
        )
        sendTextResponse(output, 200, "OK", "text/html; charset=utf-8", html)
    }

    private fun handleWebItems(
        output: OutputStream,
        headers: Map<String, String>,
        query: Map<String, String>
    ) {
        if (!settingsProvider().webShareEnabled) {
            sendJsonResponse(output, 503, "Service Unavailable", """{"error":"Web Share nonaktif"}""")
            return
        }
        if (!checkWebPin(headers, query)) {
            sendJsonResponse(output, 401, "Unauthorized", """{"error":"PIN salah"}""")
            return
        }
        val arr = JSONArray()
        for (item in webShareItemsProvider()) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("sizeBytes", item.sizeBytes)
                    put("mimeType", item.mimeType)
                    put("relativePath", item.relativePath ?: JSONObject.NULL)
                    put("isText", item.isText)
                    put("textContent", item.textContent ?: JSONObject.NULL)
                }
            )
        }
        val body = JSONObject().put("items", arr).toString()
        sendJsonResponse(output, 200, "OK", body)
    }

    private suspend fun handleWebDownload(
        output: OutputStream,
        rawId: String,
        headers: Map<String, String>,
        query: Map<String, String>,
        remoteIp: String
    ) {
        if (!settingsProvider().webShareEnabled) {
            sendTextResponse(output, 503, "Service Unavailable", "text/plain", "Web Share nonaktif")
            return
        }
        if (!checkWebPin(headers, query)) {
            sendTextResponse(output, 401, "Unauthorized", "text/plain", "PIN salah")
            return
        }
        val itemId = runCatching { URLDecoder.decode(rawId, "UTF-8") }.getOrDefault(rawId)
        val item = webShareItemsProvider().firstOrNull { it.id == itemId }
        if (item == null || item.isText) {
            sendTextResponse(output, 404, "Not Found", "text/plain", "File tidak ditemukan")
            return
        }

        val inputStream: InputStream = when {
            item.filePath != null -> FileInputStream(File(item.filePath))
            item.uri != null -> context.contentResolver.openInputStream(item.uri)
            else -> null
        } ?: run {
            sendTextResponse(output, 404, "Not Found", "text/plain", "Stream file tidak dapat dibuka")
            return
        }

        val safeName = FormatUtils.sanitizeFileName(item.name).replace("\"", "_")
        val started = System.currentTimeMillis()
        var sent = 0L
        val sessionId = "web-dl-${UUID.randomUUID().toString().take(8)}"

        inputStream.use { src ->
            val headerBlock = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${item.mimeType.ifBlank { "application/octet-stream" }}\r\n")
                if (item.sizeBytes > 0) append("Content-Length: ${item.sizeBytes}\r\n")
                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headerBlock.toByteArray(Charsets.UTF_8))
            val buffer = ByteArray(LanProtocol.STREAM_BUFFER_BYTES)
            var lastEmit = 0L
            while (true) {
                val read = src.read(buffer)
                if (read == -1) break
                output.write(buffer, 0, read)
                sent += read
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 150L) {
                    lastEmit = now
                    val speed = ((sent * 1000L) / (now - started).coerceAtLeast(1L))
                    val eta = if (speed > 0 && item.sizeBytes > sent) (item.sizeBytes - sent) / speed else 0L
                    onProgressUpdate(
                        ActiveTransferState(
                            sessionId = sessionId,
                            direction = TransferDirection.SENT,
                            peerAlias = "Browser ($remoteIp)",
                            peerAddress = remoteIp,
                            currentFileName = item.name,
                            currentFileIndex = 1,
                            totalFiles = 1,
                            currentFileBytes = sent,
                            currentFileTotalBytes = item.sizeBytes.coerceAtLeast(sent),
                            totalBytesTransferred = sent,
                            totalBytes = item.sizeBytes.coerceAtLeast(sent),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            phaseLabel = "Diunduh via Web Share…"
                        )
                    )
                }
            }
            output.flush()
        }
        onProgressUpdate(null)

        val durationMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        onHistoryRecorded(
            TransferHistoryEntity(
                sessionId = sessionId,
                fileName = item.name,
                fileSizeBytes = sent,
                mimeType = item.mimeType,
                direction = TransferDirection.SENT.name,
                transferType = TransferType.WEB_DOWNLOAD.name,
                peerName = "Browser Web ($remoteIp)",
                peerAddress = remoteIp,
                peerDeviceType = DeviceType.WEB.name,
                localUri = item.uri?.toString(),
                localPathDisplay = item.relativePath ?: item.name,
                status = TransferStatus.COMPLETED.name,
                averageSpeedBytesPerSec = (sent * 1000L) / durationMs,
                durationMillis = durationMs
            )
        )
        onToastEvent("${item.name} diunduh via Browser")
    }

    private suspend fun handleWebUpload(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        query: Map<String, String>,
        contentLength: Long,
        remoteIp: String
    ) {
        val settings = settingsProvider()
        if (!settings.webShareEnabled || !settings.webShareAllowUpload) {
            sendJsonResponse(output, 403, "Forbidden", """{"error":"Unggahan browser dinonaktifkan"}""")
            return
        }
        if (!checkWebPin(headers, query)) {
            sendJsonResponse(output, 401, "Unauthorized", """{"error":"PIN salah"}""")
            return
        }
        val rawName = query["fileName"] ?: "upload_${System.currentTimeMillis()}"
        val safeName = FormatUtils.sanitizeFileName(rawName)
        val mime = query["mimeType"]?.ifBlank { FileHelper.guessMimeType(safeName) }
            ?: FileHelper.guessMimeType(safeName)

        val target = FileHelper.createDestinationTarget(
            context = context,
            rawFileName = safeName,
            mimeType = mime,
            relativePath = null,
            customTreeUriString = settings.saveFolderUri,
            customFolderLabel = settings.saveFolderLabel
        )
        val started = System.currentTimeMillis()
        val sessionId = "web-ul-${UUID.randomUUID().toString().take(8)}"
        var written = 0L
        var success = false
        try {
            val buffer = ByteArray(LanProtocol.STREAM_BUFFER_BYTES)
            var lastEmit = 0L
            while (written < contentLength) {
                val toRead = minOf(buffer.size.toLong(), contentLength - written).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read == -1) break
                target.outputStream.write(buffer, 0, read)
                written += read
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 140L || written == contentLength) {
                    lastEmit = now
                    val speed = (written * 1000L) / (now - started).coerceAtLeast(1L)
                    val eta = if (speed > 0) (contentLength - written) / speed else -1L
                    onProgressUpdate(
                        ActiveTransferState(
                            sessionId = sessionId,
                            direction = TransferDirection.RECEIVED,
                            peerAlias = "Browser ($remoteIp)",
                            peerAddress = remoteIp,
                            currentFileName = safeName,
                            currentFileIndex = 1,
                            totalFiles = 1,
                            currentFileBytes = written,
                            currentFileTotalBytes = contentLength.coerceAtLeast(written),
                            totalBytesTransferred = written,
                            totalBytes = contentLength.coerceAtLeast(written),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            phaseLabel = "Menerima dari Web Share…"
                        )
                    )
                }
            }
            target.outputStream.flush()
            success = written == contentLength
        } catch (_: Exception) {
            success = false
        } finally {
            target.onFinalize(success)
            onProgressUpdate(null)
        }

        val durationMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        onHistoryRecorded(
            TransferHistoryEntity(
                sessionId = sessionId,
                fileName = safeName,
                fileSizeBytes = written,
                mimeType = mime,
                direction = TransferDirection.RECEIVED.name,
                transferType = TransferType.WEB_UPLOAD.name,
                peerName = "Browser Web ($remoteIp)",
                peerAddress = remoteIp,
                peerDeviceType = DeviceType.WEB.name,
                localUri = if (success) target.savedUriString else null,
                localPathDisplay = target.displayPath,
                status = if (success) TransferStatus.COMPLETED.name else TransferStatus.FAILED.name,
                averageSpeedBytesPerSec = (written * 1000L) / durationMs,
                durationMillis = durationMs
            )
        )

        if (success) {
            onToastEvent("File diterima via Browser: $safeName")
            sendJsonResponse(output, 200, "OK", """{"status":"ok","saved":"$safeName","bytes":$written}""")
        } else {
            sendJsonResponse(output, 500, "Internal Server Error", """{"error":"Unggahan tidak lengkap"}""")
        }
    }

    private suspend fun handleWebText(
        input: InputStream,
        output: OutputStream,
        headers: Map<String, String>,
        query: Map<String, String>,
        contentLength: Long,
        remoteIp: String
    ) {
        val settings = settingsProvider()
        if (!settings.webShareEnabled || !settings.webShareAllowUpload) {
            sendJsonResponse(output, 403, "Forbidden", """{"error":"Unggahan browser dinonaktifkan"}""")
            return
        }
        if (!checkWebPin(headers, query)) {
            sendJsonResponse(output, 401, "Unauthorized", """{"error":"PIN salah"}""")
            return
        }
        if (contentLength <= 0 || contentLength > 512 * 1024) {
            sendJsonResponse(output, 400, "Bad Request", """{"error":"Ukuran teks tidak valid"}""")
            return
        }
        val text = String(readFixedBytes(input, contentLength.toInt()), Charsets.UTF_8).trim()
        if (text.isEmpty()) {
            sendJsonResponse(output, 400, "Bad Request", """{"error":"Teks kosong"}""")
            return
        }
        onHistoryRecorded(
            TransferHistoryEntity(
                sessionId = "web-txt-${UUID.randomUUID().toString().take(8)}",
                fileName = text.lineSequence().firstOrNull()?.take(48)?.ifBlank { "Pesan Teks" } ?: "Pesan Teks",
                fileSizeBytes = text.toByteArray(Charsets.UTF_8).size.toLong(),
                mimeType = "text/plain",
                direction = TransferDirection.RECEIVED.name,
                transferType = TransferType.TEXT.name,
                peerName = "Browser Web ($remoteIp)",
                peerAddress = remoteIp,
                peerDeviceType = DeviceType.WEB.name,
                localUri = null,
                localPathDisplay = "Clipboard / Web Share",
                textPreview = text,
                status = TransferStatus.COMPLETED.name
            )
        )
        onToastEvent("Teks diterima dari Browser Web")
        sendJsonResponse(output, 200, "OK", """{"status":"ok"}""")
    }

    // ---- Low-level binary-safe HTTP helpers ----

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) break
            if (prev == '\r'.code) baos.write(prev)
            if (b != '\r'.code) baos.write(b)
            prev = b
            if (baos.size() > 16 * 1024) break
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    private fun readFixedBytes(input: InputStream, length: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val r = input.read(result, offset, length - offset)
            if (r == -1) break
            offset += r
        }
        return if (offset == length) result else result.copyOf(offset)
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrDefault(pair.substring(0, eq))
                val v = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrDefault(pair.substring(eq + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun sendCorsPreflight(output: OutputStream) {
        val res = "HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET,POST,OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type,X-LanDrop-Pin\r\nConnection: close\r\n\r\n"
        output.write(res.toByteArray(Charsets.UTF_8))
        output.flush()
    }

    private fun sendJsonResponse(output: OutputStream, code: Int, reason: String, json: String) {
        sendTextResponse(output, code, reason, "application/json; charset=utf-8", json)
    }

    private fun sendTextResponse(output: OutputStream, code: Int, reason: String, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }
}
