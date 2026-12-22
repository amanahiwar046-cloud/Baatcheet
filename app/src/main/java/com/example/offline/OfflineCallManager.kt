package com.example.offline

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.example.data.ActiveCallSession
import com.example.data.CallPhase
import com.example.data.CallType
import com.example.data.local.ContactEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.math.sqrt

/**
 * Handles peer-to-peer offline/LAN UDP PCM voice streaming (port 45889) and call session state.
 * Works without internet on Wi-Fi Direct / local hotspot and over standard IP networks when online.
 */
class OfflineCallManager(private val context: Context) {

    companion object {
        const val AUDIO_PORT = 45889
        private const val SAMPLE_RATE = 16_000
        private const val PACKET_SAMPLES = 320 // 20 ms at 16kHz
        private const val PACKET_BYTES = PACKET_SAMPLES * 2
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    // Separate throttled flow so mic noise never triggers full-screen/root recompositions
    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()
    private var lastMicEmitMs: Long = 0L

    private fun emitMicLevel(level: Float) {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = _micLevel.value
        val forceZero = level == 0f && prev != 0f
        if (forceZero || (now - lastMicEmitMs >= 100L && kotlin.math.abs(level - prev) > 0.03f)) {
            lastMicEmitMs = now
            _micLevel.value = level
        }
    }

    private var timerJob: Job? = null
    private var audioSendJob: Job? = null
    private var audioReceiveJob: Job? = null
    private var udpSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startCall(
        contact: ContactEntity,
        callType: CallType,
        transportHint: String,
        isNetworkOnline: Boolean
    ) {
        if (_activeCall.value != null) return

        val hasIp = contact.hostIp.isNotBlank()
        val initialNote = when {
            hasIp -> "Calling ${contact.hostIp} ($transportHint)…"
            isNetworkOnline -> "Internet ready · waiting for peer IP"
            else -> "No direct peer IP — local call preview"
        }

        _activeCall.value = ActiveCallSession(
            contactId = contact.id,
            contactName = contact.displayName,
            accentIndex = contact.accentIndex,
            hostIp = contact.hostIp,
            callType = callType,
            phase = CallPhase.RINGING,
            isSpeakerOn = (callType == CallType.VIDEO),
            isVideoEnabled = (callType == CallType.VIDEO),
            statusNote = initialNote
        )

        audioManager?.let { am ->
            runCatching {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = (callType == CallType.VIDEO)
            }
        }

        if (hasIp) {
            beginUdpVoiceStream(contact.hostIp)
            scope.launch {
                delay(1_200L)
                val current = _activeCall.value ?: return@launch
                if (current.phase == CallPhase.RINGING) {
                    _activeCall.update {
                        it?.copy(
                            phase = CallPhase.CONNECTED,
                            statusNote = "Live via $transportHint · Direct UDP"
                        )
                    }
                    startTimer()
                }
            }
        } else {
            // Honest single-device / unreachable peer state — allow local mic/camera preview
            scope.launch {
                delay(1_400L)
                val current = _activeCall.value ?: return@launch
                if (current.phase == CallPhase.RINGING) {
                    _activeCall.update {
                        it?.copy(
                            phase = CallPhase.NO_PEER_REACHABLE,
                            statusNote = if (isNetworkOnline) {
                                "Peer IP not set · add IP or test local preview"
                            } else {
                                "Peer out of Wi-Fi Direct range · local preview"
                            }
                        )
                    }
                    if (hasAudioPermission()) startLocalMicMeter()
                }
            }
        }
    }

    fun startLocalPreviewCall() {
        val current = _activeCall.value ?: return
        if (current.phase == CallPhase.CONNECTED) return
        _activeCall.update {
            it?.copy(
                phase = CallPhase.CONNECTED,
                statusNote = "Local Preview Active (Mic & Camera Test)"
            )
        }
        startTimer()
        if (hasAudioPermission() && audioSendJob == null) {
            startLocalMicMeter()
        }
    }

    fun toggleMute() {
        var nowMuted = false
        _activeCall.update {
            nowMuted = !(it?.isMuted ?: false)
            it?.copy(isMuted = nowMuted)
        }
        if (nowMuted) _micLevel.value = 0f
    }

    fun toggleSpeaker() {
        val next = !(_activeCall.value?.isSpeakerOn ?: false)
        runCatching { audioManager?.isSpeakerphoneOn = next }
        _activeCall.update { it?.copy(isSpeakerOn = next) }
    }

    fun toggleVideo() {
        _activeCall.update { it?.copy(isVideoEnabled = !it.isVideoEnabled) }
    }

    fun flipCamera() {
        _activeCall.update { it?.copy(useFrontCamera = !it.useFrontCamera) }
    }

    /**
     * Ends the current call and returns a snapshot for persisting to Room call_logs.
     */
    fun endCall(): ActiveCallSession? {
        val snapshot = _activeCall.value
        timerJob?.cancel()
        audioSendJob?.cancel()
        audioReceiveJob?.cancel()
        timerJob = null
        audioSendJob = null
        audioReceiveJob = null

        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null

        runCatching { udpSocket?.close() }
        udpSocket = null

        audioManager?.let { am ->
            runCatching {
                am.mode = AudioManager.MODE_NORMAL
                am.isSpeakerphoneOn = false
            }
        }

        _micLevel.value = 0f
        _activeCall.value = null
        return snapshot
    }

    @SuppressLint("MissingPermission")
    private fun beginUdpVoiceStream(remoteIp: String) {
        if (!hasAudioPermission()) return
        audioSendJob = scope.launch {
            runCatching {
                val targetAddr = InetAddress.getByName(remoteIp.trim())
                val socket = DatagramSocket(AUDIO_PORT)
                udpSocket = socket

                val minRecBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(PACKET_BYTES * 2)

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minRecBuf
                )
                audioRecord = recorder
                recorder.startRecording()

                startUdpReceiveLoop(socket)

                val buffer = ByteArray(PACKET_BYTES)
                while (isActive && _activeCall.value != null) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val muted = _activeCall.value?.isMuted ?: false
                        val level = if (muted) 0f else computeRmsLevel(buffer, read)
                        emitMicLevel(level)
                        if (!muted) {
                            val packet = DatagramPacket(buffer, read, targetAddr, AUDIO_PORT)
                            runCatching { socket.send(packet) }
                        }
                    }
                }
            }
        }
    }

    private fun startUdpReceiveLoop(socket: DatagramSocket) {
        audioReceiveJob = scope.launch {
            runCatching {
                val minPlayBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(PACKET_BYTES * 2)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minPlayBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                audioTrack = track
                track.play()

                val buffer = ByteArray(PACKET_BYTES * 2)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    if (packet.length > 0) {
                        track.write(packet.data, 0, packet.length)
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocalMicMeter() {
        audioSendJob?.cancel()
        audioSendJob = scope.launch {
            runCatching {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(PACKET_BYTES * 2)
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                audioRecord = recorder
                recorder.startRecording()
                val buf = ByteArray(PACKET_BYTES)
                while (isActive && _activeCall.value != null) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        val muted = _activeCall.value?.isMuted ?: false
                        val lvl = if (muted) 0f else computeRmsLevel(buf, read)
                        emitMicLevel(lvl)
                    }
                }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _activeCall.value != null) {
                delay(1_000L)
                _activeCall.update { it?.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    private fun computeRmsLevel(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            val norm = s / 32768.0
            sum += norm * norm
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        return (sqrt(sum / samples).toFloat() * 4.5f).coerceIn(0f, 1f)
    }
}
