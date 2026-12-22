package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ActiveCallSession
import com.example.data.CallPhase
import com.example.data.CallType
import com.example.data.Formatters
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ActiveCallScreen(
    session: ActiveCallSession,
    micLevelFlow: StateFlow<Float>,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideo: () -> Unit,
    onFlipCamera: () -> Unit,
    onStartLocalPreview: () -> Unit,
    onEndCall: () -> Unit
) {
    BackHandler(onBack = onEndCall)

    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPermission = result[Manifest.permission.RECORD_AUDIO] ?: hasAudioPermission
        hasCameraPermission = result[Manifest.permission.CAMERA] ?: hasCameraPermission
    }

    LaunchedEffect(session.callType) {
        val needed = buildList {
            if (!hasAudioPermission) add(Manifest.permission.RECORD_AUDIO)
            if (session.callType == CallType.VIDEO && !hasCameraPermission) add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
    }

    val showCamera = session.callType == CallType.VIDEO && session.isVideoEnabled && hasCameraPermission

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A3329), Color(0xFF0B1915), Color(0xFF08100E))
                )
            )
    ) {
        // Real CameraX live preview behind video call controls
        if (showCamera) {
            CameraPreviewView(
                useFrontCamera = session.useFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top call status badge
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.14f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = Color(0xFF5CD6B0),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (session.callType == CallType.VIDEO) "BaatCheet Video Call" else "BaatCheet Voice Call",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(Modifier.height(34.dp))

            if (!showCamera) {
                CallAvatarWithPulse(
                    contactName = session.contactName,
                    accentIndex = session.accentIndex,
                    isRinging = session.phase == CallPhase.RINGING,
                    micLevelFlow = micLevelFlow
                )
                Spacer(Modifier.height(20.dp))
            } else {
                Spacer(Modifier.height(12.dp))
            }

            Text(
                text = session.contactName,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when (session.phase) {
                    CallPhase.CONNECTED -> Formatters.formatDuration(session.elapsedSeconds * 1000L)
                    CallPhase.RINGING -> "Ringing…"
                    CallPhase.NO_PEER_REACHABLE -> "Peer Not Reachable"
                    else -> "Ending…"
                },
                color = Color(0xFF5CD6B0),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = session.statusNote,
                color = Color.White.copy(alpha = 0.78f),
                style = MaterialTheme.typography.bodySmall
            )

            // Live mic activity bar (isolated leaf composable)
            if (hasAudioPermission && !session.isMuted) {
                Spacer(Modifier.height(14.dp))
                LiveMicLevelBar(micLevelFlow = micLevelFlow)
            }

            if (session.phase == CallPhase.NO_PEER_REACHABLE) {
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onStartLocalPreview,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B8A6B)),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("start_local_call_preview_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Local Mic & Camera")
                }
            }

            Spacer(Modifier.weight(1f))

            // Bottom circular call control bar
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = Color.Black.copy(alpha = 0.42f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallControlCircle(
                        icon = if (session.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        label = if (session.isMuted) "Unmute" else "Mute",
                        active = session.isMuted,
                        onClick = onToggleMute,
                        testTag = "call_mute_button"
                    )
                    CallControlCircle(
                        icon = Icons.Filled.VolumeUp,
                        label = "Speaker",
                        active = session.isSpeakerOn,
                        onClick = onToggleSpeaker,
                        testTag = "call_speaker_button"
                    )
                    if (session.callType == CallType.VIDEO) {
                        CallControlCircle(
                            icon = if (session.isVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            label = "Video",
                            active = !session.isVideoEnabled,
                            onClick = onToggleVideo,
                            testTag = "call_video_toggle_button"
                        )
                        CallControlCircle(
                            icon = Icons.Filled.Cameraswitch,
                            label = "Flip",
                            active = false,
                            onClick = onFlipCamera,
                            testTag = "call_flip_camera_button"
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD64541))
                                .clickable(onClick = onEndCall)
                                .testTag("end_call_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CallEnd,
                                contentDescription = "End call",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("End", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallAvatarWithPulse(
    contactName: String,
    accentIndex: Int,
    isRinging: Boolean,
    micLevelFlow: StateFlow<Float>
) {
    val micLevel by micLevelFlow.collectAsStateWithLifecycle()
    val ringScale = if (isRinging) {
        val pulse = rememberInfiniteTransition(label = "call_pulse")
        val animated by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ring_scale"
        )
        animated
    } else {
        1f + micLevel * 0.28f
    }

    Box(
        modifier = Modifier.size(168.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isRinging || micLevel > 0.08f) {
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .background(Color(0xFF5CD6B0).copy(alpha = 0.22f))
            )
        }
        ContactAvatar(
            name = contactName,
            accentIndex = accentIndex,
            size = 112.dp,
            showOnlineDot = false
        )
    }
}

@Composable
private fun LiveMicLevelBar(micLevelFlow: StateFlow<Float>) {
    val micLevel by micLevelFlow.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .width(120.dp)
            .height(5.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.16f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction = micLevel.coerceIn(0.06f, 1f))
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF5CD6B0))
        )
    }
}

@Composable
private fun CallControlCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color.White.copy(alpha = 0.16f))
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color(0xFF0E1614) else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun CameraPreviewView(
    useFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    DisposableEffect(useFrontCamera) {
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = future.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
            }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching {
                if (future.isDone) future.get().unbindAll()
            }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
