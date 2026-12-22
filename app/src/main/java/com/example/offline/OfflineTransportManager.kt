package com.example.offline

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.NearbyPeer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

data class IncomingOfflinePacket(
    val senderName: String,
    val senderDeviceId: String,
    val messageId: String,
    val text: String,
    val mediaType: String,
    val localMediaPath: String?,
    val mimeType: String,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val durationMs: Long,
    val timestamp: Long
)

class OfflineTransportManager(
    private val context: Context,
    private val onPacketReceived: suspend (IncomingOfflinePacket) -> Unit
) {
    companion object {
        const val PORT = 45888
        private const val CONNECT_TIMEOUT_MS = 3500
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var receiverRegistered = false

    private val wifiP2pManager: WifiP2pManager? =
        runCatching { context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager }.getOrNull()
    private var p2pChannel: WifiP2pManager.Channel? = null

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<NearbyPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<NearbyPeer>> = _discoveredPeers.asStateFlow()

    private val _localIpAddress = MutableStateFlow("Unavailable")
    val localIpAddress: StateFlow<String> = _localIpAddress.asStateFlow()

    private val _statusMessage = MutableStateFlow("Ready for offline P2P")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasNearbyPermission()) {
                        wifiP2pManager?.requestPeers(p2pChannel) { deviceList: WifiP2pDeviceList ->
                            val peers = deviceList.deviceList.map { device ->
                                NearbyPeer(
                                    deviceAddress = device.deviceAddress ?: "",
                                    deviceName = device.deviceName ?: "Nearby Phone",
                                    hostIp = null,
                                    port = PORT,
                                    isConnected = device.status == 0,
                                    signalLabel = "Wi-Fi Direct"
                                )
                            }
                            _discoveredPeers.value = peers
                            _statusMessage.value = if (peers.isEmpty()) {
                                "No nearby Wi-Fi Direct phones found"
                            } else {
                                "Found ${peers.size} nearby phone(s)"
                            }
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        _statusMessage.value = "Enable Wi-Fi for nearby P2P discovery"
                    }
                }
            }
        }
    }

    fun hasNearbyPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun startServer() {
        _localIpAddress.value = findLocalIpv4()
        if (_isServerRunning.value) return
        scope.launch {
            runCatching {
                val socket = ServerSocket(PORT)
                serverSocket = socket
                _isServerRunning.value = true
                _statusMessage.value = "Listening on ${_localIpAddress.value}:$PORT"
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClientSocket(client) }
                }
            }.onFailure {
                _isServerRunning.value = false
                _statusMessage.value = "Local socket paused (${it.localizedMessage ?: "port busy"})"
            }
        }
    }

    fun stopServer() {
        _isServerRunning.value = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        unregisterP2pReceiver()
        _statusMessage.value = "Strict Offline Mode — messages will queue"
    }

    @SuppressLint("MissingPermission")
    fun startNearbyDiscovery() {
        _localIpAddress.value = findLocalIpv4()
        val manager = wifiP2pManager
        if (manager == null) {
            _statusMessage.value = "Wi-Fi Direct unavailable on this device — use direct IP or Queue"
            return
        }
        if (!hasNearbyPermission()) {
            _statusMessage.value = "Grant Nearby Wi-Fi permission to scan phones"
            return
        }
        if (p2pChannel == null) {
            p2pChannel = manager.initialize(context, Looper.getMainLooper(), null)
        }
        registerP2pReceiver()
        _isScanning.value = true
        _statusMessage.value = "Scanning nearby phones via Wi-Fi Direct…"

        runCatching {
            manager.discoverPeers(p2pChannel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _statusMessage.value = "Wi-Fi Direct scan active"
                    scope.launch {
                        kotlinx.coroutines.delay(6000)
                        _isScanning.value = false
                    }
                }

                override fun onFailure(reason: Int) {
                    _isScanning.value = false
                    _statusMessage.value = when (reason) {
                        WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct not supported on this device"
                        WifiP2pManager.BUSY -> "Wi-Fi radio busy, try again shortly"
                        else -> "Turn on Wi-Fi to discover nearby phones"
                    }
                }
            })
        }.onFailure {
            _isScanning.value = false
            _statusMessage.value = "Could not start Wi-Fi Direct scan"
        }
    }

    suspend fun sendPacketToPeer(
        hostIp: String,
        port: Int = PORT,
        senderName: String,
        senderDeviceId: String,
        messageId: String,
        text: String,
        mediaType: String,
        localMediaPath: String?,
        mimeType: String,
        originalSizeBytes: Long,
        compressedSizeBytes: Long,
        durationMs: Long,
        timestamp: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (hostIp.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Peer out of Wi-Fi Direct range"))
        }
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(hostIp.trim(), port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = 15_000
                val out = DataOutputStream(socket.getOutputStream())
                val mediaFile = localMediaPath?.let { File(it) }?.takeIf { it.exists() }
                val payloadLen = mediaFile?.length() ?: 0L

                val header = JSONObject().apply {
                    put("senderName", senderName)
                    put("senderDeviceId", senderDeviceId)
                    put("messageId", messageId)
                    put("text", text)
                    put("mediaType", mediaType)
                    put("mimeType", mimeType)
                    put("originalSizeBytes", originalSizeBytes)
                    put("compressedSizeBytes", compressedSizeBytes)
                    put("durationMs", durationMs)
                    put("timestamp", timestamp)
                    put("payloadLength", payloadLen)
                }.toString().toByteArray(Charsets.UTF_8)

                out.writeInt(header.size)
                out.write(header)

                if (mediaFile != null && payloadLen > 0L) {
                    FileInputStream(mediaFile).use { input ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                    }
                }
                out.flush()
            }
        }
    }

    private suspend fun handleClientSocket(socket: Socket) {
        runCatching {
            socket.use { client ->
                client.soTimeout = 15_000
                val input = DataInputStream(client.getInputStream())
                val headerLength = input.readInt()
                if (headerLength <= 0 || headerLength > 64 * 1024) return
                val headerBytes = ByteArray(headerLength)
                input.readFully(headerBytes)
                val json = JSONObject(String(headerBytes, Charsets.UTF_8))

                val mediaType = json.optString("mediaType", "NONE")
                val payloadLen = json.optLong("payloadLength", 0L).coerceAtLeast(0L)
                var savedPath: String? = null

                if (mediaType != "NONE" && payloadLen > 0L && payloadLen < 200L * 1024L * 1024L) {
                    val subDir = if (mediaType == "VIDEO") "media/videos" else "media/images"
                    val ext = if (mediaType == "VIDEO") "mp4" else "jpg"
                    val dir = File(context.filesDir, subDir).apply { mkdirs() }
                    val dest = File(dir, "rx_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}.$ext")
                    FileOutputStream(dest).use { out ->
                        var remaining = payloadLen
                        val buffer = ByteArray(32 * 1024)
                        while (remaining > 0L) {
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = input.read(buffer, 0, toRead)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            remaining -= read
                        }
                    }
                    savedPath = dest.absolutePath
                }

                onPacketReceived(
                    IncomingOfflinePacket(
                        senderName = json.optString("senderName", "Nearby Peer"),
                        senderDeviceId = json.optString("senderDeviceId", UUID.randomUUID().toString().take(8)),
                        messageId = json.optString("messageId", "rx_${UUID.randomUUID()}"),
                        text = json.optString("text", ""),
                        mediaType = mediaType,
                        localMediaPath = savedPath,
                        mimeType = json.optString("mimeType", ""),
                        originalSizeBytes = json.optLong("originalSizeBytes", payloadLen),
                        compressedSizeBytes = json.optLong("compressedSizeBytes", payloadLen),
                        durationMs = json.optLong("durationMs", 0L),
                        timestamp = json.optLong("timestamp", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun registerP2pReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(p2pReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(p2pReceiver, filter)
            }
            receiverRegistered = true
        }
    }

    private fun unregisterP2pReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(p2pReceiver) }
        receiverRegistered = false
    }

    private fun findLocalIpv4(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.asSequence()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList().asSequence() }
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress }
                ?.hostAddress ?: "Offline (no LAN IP)"
        }.getOrDefault("Offline")
    }
}
