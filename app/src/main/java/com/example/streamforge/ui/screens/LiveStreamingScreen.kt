package com.example.streamforge.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.streamforge.auth.GoogleAuth
import com.example.streamforge.live.LIVE_CATEGORIES
import com.example.streamforge.live.LiveBroadcastMode
import com.example.streamforge.live.LiveBroadcastService
import com.example.streamforge.live.LiveCriterion
import com.example.streamforge.live.LiveOrientation
import com.example.streamforge.live.LivePlatformPreset
import com.example.streamforge.live.LivePreferences
import com.example.streamforge.live.LiveQualityPreset
import com.example.streamforge.live.LiveStatus
import com.example.streamforge.live.LiveStreamConfig
import com.example.streamforge.model.AuthAccount
import com.example.streamforge.ui.components.StatusPill
import com.example.streamforge.ui.components.formatBytes
import com.example.streamforge.util.BatteryOptimizationHelper
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class NetworkReadiness(
    val connected: Boolean,
    val label: String,
    val upstreamKbps: Int,
)

private fun checkNetworkReadiness(context: Context): NetworkReadiness {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return NetworkReadiness(false, "Network unavailable", 0)
    val network = cm.activeNetwork ?: return NetworkReadiness(false, "No internet connection", 0)
    val caps = cm.getNetworkCapabilities(network) ?: return NetworkReadiness(false, "No internet connection", 0)
    val transport = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        else -> "Connected"
    }
    return NetworkReadiness(true, transport, caps.linkUpstreamBandwidthKbps.coerceAtLeast(0))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveStreamingScreen(
    authAccount: AuthAccount?,
    onOpenAccountManager: () -> Unit,
    onOpenDownloadsTab: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val livePrefs = remember(context) { LivePreferences(context) }
    var config by remember { mutableStateOf(livePrefs.load()) }
    var showStreamKey by remember { mutableStateOf(false) }
    var showDesktopStudioDialog by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    val telemetry by LiveBroadcastService.telemetry.collectAsStateWithLifecycle()
    val googleAuth = remember(context) { GoogleAuth(context) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun updateConfig(next: LiveStreamConfig) {
        config = next
        livePrefs.save(next)
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refreshTick++
        if (!granted) {
            updateConfig(config.copy(micEnabled = false))
            onShowMessage("Microphone permission denied — streaming screen video without mic")
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        refreshTick++
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            livePrefs.save(config)
            LiveBroadcastService.start(
                context = context,
                resultCode = result.resultCode,
                data = result.data!!,
                config = config,
            )
            onShowMessage(
                if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                    "Starting live stream — switch to your game anytime"
                } else {
                    "Screen recording started — saved to Downloaded Videos"
                },
            )
        } else {
            onShowMessage("Screen capture permission canceled")
        }
    }

    LaunchedEffect(countdownRemaining) {
        if (countdownRemaining > 0) {
            delay(1000L)
            if (countdownRemaining == 1) {
                countdownRemaining = 0
                LiveBroadcastService.clearError()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            } else {
                countdownRemaining--
            }
        }
    }

    val hasMicPerm = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val hasNotifPerm = remember(refreshTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val isBatteryUnrestricted = remember(refreshTick) {
        BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
    }
    val network = remember(refreshTick) { checkNetworkReadiness(context) }

    val rtmpUrlValid = config.rtmpUrl.trim().startsWith("rtmp://", true) ||
        config.rtmpUrl.trim().startsWith("rtmps://", true)
    val streamKeyReady = config.mode == LiveBroadcastMode.LOCAL_RECORD || config.streamKey.isNotBlank()
    val networkEnough = config.mode == LiveBroadcastMode.LOCAL_RECORD ||
        (network.connected && (network.upstreamKbps == 0 || network.upstreamKbps >= config.quality.minUploadKbps))

    val criteria = remember(authAccount, network, hasNotifPerm, hasMicPerm, config, refreshTick) {
        buildList {
            add(
                LiveCriterion(
                    id = "login",
                    label = "Account Signed In",
                    detail = authAccount?.let { "${it.displayName} (${it.email})" }
                        ?: "Sign in to verify your account before going live",
                    passed = authAccount != null,
                    required = true,
                    actionLabel = if (authAccount == null) "Sign In" else null,
                ),
            )
            if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                add(
                    LiveCriterion(
                        id = "network",
                        label = "Upload Connection",
                        detail = if (!network.connected) {
                            "Offline — connect to Wi-Fi or Mobile Data"
                        } else if (network.upstreamKbps > 0) {
                            val mbps = String.format(Locale.US, "%.1f Mbps", network.upstreamKbps / 1000.0)
                            val need = String.format(Locale.US, "%.1f Mbps", config.quality.minUploadKbps / 1000.0)
                            "${network.label} • ~$mbps est. upload (rec. $need for ${config.quality.shortLabel})"
                        } else {
                            "${network.label} connected"
                        },
                        passed = networkEnough,
                        required = true,
                    ),
                )
                add(
                    LiveCriterion(
                        id = "rtmp",
                        label = "Stream URL & Key",
                        detail = when {
                            !rtmpUrlValid -> "Enter a valid rtmp:// or rtmps:// server URL"
                            config.streamKey.isBlank() -> "Paste your stream key from ${config.platform.label}"
                            else -> "${config.platform.label} key configured (encrypted on device)"
                        },
                        passed = rtmpUrlValid && streamKeyReady,
                        required = true,
                    ),
                )
            }
            add(
                LiveCriterion(
                    id = "notif",
                    label = "Background Live Controls",
                    detail = if (hasNotifPerm) "Notification controls active while gaming" else "Allow notifications for live timer & Stop button",
                    passed = hasNotifPerm,
                    required = false,
                    actionLabel = if (!hasNotifPerm) "Allow" else null,
                ),
            )
            add(
                LiveCriterion(
                    id = "mic",
                    label = "Microphone Audio",
                    detail = when {
                        !config.micEnabled -> "Mic disabled (silent video stream)"
                        hasMicPerm -> "Ready to capture voice commentary"
                        else -> "Grant microphone permission to include voice"
                    },
                    passed = !config.micEnabled || hasMicPerm,
                    required = false,
                    actionLabel = if (config.micEnabled && !hasMicPerm) "Grant" else null,
                ),
            )
            add(
                LiveCriterion(
                    id = "battery",
                    label = "Battery Optimization",
                    detail = if (isBatteryUnrestricted) {
                        "Unrestricted — stream stays stable in background"
                    } else {
                        "Optimized — Android may stop live capture while gaming"
                    },
                    passed = isBatteryUnrestricted,
                    required = false,
                    actionLabel = if (!isBatteryUnrestricted) "Settings" else null,
                ),
            )
        }
    }

    val canStart = criteria.filter { it.required }.all { it.passed } &&
        telemetry.status != LiveStatus.CONNECTING &&
        telemetry.status != LiveStatus.LIVE &&
        telemetry.status != LiveStatus.PAUSED
    val isLiveOrActive = telemetry.status == LiveStatus.CONNECTING ||
        telemetry.status == LiveStatus.LIVE ||
        telemetry.status == LiveStatus.PAUSED

    fun launchCapturePrompt() {
        if (config.countdownEnabled && countdownRemaining == 0) {
            countdownRemaining = 3
            return
        }
        LiveBroadcastService.clearError()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun openExternalUrl(url: String) {
        if (url.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            onShowMessage("Could not open browser")
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Studio Hero Card
        item {
            val heroBrush = Brush.linearGradient(
                colors = if (telemetry.status == LiveStatus.LIVE) {
                    listOf(Color(0xFFB71C1C), Color(0xFF4A0E0E))
                } else {
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                    )
                },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(heroBrush)
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    color = if (telemetry.status == LiveStatus.LIVE) Color.White.copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (telemetry.status == LiveStatus.LIVE) Icons.Filled.FiberManualRecord else Icons.Filled.Podcasts,
                                contentDescription = null,
                                tint = if (telemetry.status == LiveStatus.LIVE) Color.White else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (telemetry.status) {
                                    LiveStatus.LIVE -> if (telemetry.mode == LiveBroadcastMode.RTMP_LIVE) "ON AIR • LIVE" else "RECORDING SCREEN"
                                    LiveStatus.CONNECTING -> "CONNECTING…"
                                    LiveStatus.PAUSED -> "PAUSED"
                                    else -> "Go Live Studio"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (telemetry.status == LiveStatus.LIVE) Color.White else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${config.resolvedWidth()}×${config.resolvedHeight()} • ${config.quality.fps} FPS • ${config.quality.videoBitrateBps / 1_000_000.0} Mbps",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (telemetry.status == LiveStatus.LIVE) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = when (telemetry.status) {
                                LiveStatus.LIVE -> "LIVE"
                                LiveStatus.CONNECTING -> "INIT"
                                LiveStatus.PAUSED -> "PAUSED"
                                LiveStatus.ERROR -> "ERROR"
                                else -> if (authAccount != null) "READY" else "LOGIN"
                            },
                            color = when (telemetry.status) {
                                LiveStatus.LIVE -> Color(0xFFFF5252)
                                LiveStatus.ERROR -> MaterialTheme.colorScheme.error
                                LiveStatus.CONNECTING -> MaterialTheme.colorScheme.secondary
                                else -> if (authAccount != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                            },
                        )
                    }

                    if (isLiveOrActive) {
                        val mm = telemetry.elapsedSeconds / 60
                        val ss = telemetry.elapsedSeconds % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mm, ss),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = telemetry.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiveMetricPill("BITRATE", "${telemetry.bitrateKbps} kbps", Modifier.weight(1f))
                            LiveMetricPill("FPS", "${telemetry.fps}", Modifier.weight(1f))
                            LiveMetricPill("SENT", formatBytes(telemetry.bytesSent), Modifier.weight(1f))
                            LiveMetricPill("DROPPED", "${telemetry.droppedFrames}", Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Active live controls
        if (isLiveOrActive) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "You can now minimize AloneTube and open any game or app. Your broadcast continues in the background with Shield, Mute, and Stop controls in the notification bar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (telemetry.shieldActive) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Privacy Shield ON — viewers cannot see your screen right now.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { LiveBroadcastService.toggleShield(context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_toggle_shield_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = null,
                                    tint = if (telemetry.shieldActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (telemetry.shieldActive) "Shield OFF" else "Shield")
                            }
                            OutlinedButton(
                                onClick = { LiveBroadcastService.toggleMute(context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_toggle_mute_btn"),
                            ) {
                                Icon(
                                    imageVector = if (telemetry.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (telemetry.micMuted) "Unmute" else "Mute")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { LiveBroadcastService.togglePause(context) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_toggle_pause_btn"),
                            ) {
                                Icon(
                                    imageVector = if (telemetry.status == LiveStatus.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (telemetry.status == LiveStatus.PAUSED) "Resume" else "Pause")
                            }
                        }
                        Button(
                            onClick = { LiveBroadcastService.stop(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("live_stop_btn"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("End Live Stream")
                        }
                    }
                }
            }
        }

        // Error card
        item {
            AnimatedVisibility(visible = telemetry.status == LiveStatus.ERROR && !telemetry.errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(
                            text = telemetry.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { LiveBroadcastService.clearError() }) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // Login Gate
        if (authAccount == null && !isLiveOrActive) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Filled.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Step 1: Sign In Required", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Log in first so we can verify your live streaming criteria and unlock stream setup.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Button(
                            onClick = onOpenAccountManager,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("live_sign_in_btn"),
                        ) {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign In to Check Live Criteria")
                        }
                    }
                }
            }
        }

        // Live Eligibility & Criteria Checklist
        if (!isLiveOrActive) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Live Eligibility Criteria", style = MaterialTheme.typography.titleSmall)
                            TextButton(
                                onClick = { refreshTick++ },
                                modifier = Modifier.testTag("live_recheck_criteria_btn"),
                            ) {
                                Text("Recheck")
                            }
                        }
                        criteria.forEach { c ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = when {
                                        c.passed -> Icons.Filled.CheckCircle
                                        c.required -> Icons.Filled.Warning
                                        else -> Icons.Filled.Info
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        c.passed -> MaterialTheme.colorScheme.tertiary
                                        c.required -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.secondary
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (c.required) c.label else "${c.label} (Optional)",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Text(
                                        text = c.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (c.actionLabel != null) {
                                    TextButton(
                                        onClick = {
                                            when (c.id) {
                                                "login" -> onOpenAccountManager()
                                                "notif" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                                "mic" -> micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                "battery" -> BatteryOptimizationHelper.openBatterySettings(context)
                                            }
                                        },
                                        modifier = Modifier.testTag("live_criteria_action_${c.id}"),
                                    ) {
                                        Text(c.actionLabel)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Stream Setup (shown once signed in, or editable before going live)
        if (authAccount != null && !isLiveOrActive) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Step 2: Configure Your Live Stream", style = MaterialTheme.typography.titleSmall)

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            LiveBroadcastMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = config.mode == mode,
                                    onClick = { updateConfig(config.copy(mode = mode)) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, LiveBroadcastMode.entries.size),
                                    modifier = Modifier.testTag("live_mode_${mode.name.lowercase()}"),
                                ) {
                                    Text(
                                        text = if (mode == LiveBroadcastMode.RTMP_LIVE) "Go Live" else "Record MP4",
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = config.title,
                            onValueChange = { updateConfig(config.copy(title = it)) },
                            singleLine = true,
                            label = { Text("Stream Title") },
                            placeholder = { Text("Late Night Ranked Gaming Live") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("live_title_input"),
                        )

                        Text("Category", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LIVE_CATEGORIES.forEach { cat ->
                                FilterChip(
                                    selected = config.category == cat,
                                    onClick = { updateConfig(config.copy(category = cat)) },
                                    label = { Text(cat) },
                                    modifier = Modifier.testTag("live_cat_${cat.lowercase().replace(" ", "_")}"),
                                )
                            }
                        }

                        if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                            Text("Platform", style = MaterialTheme.typography.labelMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                LivePlatformPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = config.platform == preset,
                                        onClick = {
                                            updateConfig(
                                                config.copy(
                                                    platform = preset,
                                                    rtmpUrl = if (preset.defaultRtmpUrl.isNotBlank()) preset.defaultRtmpUrl else config.rtmpUrl,
                                                ),
                                            )
                                        },
                                        label = { Text(preset.label) },
                                        modifier = Modifier.testTag("live_platform_${preset.name.lowercase()}"),
                                    )
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = config.platform.requirementNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    if (config.platform == LivePlatformPreset.YOUTUBE && !googleAuth.isClientIdConfigured) {
                                        Text(
                                            text = "Automatic YouTube stream-key fetching requires YouTube Data API OAuth (configure google_client_id in strings.xml with YouTube Live scope). Use Desktop Studio below to sign in, copy your key, and launch live streaming right away.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                        )
                                    }
                                    if (config.platform.studioHelpUrl.isNotBlank()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Button(
                                                onClick = { showDesktopStudioDialog = true },
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.testTag("live_open_desktop_studio_btn"),
                                            ) {
                                                Icon(Icons.Filled.DesktopWindows, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Desktop Studio (Get Key)")
                                            }
                                            TextButton(
                                                onClick = { openExternalUrl(config.platform.studioHelpUrl) },
                                                modifier = Modifier.testTag("live_open_studio_btn"),
                                            ) {
                                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("External Browser")
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = config.rtmpUrl,
                                onValueChange = { updateConfig(config.copy(rtmpUrl = it)) },
                                singleLine = true,
                                label = { Text("RTMP / RTMPS Server URL") },
                                placeholder = { Text("rtmp://a.rtmp.youtube.com/live2") },
                                leadingIcon = { Icon(Icons.Filled.Wifi, contentDescription = null) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_rtmp_url_input"),
                            )

                            OutlinedTextField(
                                value = config.streamKey,
                                onValueChange = { updateConfig(config.copy(streamKey = it)) },
                                singleLine = true,
                                label = { Text("Stream Key (Encrypted at rest)") },
                                placeholder = { Text("xxxx-xxxx-xxxx-xxxx") },
                                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                                trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(ClipboardManager::class.java)
                                                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                                                if (clipText.isNotEmpty()) {
                                                    updateConfig(config.copy(streamKey = clipText))
                                                    onShowMessage("Stream key pasted and encrypted locally")
                                                } else {
                                                    onShowMessage("Clipboard is empty — copy your key from Studio first")
                                                }
                                            },
                                            modifier = Modifier.testTag("live_paste_key_btn"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentPaste,
                                                contentDescription = "Paste stream key",
                                            )
                                        }
                                        IconButton(onClick = { showStreamKey = !showStreamKey }) {
                                            Icon(
                                                imageVector = if (showStreamKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = if (showStreamKey) "Hide stream key" else "Show stream key",
                                            )
                                        }
                                    }
                                },
                                visualTransformation = if (showStreamKey) VisualTransformation.None else PasswordVisualTransformation(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_stream_key_input"),
                            )
                        }

                        Text("Orientation", style = MaterialTheme.typography.labelMedium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            LiveOrientation.entries.forEachIndexed { idx, orient ->
                                SegmentedButton(
                                    selected = config.orientation == orient,
                                    onClick = { updateConfig(config.copy(orientation = orient)) },
                                    shape = SegmentedButtonDefaults.itemShape(idx, LiveOrientation.entries.size),
                                    modifier = Modifier.testTag("live_orient_${orient.name.lowercase()}"),
                                ) {
                                    Text(if (orient == LiveOrientation.LANDSCAPE) "Landscape 16:9" else "Portrait 9:16", maxLines = 1)
                                }
                            }
                        }

                        Text("Stream Quality", style = MaterialTheme.typography.labelMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LiveQualityPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = config.quality == preset,
                                    onClick = { updateConfig(config.copy(quality = preset)) },
                                    label = { Text(preset.shortLabel) },
                                    modifier = Modifier.testTag("live_quality_${preset.name.lowercase()}"),
                                )
                            }
                        }
                        Text(
                            text = "${config.quality.label} • ${config.quality.videoBitrateBps / 1_000_000.0} Mbps video + ${config.quality.audioBitrateBps / 1000} kbps AAC audio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (config.micEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Microphone Commentary", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "Record your voice alongside screen capture",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = config.micEnabled,
                                onCheckedChange = { want ->
                                    if (want && !hasMicPerm) {
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    updateConfig(config.copy(micEnabled = want))
                                },
                                modifier = Modifier.testTag("live_mic_switch"),
                            )
                        }

                        if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Save Local MP4 Copy", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "Saves a backup to Downloaded Videos",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = config.saveLocalCopy,
                                    onCheckedChange = { updateConfig(config.copy(saveLocalCopy = it)) },
                                    modifier = Modifier.testTag("live_save_local_switch"),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Privacy Shield Auto-Mute Mic", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "Mutes mic automatically when Shield hides your screen",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = config.shieldAutoMuteMic,
                                onCheckedChange = { updateConfig(config.copy(shieldAutoMuteMic = it)) },
                                modifier = Modifier.testTag("live_shield_mute_switch"),
                            )
                        }

                        if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.Sync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Reconnect on Drop", style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = "Retries up to 3 times if RTMP connection drops",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = config.autoReconnect,
                                    onCheckedChange = { updateConfig(config.copy(autoReconnect = it)) },
                                    modifier = Modifier.testTag("live_auto_reconnect_switch"),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("3s Start Countdown", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "Gives you 3 seconds to switch apps before going live",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = config.countdownEnabled,
                                onCheckedChange = { updateConfig(config.copy(countdownEnabled = it)) },
                                modifier = Modifier.testTag("live_countdown_switch"),
                            )
                        }

                        if (countdownRemaining > 0) {
                            OutlinedButton(
                                onClick = { countdownRemaining = 0 },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("live_cancel_countdown_btn"),
                            ) {
                                Text(
                                    text = "Starting in $countdownRemaining… Tap to Cancel",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else {
                            Button(
                                onClick = { launchCapturePrompt() },
                                enabled = canStart,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (config.mode == LiveBroadcastMode.RTMP_LIVE) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("live_start_btn"),
                            ) {
                                Icon(
                                    imageVector = if (config.mode == LiveBroadcastMode.RTMP_LIVE) Icons.Filled.Podcasts else Icons.Filled.ScreenShare,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (config.mode == LiveBroadcastMode.RTMP_LIVE) "START LIVE STREAM" else "START SCREEN RECORDING",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (!canStart) {
                            Text(
                                text = "Complete the required criteria above (Sign In, Upload Connection, and Stream Key) or switch to Record MP4 to test immediately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Last saved recording shortcut
        telemetry.lastRecordingPath?.takeIf { File(it).exists() && !isLiveOrActive }?.let { path ->
            item {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Last Recording Saved", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = File(path).name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = onOpenDownloadsTab,
                            modifier = Modifier.testTag("live_open_recordings_btn"),
                        ) {
                            Text("View")
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showDesktopStudioDialog && config.platform.studioHelpUrl.isNotBlank()) {
        DesktopStudioDialog(
            platformLabel = config.platform.label,
            initialUrl = config.platform.studioHelpUrl,
            onDismiss = { showDesktopStudioDialog = false },
            onPasteKey = { andStartLive ->
                val cm = context.getSystemService(ClipboardManager::class.java)
                val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
                if (clipText.isNotEmpty()) {
                    val nextConfig = config.copy(streamKey = clipText)
                    updateConfig(nextConfig)
                    showDesktopStudioDialog = false
                    if (andStartLive) {
                        val ready = authAccount != null &&
                            (network.connected && (network.upstreamKbps == 0 || network.upstreamKbps >= nextConfig.quality.minUploadKbps)) &&
                            (nextConfig.rtmpUrl.trim().startsWith("rtmp://", true) || nextConfig.rtmpUrl.trim().startsWith("rtmps://", true))
                        if (ready) {
                            onShowMessage("Stream key saved — requesting screen-share permission to go live")
                            launchCapturePrompt()
                        } else {
                            onShowMessage("Stream key pasted — complete remaining criteria above to go live")
                        }
                    } else {
                        onShowMessage("Stream key pasted and encrypted locally")
                    }
                } else {
                    onShowMessage("Clipboard is empty — copy your Stream Key from ${config.platform.label} Studio first")
                }
            },
        )
    }
}

private const val STUDIO_DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

@Composable
private fun DesktopStudioDialog(
    platformLabel: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onPasteKey: (startLive: Boolean) -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var loadProgress by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    val wv = webViewRef
                                    if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
                                },
                                modifier = Modifier.testTag("desktop_studio_back_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$platformLabel • Desktop Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Open Go Live, copy your Stream Key, then tap below",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.reload() },
                                modifier = Modifier.testTag("desktop_studio_reload_btn"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("desktop_studio_close_btn"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close")
                            }
                        }
                        if (loadProgress in 1..99) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(loadProgress / 100f)
                                    .height(2.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                userAgentString = STUDIO_DESKTOP_USER_AGENT
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    if (url.startsWith("http://") || url.startsWith("https://")) {
                                        currentUrl = url
                                        return false
                                    }
                                    return true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                    loadProgress = 100
                                }
                            }
                            loadUrl(initialUrl)
                            webViewRef = this
                        }
                    },
                    onRelease = { wv ->
                        wv.stopLoading()
                        wv.destroy()
                        if (webViewRef === wv) webViewRef = null
                    },
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = currentUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onPasteKey(false) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_studio_paste_return_btn"),
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Paste Key", maxLines = 1)
                            }
                            Button(
                                onClick = { onPasteKey(true) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .weight(1.35f)
                                    .testTag("live_studio_go_live_btn"),
                            ) {
                                Icon(Icons.Filled.ScreenShare, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Paste & Go Live", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color.Black.copy(alpha = 0.30f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
            Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        }
    }
}
