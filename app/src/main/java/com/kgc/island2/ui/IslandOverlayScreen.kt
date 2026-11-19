package com.kgc.island2.ui

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.drawscope.rotate


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IslandOverlayScreen(
    onToggleTorch: () -> Unit = {},
    onToggleBluetooth: () -> Unit = {},
    onToggleAutoRotate: () -> Unit = {},
    onCycleRingerMode: () -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onDragReposition: (Int, Int) -> Unit = { _, _ -> },
    onDragRepositionEnd: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current

    val displayMode by IslandStateEngine.displayMode.collectAsState()
    val primarySlot by IslandStateEngine.primarySlot.collectAsState()
    val secondarySlot by IslandStateEngine.secondarySlot.collectAsState()
    val privacyState by IslandStateEngine.privacyState.collectAsState()
    val quickTiles by IslandStateEngine.quickTileStates.collectAsState()
    val cutoutConfig by IslandStateEngine.cutoutConfig.collectAsState()
    val burnInOffset by IslandStateEngine.burnInOffset.collectAsState()
    val clipboardHistory by IslandStateEngine.clipboardHistory.collectAsState()
    val dragTargets by IslandStateEngine.dragTargetApps.collectAsState()
    val pinnedShortcuts by IslandStateEngine.pinnedShortcuts.collectAsState()
    val isInteractive by IslandStateEngine.isScreenInteractive.collectAsState()

    val circleSize = cutoutConfig.idleCircleSizeDp.coerceIn(22, 54)

    val idleWidthDp = if (cutoutConfig.idleTickerEnabled && cutoutConfig.idleTickerText.isNotBlank()) {
        156.dp
    } else {
        circleSize.dp
    }

    val targetWidth: Dp = when (displayMode) {
        IslandDisplayMode.HIDDEN -> 26.dp
        IslandDisplayMode.IDLE -> idleWidthDp
        IslandDisplayMode.COMPACT_SINGLE -> 225.dp
        IslandDisplayMode.COMPACT_SPLIT -> 284.dp
        IslandDisplayMode.EXPANDED_CARD,
        IslandDisplayMode.ORIGIN_DRAG_WHEEL,
        IslandDisplayMode.QUICK_TOOLS -> 356.dp
    }

    val targetHeight: Dp = when (displayMode) {
        IslandDisplayMode.HIDDEN -> 26.dp
        IslandDisplayMode.IDLE -> circleSize.dp
        IslandDisplayMode.COMPACT_SINGLE,
        IslandDisplayMode.COMPACT_SPLIT -> 38.dp
        IslandDisplayMode.EXPANDED_CARD -> 208.dp
        IslandDisplayMode.ORIGIN_DRAG_WHEEL -> 185.dp
        IslandDisplayMode.QUICK_TOOLS -> 224.dp
    }

    val animatedWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "island_w"
    )
    val animatedHeight by animateDpAsState(
        targetValue = targetHeight,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "island_h"
    )

    val cornerRadius by animateDpAsState(
        targetValue = when (displayMode) {
            IslandDisplayMode.HIDDEN,
            IslandDisplayMode.IDLE -> (circleSize / 2).dp
            IslandDisplayMode.COMPACT_SINGLE,
            IslandDisplayMode.COMPACT_SPLIT -> 22.dp
            else -> 28.dp
        },
        animationSpec = tween(220),
        label = "corner_r"
    )

    val containerBgColor by animateColorAsState(
        targetValue = when (displayMode) {
            IslandDisplayMode.HIDDEN -> Color.Transparent
            IslandDisplayMode.IDLE -> if (cutoutConfig.idleTickerEnabled) Color(0xCC060911) else Color.Transparent
            else -> Color(0xF7070A12)
        },
        animationSpec = tween(220),
        label = "bg_color"
    )

    // Invisible Ghost Tap Target when hidden via upward swipe
    if (displayMode == IslandDisplayMode.HIDDEN) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Transparent)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            IslandStateEngine.wakeFromHidden()
                        },
                        onDoubleTap = {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            IslandStateEngine.wakeFromHidden()
                        }
                    )
                }
        )
        return
    }

    Box(
        modifier = Modifier
            .offset { burnInOffset }
            .width(animatedWidth)
            .height(animatedHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerBgColor)
            .then(
                if (displayMode != IslandDisplayMode.IDLE) {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                primarySlot.accentColor.copy(alpha = 0.45f),
                                Color.White.copy(alpha = 0.12f)
                            )
                        ),
                        shape = RoundedCornerShape(cornerRadius)
                    )
                } else Modifier
            )
            // Upward Swipe Gesture -> Collapse or Hide to Stealth
            .pointerInput(displayMode) {
                var cumulativeDy = 0f
                var cumulativeDx = 0f
                detectDragGestures(
                    onDragStart = {
                        cumulativeDy = 0f
                        cumulativeDx = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        cumulativeDy += dragAmount.y
                        cumulativeDx += dragAmount.x
                    },
                    onDragEnd = {
                        if (cumulativeDy < -26f) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            IslandStateEngine.handleUpwardSwipeGesture()
                        } else if (cumulativeDy > 30f &&
                            (displayMode == IslandDisplayMode.COMPACT_SINGLE || displayMode == IslandDisplayMode.COMPACT_SPLIT)
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            IslandStateEngine.expandIsland()
                        } else if (abs(cumulativeDx) > 42f &&
                            (displayMode == IslandDisplayMode.COMPACT_SINGLE || displayMode == IslandDisplayMode.COMPACT_SPLIT)
                        ) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            IslandStateEngine.minimizeToIdle()
                        }
                    }
                )
            }
            // Hold & Drag Reposition Gesture
            .then(
                if (cutoutConfig.isHoldAndDragEnabled) {
                    Modifier.pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragReposition(dragAmount.x.toInt(), dragAmount.y.toInt())
                            },
                            onDragEnd = {
                                onDragRepositionEnd()
                            }
                        )
                    }
                } else Modifier
            )
            .pointerInput(displayMode, primarySlot) {
                detectTapGestures(
                    onTap = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        when (displayMode) {
                            IslandDisplayMode.IDLE -> IslandStateEngine.onIdleCircleTapped()
                            IslandDisplayMode.COMPACT_SINGLE,
                            IslandDisplayMode.COMPACT_SPLIT -> IslandStateEngine.expandIsland()
                            else -> {}
                        }
                    },
                    onDoubleTap = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        IslandStateEngine.hideToStealth()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // Ambient radial accent glow in expanded modes
        if (displayMode == IslandDisplayMode.EXPANDED_CARD || displayMode == IslandDisplayMode.QUICK_TOOLS) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                primarySlot.accentColor.copy(alpha = 0.20f),
                                Color.Transparent
                            ),
                            radius = 380f
                        )
                    )
            )
        }

        when (displayMode) {
            IslandDisplayMode.IDLE -> {
                IdleRingAndTickerView(
                    config = cutoutConfig,
                    quickTiles = quickTiles,
                    primaryPayload = primarySlot,
                    isInteractive = isInteractive
                )
            }
            IslandDisplayMode.COMPACT_SINGLE -> {
                CompactSingleView(
                    payload = primarySlot,
                    privacy = privacyState,
                    showLyricsInPill = cutoutConfig.showLiveLyricsInPill
                )
            }
            IslandDisplayMode.COMPACT_SPLIT -> {
                CompactSplitView(
                    primary = primarySlot,
                    secondary = secondarySlot,
                    onSwap = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        IslandStateEngine.swapPrimaryAndSecondary()
                    }
                )
            }
            IslandDisplayMode.EXPANDED_CARD -> {
                ExpandedCardView(
                    context = context,
                    payload = primarySlot,
                    onCollapse = { IslandStateEngine.collapseIsland() },
                    onHideStealth = { IslandStateEngine.hideToStealth() }
                )
            }
            IslandDisplayMode.ORIGIN_DRAG_WHEEL -> {
                OriginDragWheelView(
                    apps = dragTargets,
                    onClose = { IslandStateEngine.collapseIsland() }
                )
            }
            IslandDisplayMode.QUICK_TOOLS -> {
                IdleQuickToolsDock(
                    context = context,
                    quickTiles = quickTiles,
                    clipboardHistory = clipboardHistory,
                    pinnedShortcuts = pinnedShortcuts,
                    palette = cutoutConfig.colorPalette,
                    onToggleTorch = onToggleTorch,
                    onToggleBluetooth = onToggleBluetooth,
                    onToggleAutoRotate = onToggleAutoRotate,
                    onCycleRingerMode = onCycleRingerMode,
                    onVolumeChange = onVolumeChange,
                    onBrightnessChange = onBrightnessChange,
                    onClose = { IslandStateEngine.collapseIsland() }
                )
            }
            IslandDisplayMode.HIDDEN -> {}
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IdleRingAndTickerView(
    config: CutoutConfig,
    quickTiles: QuickTileStates,
    primaryPayload: IslandPayload,
    isInteractive: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "idle_ring")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (isInteractive) 360f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing)
        ),
        label = "sweep_angle"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val primaryColor = when {
        quickTiles.isCharging -> Color(0xFF4ADE80)
        primaryPayload !is IslandPayload.Idle -> primaryPayload.accentColor
        else -> config.colorPalette.primary
    }
    val secondaryColor = config.colorPalette.secondary

    if (config.idleTickerEnabled && config.idleTickerText.isNotBlank()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
                    shape = RoundedCornerShape(50)
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(primaryColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = config.idleTickerText,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .basicMarquee()
            )
        }
    } else {
        Canvas(modifier = Modifier.fillMaxSize().padding(1.5.dp)) {
            val strokePx = 2.2.dp.toPx()
            val radius = (size.minDimension / 2f) - strokePx / 2f

            when (config.circleAnimationStyle) {
                CircleAnimationStyle.CYBER_SWEEP -> {
                    rotate(angle) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(Color.Transparent, primaryColor, secondaryColor, Color.Transparent)
                            ),
                            radius = radius,
                            style = Stroke(width = strokePx)
                        )
                    }
                }
                CircleAnimationStyle.PULSE_GLOW -> {
                    drawCircle(
                        color = primaryColor.copy(alpha = pulseScale),
                        radius = radius,
                        style = Stroke(width = strokePx * 1.15f)
                    )
                }
                CircleAnimationStyle.ORBIT_DOTS -> {
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.28f),
                        radius = radius,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                    for (i in 0..2) {
                        val rad = ((angle + i * 120f) * (Math.PI / 180.0)).toFloat()
                        val cx = center.x + cos(rad) * radius
                        val cy = center.y + sin(rad) * radius
                        drawCircle(
                            color = if (i % 2 == 0) primaryColor else secondaryColor,
                            radius = 2.4.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }
                }
                CircleAnimationStyle.BATTERY_RING -> {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f),
                        radius = radius,
                        style = Stroke(width = strokePx)
                    )
                    val sweep = (quickTiles.batteryPct.coerceIn(0, 100) / 100f) * 360f
                    drawArc(
                        color = primaryColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
                CircleAnimationStyle.STEALTH_STATIC -> {
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.55f),
                        radius = radius,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
                CircleAnimationStyle.RGB_CHROMA -> {
                    rotate(angle) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color(0xFFEF4444),
                                    Color(0xFFF59E0B),
                                    Color(0xFF10B981),
                                    Color(0xFF38BDF8),
                                    Color(0xFFA855F7),
                                    Color(0xFFEF4444)
                                )
                            ),
                            radius = radius,
                            style = Stroke(width = strokePx)
                        )
                    }
                }
                CircleAnimationStyle.EQUALIZER_PULSE -> {
                    val dynamicStroke = strokePx * (0.7f + 0.6f * pulseScale)
                    drawCircle(
                        brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
                        radius = radius,
                        style = Stroke(width = dynamicStroke)
                    )
                }
                CircleAnimationStyle.STARLIGHT_TWINKLE -> {
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.25f),
                        radius = radius,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    for (i in 0..3) {
                        val rad = ((i * 90f + 45f) * (Math.PI / 180.0)).toFloat()
                        val cx = center.x + cos(rad) * radius
                        val cy = center.y + sin(rad) * radius
                        drawCircle(
                            color = Color.White.copy(alpha = if (i % 2 == 0) pulseScale else 1.5f - pulseScale),
                            radius = 2.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactSingleView(
    payload: IslandPayload,
    privacy: PrivacyIndicatorState,
    showLyricsInPill: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when (payload) {
            is IslandPayload.FocusGroveActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(24.dp)) {
                        CircularProgressIndicator(
                            progress = { payload.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxSize(),
                            color = Color(0xFF10B981),
                            trackColor = Color(0xFF10B981).copy(alpha = 0.2f),
                            strokeWidth = 2.dp
                        )
                        Icon(
                            imageVector = Icons.Default.Park,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = payload.sessionTitle,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = payload.remainingTimeText,
                    color = Color(0xFF34D399),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }

            is IslandPayload.MediaActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (payload.albumArt != null) {
                        Image(
                            bitmap = payload.albumArt.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = payload.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    val displayText = if (showLyricsInPill && !payload.currentLyricLine.isNullOrBlank()) {
                        payload.currentLyricLine
                    } else {
                        payload.trackTitle
                    }
                    Text(
                        text = displayText,
                        color = if (!payload.currentLyricLine.isNullOrBlank() && showLyricsInPill) {
                            payload.accentColor
                        } else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                ProceduralAudioWaveform(
                    isPlaying = payload.isPlaying,
                    accentColor = payload.accentColor
                )
            }

            is IslandPayload.SystemAlert -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (payload.iconType) {
                            AlertIconType.CHARGING -> Icons.Default.Bolt
                            AlertIconType.BATTERY_LOW -> Icons.Default.BatteryAlert
                            AlertIconType.TORCH -> Icons.Default.FlashlightOn
                            AlertIconType.BLUETOOTH -> Icons.Default.Bluetooth
                            AlertIconType.BIOMETRIC -> Icons.Default.Fingerprint
                            AlertIconType.FOCUS_GROVE -> Icons.Default.Park
                            else -> Icons.Default.Notifications
                        },
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = payload.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (payload.subtitle.isNotBlank()) {
                    Text(
                        text = payload.subtitle,
                        color = payload.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            is IslandPayload.CommunicationActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (payload.isOngoingCall) Icons.Default.Call else Icons.Default.ChatBubble,
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${payload.senderOrCaller}: ${payload.messageOrStatus}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is IslandPayload.LiveProgressActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = payload.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = payload.etaOrTimerText,
                    color = payload.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            is IslandPayload.OriginAiSuggestion -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${payload.categoryLabel} • ${payload.extractedText}",
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            is IslandPayload.OriginCopyDragAction -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${payload.categoryLabel} • ${payload.extractedText}",
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IslandPayload.Idle -> {}
        }

        if (privacy.isCameraActive || privacy.isMicActive) {
            Spacer(modifier = Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (privacy.isCameraActive) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                }
                if (privacy.isMicActive) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF59E0B))
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSplitView(
    primary: IslandPayload,
    secondary: IslandPayload?,
    onSwap: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentAlignment = Alignment.CenterStart
        ) {
            CompactSingleView(
                payload = primary,
                privacy = PrivacyIndicatorState(),
                showLyricsInPill = true
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Secondary split pill (e.g., Focus Grove countdown alongside Spotify!)
        Box(
            modifier = Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF161F33))
                .border(1.dp, (secondary?.accentColor ?: Color(0xFF38BDF8)).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable { onSwap() }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            when (secondary) {
                is IslandPayload.FocusGroveActivity -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Park,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = secondary.remainingTimeText,
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                is IslandPayload.MediaActivity -> {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = secondary.accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                is IslandPayload.LiveProgressActivity -> {
                    Text(
                        text = secondary.etaOrTimerText.ifBlank { "LIVE" },
                        color = secondary.accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Default.Layers,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedCardView(
    context: Context,
    payload: IslandPayload,
    onCollapse: () -> Unit,
    onHideStealth: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        when (payload) {
            is IslandPayload.FocusGroveActivity -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF10B981).copy(alpha = 0.18f))
                                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Park,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = payload.sessionTitle,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${payload.treeSpecies} • Growing in Focus Grove",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        }
                    }

                    Text(
                        text = payload.remainingTimeText,
                        color = Color(0xFF34D399),
                        fontSize = 22.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (payload.isPaused) "Session Paused" else "Deep Focus Active",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${(payload.progressFraction * 100).toInt()}% Grown",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { payload.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = Color(0xFF10B981),
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            launchPayloadIntent(context, payload)
                            onCollapse()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Focus Grove", color = Color(0xFF34D399), fontSize = 12.sp)
                    }

                    Row {
                        IconButton(onClick = onHideStealth, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = "Hide Island",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = onCollapse, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Collapse",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            is IslandPayload.MediaActivity -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E293B))
                                .clickable {
                                    launchPayloadIntent(context, payload)
                                    onCollapse()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (payload.albumArt != null) {
                                Image(
                                    bitmap = payload.albumArt.asImageBitmap(),
                                    contentDescription = "Open Player",
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = payload.accentColor
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = payload.trackTitle,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = payload.artist,
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                launchPayloadIntent(context, payload)
                                onCollapse()
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open App",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(onClick = onCollapse, modifier = Modifier.size(30.dp)) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = "Collapse",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Real-time Synced Karaoke Lyric Banner
                if (!payload.currentLyricLine.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(payload.accentColor.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "♪ ${payload.currentLyricLine}",
                            color = payload.accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Interactive Scrubbing Slider
                var sliderPosition by remember(payload.progress) {
                    mutableFloatStateOf(payload.progress.coerceIn(0f, 1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(payload.currentPositionMs),
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Slider(
                        value = sliderPosition,
                        onValueChange = { sliderPosition = it },
                        onValueChangeFinished = {
                            if (payload.durationMs > 0) {
                                payload.onSeekTo?.invoke((sliderPosition * payload.durationMs).toLong())
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                            .padding(horizontal = 6.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = payload.accentColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        )
                    )
                    Text(
                        text = formatDurationMs(payload.durationMs),
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                // Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { payload.onPrevious?.invoke() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White)
                    }
                    FilledIconButton(
                        onClick = { payload.onPlayPause?.invoke() },
                        modifier = Modifier.size(42.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = payload.accentColor)
                    ) {
                        Icon(
                            imageVector = if (payload.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black
                        )
                    }
                    IconButton(onClick = { payload.onNext?.invoke() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White)
                    }
                }
            }

            is IslandPayload.CommunicationActivity -> {
                var replyText by remember { mutableStateOf("") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = payload.senderOrCaller,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = payload.messageOrStatus,
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onCollapse) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = Color.White)
                    }
                }

                if (payload.replyActionIntent != null && payload.remoteInputResultKey != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = { Text("Quick reply...", fontSize = 11.sp) },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                if (replyText.isNotBlank()) {
                                    sendInlineReply(
                                        context,
                                        payload.replyActionIntent,
                                        payload.remoteInputResultKey,
                                        replyText
                                    )
                                    replyText = ""
                                    onCollapse()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = payload.accentColor
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                launchPayloadIntent(context, payload)
                                onCollapse()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = payload.accentColor)
                        ) {
                            Text("Open Conversation", color = Color.Black, fontSize = 12.sp)
                        }
                    }
                }
            }

            else -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (payload) {
                            is IslandPayload.LiveProgressActivity -> payload.title
                            is IslandPayload.SystemAlert -> payload.title
                            is IslandPayload.OriginAiSuggestion -> payload.categoryLabel
                            is IslandPayload.OriginCopyDragAction -> payload.categoryLabel
                            else -> "Kgc Island 2"
                        },
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onCollapse) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = Color.White)
                    }
                }
                Text(
                    text = when (payload) {
                        is IslandPayload.LiveProgressActivity -> "${payload.subtitle} • ${payload.etaOrTimerText}"
                        is IslandPayload.SystemAlert -> payload.subtitle
                        is IslandPayload.OriginAiSuggestion -> payload.extractedText
                        is IslandPayload.OriginCopyDragAction -> payload.extractedText
                        else -> "Swipe up anytime to collapse or hide."
                    },
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    maxLines = 2
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onHideStealth) {
                        Text("Swipe Up / Hide Island", color = Color(0xFF38BDF8), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginDragWheelView(
    apps: List<TargetAppInfo>,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Origin Smart Dropzone",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(apps) { app ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(60.dp)
                        .clickable {
                            try {
                                app.launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                if (app.launchIntent != null) {
                                    context.startActivity(app.launchIntent)
                                }
                            } catch (e: Exception) {
                            }
                            onClose()
                        }
                ) {
                    val bmp = remember(app.packageName) { app.icon?.toComposeBitmap(72) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = app.label,
                        color = Color.White,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun IdleQuickToolsDock(
    context: Context,
    quickTiles: QuickTileStates,
    clipboardHistory: List<String>,
    pinnedShortcuts: List<PinnedAppShortcut>,
    palette: IslandColorPalette,
    onToggleTorch: () -> Unit,
    onToggleBluetooth: () -> Unit,
    onToggleAutoRotate: () -> Unit,
    onCycleRingerMode: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette.primary)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "KGC STUDIO DOCK • ${quickTiles.batteryPct}%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { IslandStateEngine.hideToStealth() },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = "Hide",
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 4 Hardware Toggles (Hotspot cleanly removed!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickSettingCircleTile(
                icon = Icons.Default.FlashlightOn,
                label = "Torch",
                isActive = quickTiles.isTorchOn,
                activeColor = palette.primary,
                onClick = onToggleTorch
            )
            QuickSettingCircleTile(
                icon = Icons.Default.Bluetooth,
                label = "Bluetooth",
                isActive = quickTiles.isBluetoothOn,
                activeColor = palette.primary,
                onClick = onToggleBluetooth
            )
            QuickSettingCircleTile(
                icon = when (quickTiles.ringerMode) {
                    0 -> Icons.AutoMirrored.Filled.VolumeOff
                    1 -> Icons.Default.Vibration
                    else -> Icons.AutoMirrored.Filled.VolumeUp
                },
                label = when (quickTiles.ringerMode) {
                    0 -> "Silent"
                    1 -> "Vibrate"
                    else -> "Ring"
                },
                isActive = quickTiles.ringerMode == 2,
                activeColor = palette.secondary,
                onClick = onCycleRingerMode
            )
            QuickSettingCircleTile(
                icon = Icons.Default.ScreenRotation,
                label = "Rotate",
                isActive = quickTiles.isAutoRotateOn,
                activeColor = palette.primary,
                onClick = onToggleAutoRotate
            )
        }

        // Tactile Pill Sliders for Volume & Brightness
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color(0xFF131B2E))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(15.dp)
                )
                Slider(
                    value = quickTiles.volumeFraction,
                    onValueChange = onVolumeChange,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = palette.primary
                    )
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Color(0xFF131B2E))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.BrightnessMedium,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(15.dp)
                )
                Slider(
                    value = quickTiles.brightnessFraction,
                    onValueChange = onBrightnessChange,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = palette.secondary
                    )
                )
            }
        }

        // Pinned Apps Dock or Clipboard Carousel
        if (pinnedShortcuts.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(pinnedShortcuts) { shortcut ->
                    val bmp = remember(shortcut.packageName) { shortcut.icon?.toComposeBitmap(64) }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF131B2E))
                            .clickable {
                                try {
                                    shortcut.launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    if (shortcut.launchIntent != null) {
                                        context.startActivity(shortcut.launchIntent)
                                    }
                                } catch (e: Exception) {
                                }
                                onClose()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = shortcut.label,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = shortcut.label,
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        } else if (clipboardHistory.isNotEmpty()) {
            Text(
                text = "Clip: ${clipboardHistory.first()}",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickSettingCircleTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isActive) activeColor else Color(0xFF161F33))
                .border(
                    width = 1.dp,
                    color = if (isActive) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.08f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) Color.Black else Color.White,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (isActive) activeColor else Color(0xFF94A3B8),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun ProceduralAudioWaveform(
    isPlaying: Boolean,
    accentColor: Color
) {
    val transition = rememberInfiniteTransition(label = "wave")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = if (isPlaying) 0.95f else 0.25f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = if (isPlaying) 1.0f else 0.3f,
        animationSpec = infiniteRepeatable(tween(310), RepeatMode.Reverse),
        label = "b2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = if (isPlaying) 0.85f else 0.2f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "b3"
    )

    Row(
        modifier = Modifier
            .width(18.dp)
            .height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(bar1, bar2, bar3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accentColor)
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%d:%02d".format(min, sec)
}

fun Drawable.toComposeBitmap(maxSizePx: Int = 72): Bitmap {
    if (this is BitmapDrawable && this.bitmap != null) {
        return Bitmap.createScaledBitmap(this.bitmap, maxSizePx, maxSizePx, true)
    }
    val bmp = Bitmap.createBitmap(maxSizePx, maxSizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}

fun launchPayloadIntent(context: Context, payload: IslandPayload) {
    try {
        when (payload) {
            is IslandPayload.FocusGroveActivity -> {
                if (payload.contentIntent != null) {
                    payload.contentIntent.send()
                } else {
                    val launch = context.packageManager.getLaunchIntentForPackage(payload.appPackageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                    }
                }
            }
            is IslandPayload.MediaActivity -> {
                if (payload.contentIntent != null) {
                    payload.contentIntent.send()
                } else if (payload.appPackageName.isNotBlank()) {
                    val launch = context.packageManager.getLaunchIntentForPackage(payload.appPackageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                    }
                }
            }
            is IslandPayload.CommunicationActivity -> {
                payload.contentIntent?.send() ?: payload.acceptIntent?.send()
            }
            is IslandPayload.LiveProgressActivity -> {
                payload.contentIntent?.send()
            }
            else -> {}
        }
    } catch (e: Exception) {
    }
}

fun sendInlineReply(
    context: Context,
    pendingIntent: PendingIntent,
    resultKey: String,
    replyText: String
) {
    try {
        val intent = Intent()
        val bundle = Bundle()
        bundle.putCharSequence(resultKey, replyText)
        val remoteInput = RemoteInput.Builder(resultKey).build()
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, bundle)
        pendingIntent.send(context, 0, intent)
    } catch (e: Exception) {
    }
}