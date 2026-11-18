package com.kgc.island2.model

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class IslandDisplayMode {
    IDLE,
    COMPACT_SINGLE,
    COMPACT_SPLIT,
    EXPANDED_CARD,
    ORIGIN_DRAG_WHEEL,
    QUICK_TOOLS
}

enum class CircleAnimationStyle {
    CYBER_SWEEP,
    PULSE_GLOW,
    ORBIT_DOTS,
    BATTERY_RING,
    STEALTH_STATIC
}

enum class TaskPriority(val level: Int) {
    CRITICAL(1),
    HIGH(2),
    MEDIUM(3),
    LOW(4),
    IDLE(5)
}

enum class AlertIconType {
    CHARGING,
    LOW_BATTERY,
    BLUETOOTH,
    HOTSPOT,
    TORCH,
    RINGER_SILENT,
    RINGER_VIBRATE,
    RINGER_NORMAL,
    BIOMETRIC,
    NOTIFICATION
}

@Immutable
data class CutoutConfig(
    val offsetX: Int = 0,
    val offsetY: Int = 10,
    val baseWidthDp: Int = 30,
    val baseHeightDp: Int = 30,
    val idleCircleSizeDp: Int = 30,
    val isLandscape: Boolean = false,
    val landscapeRotation: Int = 0,
    val landscapeCutoutX: Int = 14,
    val landscapeCutoutY: Int = 0,
    val hasCustomPortraitPos: Boolean = false,
    val hasCustomLandscapePos: Boolean = false,
    val isHoldAndDragEnabled: Boolean = true,
    val chargingDurationMs: Long = 6500L,
    val circleAnimationStyle: CircleAnimationStyle = CircleAnimationStyle.CYBER_SWEEP
)

@Immutable
data class PrivacyIndicatorState(
    val isCameraActive: Boolean = false,
    val isMicActive: Boolean = false
)

@Immutable
data class QuickTileStates(
    val isTorchOn: Boolean = false,
    val isBluetoothOn: Boolean = false,
    val isHotspotOn: Boolean = false,
    val isAutoRotateOn: Boolean = false,
    val ringerMode: Int = 2,
    val volumeFraction: Float = 0.5f,
    val brightnessFraction: Float = 0.5f,
    val batteryPct: Int = 100
)

@Immutable
data class TargetAppInfo(
    val label: String,
    val packageName: String,
    val activityName: String = "",
    val icon: Drawable,
    val launchIntent: Intent? = null
)

@Immutable
data class StashItem(
    val id: String = System.currentTimeMillis().toString(),
    val text: String? = null,
    val uri: Uri? = null,
    val imageUri: Uri? = uri,
    val timestamp: Long = System.currentTimeMillis()
)

sealed class IslandPayload(
    open val id: String = "idle",
    open val priority: Int = 3,
    open val timestamp: Long = System.currentTimeMillis()
) {
    object Idle : IslandPayload("idle", 5)

    data class MediaActivity(
        override val id: String = "media_session",
        val packageName: String = "",
        val trackTitle: String = "",
        val artist: String = "",
        val albumArt: Bitmap? = null,
        val isPlaying: Boolean = false,
        val progress: Float = 0f,
        val progressMs: Long = 0L,
        val durationMs: Long = 1L,
        val accentColor: Color = Color(0xFF38BDF8),
        val contentIntent: PendingIntent? = null,
        val onPlayPause: () -> Unit = {},
        val onSkipNext: () -> Unit = {},
        val onSkipPrevious: () -> Unit = {},
        val onNext: (() -> Unit)? = onSkipNext,
        val onPrevious: (() -> Unit)? = onSkipPrevious,
        val onSeekTo: (Long) -> Unit = {},
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 2, timestamp = timestamp)

    data class CommunicationActivity(
        override val id: String = "comm",
        val senderName: String = "",
        val messagePreview: String = "",
        val messageOrStatus: String = messagePreview,
        val isIncomingCall: Boolean = false,
        val isOngoingCall: Boolean = isIncomingCall,
        val callDurationText: String? = null,
        val burstCount: Int = 1,
        val avatar: Bitmap? = null,
        val acceptIntent: PendingIntent? = null,
        val declineIntent: PendingIntent? = null,
        val replyActionIntent: PendingIntent? = null,
        val remoteInput: RemoteInput? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 4, timestamp = timestamp)

    data class LiveProgressActivity(
        override val id: String = "progress",
        val title: String = "",
        val subtitle: String = "",
        val etaOrTimerText: String = "",
        val progressFraction: Float = 0f,
        val appIcon: Bitmap? = null,
        val accentColor: Color = Color(0xFF38BDF8),
        val contentIntent: PendingIntent? = null,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 3, timestamp = timestamp)

    data class SystemAlert(
        override val id: String = "alert",
        val title: String = "",
        val subtitle: String = "",
        val accentColor: Color = Color(0xFF4ADE80),
        val iconType: AlertIconType = AlertIconType.NOTIFICATION,
        val isOngoing: Boolean = false,
        val autoDismissMs: Long = 4000L,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 5, timestamp = timestamp)

    data class OriginCopyDragAction(
        override val id: String = "origin_ai",
        val extractedText: String = "",
        val categoryLabel: String = "Origin Smart Action",
        val actionTitle: String = categoryLabel,
        val primaryIntent: Intent? = null,
        val targetApps: List<TargetAppInfo> = emptyList(),
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 4, timestamp = timestamp)

    data class OriginAiSuggestion(
        override val id: String = "origin_ai",
        val extractedText: String = "",
        val categoryLabel: String = "Origin Smart Action",
        val actionTitle: String = categoryLabel,
        val primaryIntent: Intent? = null,
        val targetApps: List<TargetAppInfo> = emptyList(),
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload(id, priority = 4, timestamp = timestamp)
}