package com.paw.sms.bridge

import android.content.Context
import android.os.Build
import com.paw.sms.bridge.protocol.ActionResponse
import com.paw.sms.bridge.protocol.CampaignDetailResponse
import com.paw.sms.bridge.protocol.CampaignLogsResponse
import com.paw.sms.bridge.protocol.CreateCampaignRequest
import com.paw.sms.bridge.protocol.CreateCampaignResponse
import com.paw.sms.bridge.protocol.DeviceStatusResponse
import com.paw.sms.bridge.protocol.ErrorResponse
import com.paw.sms.bridge.protocol.HealthResponse
import com.paw.sms.bridge.protocol.PairRequest
import com.paw.sms.bridge.protocol.PairResponse
import com.paw.sms.bridge.protocol.WsEvent
import com.paw.sms.data.repository.CampaignRepository
import com.paw.sms.data.security.TokenStorage
import com.paw.sms.sms.CampaignController
import com.paw.sms.sms.SimManagerHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalBridgeServer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokenStorage: TokenStorage,
    private val networkAddressHelper: NetworkAddressHelper,
    private val campaignRepository: CampaignRepository,
    private val campaignController: CampaignController,
    private val simManagerHelper: SimManagerHelper,
    private val bridgeEventBus: BridgeEventBus,
    private val json: Json
) {
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private val wsClients = CopyOnWriteArrayList<Socket>()
    private val failedPairAttempts = AtomicInteger(0)

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var boundUrl: String = ""
        private set

    fun start(port: Int = tokenStorage.getBridgePort()): String {
        if (isRunning) return boundUrl

        val bindAddr: InetAddress = networkAddressHelper.getLocalBindAddress()
        val ss = ServerSocket(port, 50, bindAddr)
        serverSocket = ss
        isRunning = true
        boundUrl = "http://${bindAddr.hostAddress}:$port"

        val localScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = localScope

        localScope.launch {
            bridgeEventBus.events.collect { signal ->
                val campaign = campaignRepository.getCampaign(signal.campaignId)
                val event = WsEvent(
                    type = if (signal.recipientId != null) "recipient_updated" else "campaign_updated",
                    campaignId = signal.campaignId,
                    recipientId = signal.recipientId,
                    campaign = campaign
                )
                broadcastWs(json.encodeToString(event))
            }
        }

        acceptJob = localScope.launch {
            while (isRunning && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    if (!networkAddressHelper.isAllowedClientAddress(client.inetAddress)) {
                        client.close()
                        continue
                    }
                    localScope.launch { handleClient(client) }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    // Continue accepting valid local connections
                }
            }
        }

        return boundUrl
    }

    fun stop() {
        isRunning = false
        boundUrl = ""
        wsClients.forEach { runCatching { it.close() } }
        wsClients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        scope?.cancel()
        scope = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        try {
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val requestLine = readLineLimited(input, 4096) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            var headerBytes = 0
            while (true) {
                val line = readLineLimited(input, 8192) ?: break
                if (line.isEmpty()) break
                headerBytes += line.length
                if (headerBytes > MAX_HEADER_BYTES) {
                    writeJson(output, 431, ErrorResponse(error = "Headers too large", code = "HEADERS_TOO_LARGE"))
                    return
                }
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            if (method == "OPTIONS") {
                writeCorsPreflight(output)
                return
            }

            val pathOnly = rawTarget.substringBefore('?')
            val query = rawTarget.substringAfter('?', "")

            // WebSocket Upgrade
            if (headers["upgrade"]?.equals("websocket", ignoreCase = true) == true && pathOnly == "/ws") {
                val wsKey = headers["sec-websocket-key"]
                val queryToken = parseQueryParam(query, "token")
                val authHeaderToken = extractBearerToken(headers["authorization"])
                val token = queryToken ?: authHeaderToken
                if (wsKey.isNullOrBlank() || !tokenStorage.verifyToken(token)) {
                    writeJson(output, 401, ErrorResponse(error = "Unauthorized WebSocket", code = "UNAUTHORIZED"))
                    return
                }
                upgradeToWebSocket(socket, input, output, wsKey)
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            if (contentLength > MAX_BODY_BYTES) {
                writeJson(output, 413, ErrorResponse(error = "Payload exceeds 2 MB limit", code = "PAYLOAD_TOO_LARGE"))
                return
            }

            val bodyBytes = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)
            val bodyString = bodyBytes.toString(Charsets.UTF_8)

            routeHttp(method, pathOnly, headers, bodyString, output)
        } catch (_: Exception) {
            // Connection closed or timed out
        } finally {
            if (!wsClients.contains(socket)) {
                runCatching { socket.close() }
            }
        }
    }

    private suspend fun routeHttp(
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String,
        output: OutputStream
    ) {
        if (!path.startsWith("/api/")) {
            if (method == "GET") {
                serveStaticAsset(path, output)
            } else {
                writeJson(output, 405, ErrorResponse(error = "Method not allowed", code = "METHOD_NOT_ALLOWED"))
            }
            return
        }

        // Public local-LAN endpoints: health & pairing
        if (method == "GET" && path == "/api/v1/health") {
            val resp = HealthResponse(
                deviceName = "${Build.MANUFACTURER} ${Build.MODEL}",
                paired = tokenStorage.isPaired(),
                bridgeUrl = boundUrl
            )
            writeJson(output, 200, resp)
            return
        }

        if (method == "POST" && path == "/api/v1/pair") {
            if (failedPairAttempts.get() >= 5) {
                writeJson(output, 429, ErrorResponse(error = "Too many failed pairing attempts; regenerate PIN on phone", code = "RATE_LIMITED"))
                return
            }
            val req = runCatching { json.decodeFromString<PairRequest>(body) }.getOrNull()
            if (req == null || req.pin.isBlank()) {
                writeJson(output, 400, ErrorResponse(error = "Invalid pairing payload", code = "BAD_REQUEST"))
                return
            }
            if (!tokenStorage.verifyAndConsumePin(req.pin)) {
                failedPairAttempts.incrementAndGet()
                writeJson(output, 403, ErrorResponse(error = "Invalid or expired pairing PIN", code = "INVALID_PIN"))
                return
            }
            failedPairAttempts.set(0)
            val token = tokenStorage.issueNewToken(req.clientName.take(64))
            writeJson(
                output,
                200,
                PairResponse(
                    token = token,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}",
                    sims = simManagerHelper.getActiveSims()
                )
            )
            return
        }

        // All remaining /api/v1/* endpoints require valid Bearer token
        val bearer = extractBearerToken(headers["authorization"])
        if (!tokenStorage.verifyToken(bearer)) {
            writeJson(output, 401, ErrorResponse(error = "Unauthorized", code = "UNAUTHORIZED"))
            return
        }

        when {
            method == "GET" && path == "/api/v1/status" -> {
                val campaigns = campaignRepository.observeAllCampaigns().first()
                val active = campaigns.firstOrNull { it.status.isActive }
                val resp = DeviceStatusResponse(
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}",
                    paired = tokenStorage.isPaired(),
                    pairedClientName = tokenStorage.getPairedClientName(),
                    requireDeviceConfirmation = tokenStorage.isDeviceConfirmationRequired(),
                    sendSmsPermission = simManagerHelper.hasSendSmsPermission(),
                    readPhoneStatePermission = simManagerHelper.hasPhoneStatePermission(),
                    sims = simManagerHelper.getActiveSims(),
                    activeCampaign = active,
                    bridgeUrl = boundUrl
                )
                writeJson(output, 200, resp)
            }

            method == "GET" && path == "/api/v1/campaigns" -> {
                val campaigns = campaignRepository.observeAllCampaigns().first()
                writeJson(output, 200, campaigns)
            }

            method == "POST" && path == "/api/v1/campaigns" -> {
                val req = runCatching { json.decodeFromString<CreateCampaignRequest>(body) }.getOrNull()
                if (req == null || req.clientRequestId.isBlank() || req.messageTemplate.isBlank() || req.recipients.isEmpty()) {
                    writeJson(output, 400, ErrorResponse(error = "Invalid campaign request: name, message, and recipients are required", code = "BAD_REQUEST"))
                    return
                }
                if (req.recipients.size > MAX_CAMPAIGN_RECIPIENTS) {
                    writeJson(output, 400, ErrorResponse(error = "Max $MAX_CAMPAIGN_RECIPIENTS recipients per campaign", code = "TOO_MANY_RECIPIENTS"))
                    return
                }

                val requireConfirm = tokenStorage.isDeviceConfirmationRequired()
                val sims = simManagerHelper.getActiveSims()
                val selectedSim = sims.firstOrNull { it.subscriptionId == req.simSubscriptionId } ?: sims.firstOrNull()

                val (campaign, created) = campaignRepository.createOrGetCampaign(
                    clientRequestId = req.clientRequestId,
                    name = req.name,
                    messageTemplate = req.messageTemplate,
                    recipients = req.recipients,
                    simSubscriptionId = selectedSim?.subscriptionId ?: req.simSubscriptionId,
                    simDisplayName = selectedSim?.displayName ?: "Default SIM",
                    batchSize = req.batchSize,
                    delayMs = req.delayMs,
                    defaultRegion = tokenStorage.getDefaultRegion(),
                    sourceOrigin = "web-bridge",
                    confirmedByUser = !requireConfirm
                )

                if (created && !requireConfirm) {
                    campaignController.confirmAndStart(campaign.id)
                }

                bridgeEventBus.emitCampaignUpdate(campaign.id, null)
                writeJson(
                    output,
                    if (created) 201 else 200,
                    CreateCampaignResponse(
                        campaign = campaign,
                        created = created,
                        awaitingDeviceConfirmation = requireConfirm && !campaign.confirmedByUser
                    )
                )
            }

            method == "GET" && path.matches(Regex("^/api/v1/campaigns/[^/]+$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/")
                val campaign = campaignRepository.getCampaign(id)
                if (campaign == null) {
                    writeJson(output, 404, ErrorResponse(error = "Campaign not found", code = "NOT_FOUND"))
                    return
                }
                val recipients = campaignRepository.getCampaignRecipients(id)
                writeJson(output, 200, CampaignDetailResponse(campaign, recipients))
            }

            method == "GET" && path.matches(Regex("^/api/v1/campaigns/[^/]+/logs$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/logs")
                val logs = campaignRepository.getCampaignLogs(id)
                writeJson(output, 200, CampaignLogsResponse(id, logs))
            }

            method == "GET" && path.matches(Regex("^/api/v1/campaigns/[^/]+/export$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/export")
                val bundle = campaignRepository.exportTransferBundle(id)
                if (bundle == null) {
                    writeJson(output, 404, ErrorResponse(error = "Campaign not found", code = "NOT_FOUND"))
                    return
                }
                writeJson(output, 200, bundle)
            }

            method == "POST" && path.matches(Regex("^/api/v1/campaigns/[^/]+/pause$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/pause")
                campaignController.pause(id)
                writeJson(output, 200, ActionResponse(true, "Campaign paused", campaignRepository.getCampaign(id)))
            }

            method == "POST" && path.matches(Regex("^/api/v1/campaigns/[^/]+/resume$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/resume")
                campaignController.resume(id)
                writeJson(output, 200, ActionResponse(true, "Campaign resumed", campaignRepository.getCampaign(id)))
            }

            method == "POST" && path.matches(Regex("^/api/v1/campaigns/[^/]+/cancel$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/cancel")
                campaignController.cancel(id)
                writeJson(output, 200, ActionResponse(true, "Campaign cancelled", campaignRepository.getCampaign(id)))
            }

            method == "POST" && path.matches(Regex("^/api/v1/campaigns/[^/]+/retry$")) -> {
                val id = path.removePrefix("/api/v1/campaigns/").removeSuffix("/retry")
                val retried = campaignController.retryFailed(id)
                writeJson(output, 200, ActionResponse(true, "Retried $retried failed recipients", campaignRepository.getCampaign(id)))
            }

            else -> {
                writeJson(output, 404, ErrorResponse(error = "Endpoint not found", code = "NOT_FOUND"))
            }
        }
    }

    private fun serveStaticAsset(rawPath: String, output: OutputStream) {
        val cleanPath = rawPath.removePrefix("/").ifEmpty { "index.html" }
        if (cleanPath.contains("..")) {
            writeJson(output, 403, ErrorResponse(error = "Forbidden", code = "FORBIDDEN"))
            return
        }

        val assetPath = "web/$cleanPath"
        val bytes = try {
            context.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {
            try {
                context.assets.open("web/index.html").use { it.readBytes() }
            } catch (_: Exception) {
                null
            }
        }

        if (bytes == null) {
            val body = "PAW Local Bridge is active. Web assets not bundled in this build."
            writeResponse(output, 200, "text/plain; charset=utf-8", body.toByteArray())
            return
        }

        val mime = when {
            cleanPath.endsWith(".html") -> "text/html; charset=utf-8"
            cleanPath.endsWith(".js") || cleanPath.endsWith(".mjs") -> "application/javascript; charset=utf-8"
            cleanPath.endsWith(".css") -> "text/css; charset=utf-8"
            cleanPath.endsWith(".json") -> "application/json; charset=utf-8"
            cleanPath.endsWith(".svg") -> "image/svg+xml"
            cleanPath.endsWith(".png") -> "image/png"
            else -> "application/octet-stream"
        }
        writeResponse(output, 200, mime, bytes)
    }

    private fun upgradeToWebSocket(
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        wsKey: String
    ) {
        val acceptSeed = "${wsKey.trim()}258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptSeed.toByteArray(Charsets.UTF_8))
        val acceptKey = Base64.getEncoder().encodeToString(sha1)

        val handshake = buildString {
            append("HTTP/1.1 101 Switching Protocols\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Accept: $acceptKey\r\n")
            append("\r\n")
        }
        output.write(handshake.toByteArray(Charsets.US_ASCII))
        output.flush()

        socket.soTimeout = 0
        wsClients.add(socket)

        try {
            while (isRunning && !socket.isClosed) {
                val b0 = input.read()
                if (b0 == -1) break
                val b1 = input.read()
                if (b1 == -1) break

                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                if (len == 126L) {
                    len = ((input.read() shl 8) or input.read()).toLong()
                } else if (len == 127L) {
                    var ext = 0L
                    repeat(8) { ext = (ext shl 8) or input.read().toLong() }
                    len = ext
                }
                if (len > MAX_BODY_BYTES) break

                val maskKey = if (masked) ByteArray(4) { input.read().toByte() } else null
                val payload = ByteArray(len.toInt())
                var read = 0
                while (read < payload.size) {
                    val r = input.read(payload, read, payload.size - read)
                    if (r == -1) break
                    read += r
                }
                if (maskKey != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                    }
                }

                when (opcode) {
                    0x8 -> break // Close
                    0x9 -> sendWsFrame(output, 0xA, payload) // Pong
                    0x1 -> {
                        val msg = payload.toString(Charsets.UTF_8)
                        if (msg.contains("ping")) {
                            sendWsFrame(output, 0x1, json.encodeToString(WsEvent(type = "pong")).toByteArray())
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Client disconnected
        } finally {
            wsClients.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun broadcastWs(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        for (client in wsClients) {
            try {
                synchronized(client) {
                    sendWsFrame(client.getOutputStream(), 0x1, bytes)
                }
            } catch (_: Exception) {
                wsClients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun sendWsFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        val out = ByteArrayOutputStream()
        out.write(0x80 or (opcode and 0x0F))
        when {
            payload.size <= 125 -> out.write(payload.size)
            payload.size <= 65535 -> {
                out.write(126)
                out.write((payload.size shr 8) and 0xFF)
                out.write(payload.size and 0xFF)
            }
            else -> {
                out.write(127)
                val len = payload.size.toLong()
                for (shift in 56 downTo 0 step 8) {
                    out.write(((len shr shift) and 0xFF).toInt())
                }
            }
        }
        out.write(payload)
        output.write(out.toByteArray())
        output.flush()
    }

    private inline fun <reified T> writeJson(output: OutputStream, status: Int, data: T) {
        val body = json.encodeToString(data).toByteArray(Charsets.UTF_8)
        writeResponse(output, status, "application/json; charset=utf-8", body)
    }

    private fun writeCorsPreflight(output: OutputStream) {
        val headers = buildString {
            append("HTTP/1.1 204 No Content\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Access-Control-Max-Age: 600\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    private fun writeResponse(output: OutputStream, status: Int, contentType: String, body: ByteArray) {
        val statusText = when (status) {
            200 -> "OK"
            201 -> "Created"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            413 -> "Payload Too Large"
            429 -> "Too Many Requests"
            431 -> "Request Header Fields Too Large"
            else -> "Error"
        }
        val header = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type\r\n")
            append("Access-Control-Allow-Private-Network: true\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(body)
        output.flush()
    }

    private fun extractBearerToken(authHeader: String?): String? {
        if (authHeader.isNullOrBlank()) return null
        return if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
            authHeader.substring(7).trim()
        } else null
    }

    private fun parseQueryParam(query: String, key: String): String? {
        if (query.isBlank()) return null
        return query.split('&')
            .map { it.split('=', limit = 2) }
            .firstOrNull { it[0] == key }
            ?.getOrNull(1)
            ?.let { URLDecoder.decode(it, "UTF-8") }
    }

    private fun readLineLimited(input: InputStream, maxLen: Int): String? {
        val buf = ByteArrayOutputStream()
        while (buf.size() < maxLen) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString(Charsets.UTF_8.name())
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val data = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(data, offset, count - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == count) data else data.copyOf(offset)
    }

    fun resetPairingRateLimit() {
        failedPairAttempts.set(0)
    }

    companion object {
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024
        private const val MAX_CAMPAIGN_RECIPIENTS = 5000
    }
}
