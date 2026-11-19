package com.kgc.island2.model

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class IslandDisplayMode {
    HIDDEN,
    IDLE,
    COMPACT_SINGLE,
    COMPACT_SPLIT,
    EXPANDED_CARD,
    ORIGIN_DRAG_WHEEL,
    QUICK_TOOLS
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
    BATTERY_LOW,
    RINGER_SILENT,
    RINGER_VIBRATE,
    RINGER_NORMAL,
    TORCH,
    BLUETOOTH,
    BIOMETRIC,
    CLIPBOARD,
    GAMING,
    FOCUS_GROVE,
    INFO
}

enum class CircleAnimationStyle(val label: String, val subtitle: String) {
    CYBER_SWEEP("Cyber Sweep", "Rotating dual-color neon radar"),
    PULSE_GLOW("Pulse Glow", "Breathing ambient camera aura"),
    ORBIT_DOTS("Orbit Dots", "Satellite nodes circling cutout"),
    BATTERY_RING("Battery Ring", "Proportional charge meter arc"),
    STEALTH_STATIC("Stealth Rim", "Minimalist ultra-thin border"),
    RGB_CHROMA("RGB Chroma", "360° full-spectrum gaming loop"),
    EQUALIZER_PULSE("Equalizer Pulse", "Audio-reactive harmonic rim"),
    STARLIGHT_TWINKLE("Starlight", "Sparkling micro-nodes on rim")
}

enum class IslandColorPalette(val label: String, val primary: Color, val secondary: Color) {
    CYBER_CYAN("Cyber Cyan", Color(0xFF38BDF8), Color(0xFF818CF8)),
    EMERALD_GROVE("Focus Emerald", Color(0xFF10B981), Color(0xFF34D399)),
    SUNSET_GOLD("Sunset Gold", Color(0xFFF59E0B), Color(0xFFFB7185)),
    ROYAL_AMETHYST("Amethyst", Color(0xFFA855F7), Color(0xFFEC4899)),
    CRIMSON_BLAZE("Crimson Blaze", Color(0xFFEF4444), Color(0xFFF97316)),
    MONO_SILVER("Mono Silver", Color(0xFFE2E8F0), Color(0xFF94A3B8))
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
    val circleAnimationStyle: CircleAnimationStyle = CircleAnimationStyle.CYBER_SWEEP,
    val colorPalette: IslandColorPalette = IslandColorPalette.CYBER_CYAN,
    val idleTickerEnabled: Boolean = false,
    val idleTickerText: String = "KGC ISLAND • READY",
    val showLiveLyricsInPill: Boolean = true,
    val focusGroveDndShield: Boolean = false,
    val autoUnhideOnUnlock: Boolean = true,
    val isMasterEnabled: Boolean = true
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
    val isAutoRotateOn: Boolean = false,
    val ringerMode: Int = 2,
    val batteryPct: Int = 100,
    val isCharging: Boolean = false,
    val volumeFraction: Float = 0.6f,
    val brightnessFraction: Float = 0.5f
)

@Immutable
data class StashItem(
    val id: String,
    val text: String? = null,
    val uri: Uri? = null,
    val imageUri: Uri? = uri,
    val timestamp: Long = System.currentTimeMillis()
)

@Immutable
data class TargetAppInfo(
    val label: String,
    val packageName: String,
    val activityName: String = "",
    val icon: Drawable? = null,
    val launchIntent: Intent? = null
)

@Immutable
data class PinnedAppShortcut(
    val label: String,
    val packageName: String,
    val icon: Drawable? = null,
    val launchIntent: Intent? = null
)

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String
)

sealed interface IslandPayload {
    val id: String
    val priority: TaskPriority
    val timestamp: Long
    val accentColor: Color

    object Idle : IslandPayload {
        override val id: String = "idle"
        override val priority: TaskPriority = TaskPriority.IDLE
        override val timestamp: Long = 0L
        override val accentColor: Color = Color(0xFF38BDF8)
    }

    @Immutable
    data class SystemAlert(
        override val id: String,
        val title: String,
        val subtitle: String = "",
        override val accentColor: Color = Color(0xFF38BDF8),
        val iconType: AlertIconType = AlertIconType.INFO,
        val autoDismissMs: Long = 3500L,
        val isOngoing: Boolean = false,
        override val priority: TaskPriority = TaskPriority.HIGH,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    @Immutable
    data class MediaActivity(
        override val id: String = "media_session",
        val trackTitle: String,
        val artist: String,
        val albumArt: Bitmap? = null,
        val isPlaying: Boolean = true,
        val progress: Float = 0f,
        val currentPositionMs: Long = 0L,
        val durationMs: Long = 0L,
        val currentLyricLine: String? = null,
        val appPackageName: String = "",
        val contentIntent: PendingIntent? = null,
        val onPlayPause: (() -> Unit)? = null,
        val onNext: (() -> Unit)? = null,
        val onPrevious: (() -> Unit)? = null,
        val onSeekTo: ((Long) -> Unit)? = null,
        override val accentColor: Color = Color(0xFF38BDF8),
        override val priority: TaskPriority = TaskPriority.MEDIUM,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    @Immutable
    data class FocusGroveActivity(
        override val id: String = "focus_grove_session",
        val sessionTitle: String = "Focus Grove",
        val treeSpecies: String = "Emerald Pine",
        val remainingTimeText: String = "25:00",
        val progressFraction: Float = 0.0f,
        val isPaused: Boolean = false,
        val appPackageName: String = "com.kgc.focusgrove",
        val contentIntent: PendingIntent? = null,
        override val accentColor: Color = Color(0xFF10B981),
        override val priority: TaskPriority = TaskPriority.HIGH,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    @Immutable
    data class CommunicationActivity(
        override val id: String,
        val senderOrCaller: String,
        val messageOrStatus: String,
        val avatar: Bitmap? = null,
        val appIcon: Drawable? = null,
        val isOngoingCall: Boolean = false,
        val callDurationText: String = "",
        val burstCount: Int = 1,
        val contentIntent: PendingIntent? = null,
        val acceptIntent: PendingIntent? = null,
        val declineIntent: PendingIntent? = null,
        val replyActionIntent: PendingIntent? = null,
        val remoteInputResultKey: String? = null,
        override val accentColor: Color = Color(0xFF22C55E),
        override val priority: TaskPriority = TaskPriority.CRITICAL,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    @Immutable
    data class LiveProgressActivity(
        override val id: String,
        val title: String,
        val subtitle: String = "",
        val etaOrTimerText: String = "",
        val progressFraction: Float = 0f,
        val appIcon: Drawable? = null,
        val contentIntent: PendingIntent? = null,
        override val accentColor: Color = Color(0xFF38BDF8),
        override val priority: TaskPriority = TaskPriority.MEDIUM,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    @Immutable
    data class OriginAiSuggestion(
        override val id: String = "origin_ai",
        val extractedText: String,
        val actionTitle: String = "Smart Action",
        val categoryLabel: String = "Origin AI",
        val primaryIntent: Intent? = null,
        val targetApps: List<TargetAppInfo> = emptyList(),
        override val accentColor: Color = Color(0xFFA855F7),
        override val priority: TaskPriority = TaskPriority.HIGH,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload

    // Backwards-compatible alias type for OriginAiProcessor.kt
    @Immutable
    data class OriginCopyDragAction(
        override val id: String = "origin_ai",
        val extractedText: String,
        val categoryLabel: String = "Origin Smart Share",
        val targetApps: List<TargetAppInfo> = emptyList(),
        override val accentColor: Color = Color(0xFFA855F7),
        override val priority: TaskPriority = TaskPriority.HIGH,
        override val timestamp: Long = System.currentTimeMillis()
    ) : IslandPayload
}