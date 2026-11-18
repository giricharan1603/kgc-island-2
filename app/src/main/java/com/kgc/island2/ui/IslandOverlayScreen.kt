package com.kgc.island2.ui

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.*
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun IslandOverlayScreen(
    onLaunchTargetApp: (TargetAppInfo, String) -> Unit,
    onPasteClipboard: (String) -> Unit,
    onExecutePendingIntent: (PendingIntent?) -> Unit,
    onToggleTorch: () -> Unit = {},
    onToggleBluetooth: () -> Unit = {},
    onToggleHotspot: () -> Unit = {},
    onToggleAutoRotate: () -> Unit = {},
    onCycleRingerMode: () -> Unit = {},
    onAdjustMediaVolume: (Int) -> Unit = {},
    onDragReposition: (Float, Float) -> Unit = { _, _ -> },
    onDragRepositionEnd: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("kgc_island2_prefs", Context.MODE_PRIVATE) }

    val displayMode by IslandStateEngine.displayMode.collectAsState()
    val primarySlot by IslandStateEngine.primarySlot.collectAsState()
    val secondarySlot by IslandStateEngine.secondarySlot.collectAsState()
    val privacyState by IslandStateEngine.privacyState.collectAsState()
    val quickTiles by IslandStateEngine.quickTileStates.collectAsState()
    val burnInOffset by IslandStateEngine.burnInOffset.collectAsState()
    val stashItems by IslandStateEngine.stashItems.collectAsState()
    val clipboardHistory by IslandStateEngine.clipboardHistory.collectAsState()
    val cutoutConfig by IslandStateEngine.cutoutConfig.collectAsState()

    var themeStyle by remember {
        mutableStateOf(prefs.getString("idle_theme_style", "UCHIHA_EYES_VISOR").orEmpty())
    }
    var colorPalette by remember {
        mutableStateOf(prefs.getString("idle_color_palette", "CRIMSON_BLAZE").orEmpty())
    }
    var isIdleTextEnabled by remember {
        mutableStateOf(prefs.getBoolean("idle_text_enabled", false))
    }
    var idleCustomText by remember {
        mutableStateOf(prefs.getString("idle_custom_text", "GIRI | KGC ISLAND 2").orEmpty())
    }

    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, _ ->
            themeStyle = sp.getString("idle_theme_style", "UCHIHA_EYES_VISOR").orEmpty()
            colorPalette = sp.getString("idle_color_palette", "CRIMSON_BLAZE").orEmpty()
            isIdleTextEnabled = sp.getBoolean("idle_text_enabled", false)
            idleCustomText = sp.getString("idle_custom_text", "GIRI | KGC ISLAND 2").orEmpty()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val isVisorTheme = themeStyle == "UCHIHA_EYES_VISOR" ||
            themeStyle == "GOJO_INFINITY_EYES" ||
            themeStyle == "SHADOW_MONARCH_EYES"
    val isSpiritBombCutout = themeStyle == "SPIRIT_BOMB_CUTOUT"

    val transition = updateTransition(targetState = displayMode, label = "island_morph")

    val totalWidth by transition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.74f, stiffness = 360f) },
        label = "width"
    ) { mode ->
        when (mode) {
            IslandDisplayMode.IDLE -> {
                when {
                    isIdleTextEnabled && idleCustomText.isNotBlank() -> 185.dp
                    isVisorTheme -> 132.dp
                    isSpiritBombCutout -> (cutoutConfig.idleCircleSizeDp + 26).dp
                    privacyState.isCameraActive || privacyState.isMicActive -> (cutoutConfig.idleCircleSizeDp + 18).dp
                    else -> cutoutConfig.idleCircleSizeDp.dp
                }
            }
            IslandDisplayMode.COMPACT_SINGLE -> 215.dp
            IslandDisplayMode.COMPACT_SPLIT -> 266.dp
            IslandDisplayMode.EXPANDED_CARD,
            IslandDisplayMode.ORIGIN_DRAG_WHEEL,
            IslandDisplayMode.QUICK_TOOLS -> 356.dp
        }
    }

    val totalHeight by transition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.74f, stiffness = 360f) },
        label = "height"
    ) { mode ->
        when (mode) {
            IslandDisplayMode.IDLE -> {
                when {
                    isSpiritBombCutout -> (cutoutConfig.idleCircleSizeDp + 58).dp
                    isVisorTheme -> 40.dp
                    isIdleTextEnabled && idleCustomText.isNotBlank() -> 34.dp
                    else -> cutoutConfig.idleCircleSizeDp.dp
                }
            }
            IslandDisplayMode.COMPACT_SINGLE,
            IslandDisplayMode.COMPACT_SPLIT -> 38.dp
            IslandDisplayMode.EXPANDED_CARD,
            IslandDisplayMode.ORIGIN_DRAG_WHEEL,
            IslandDisplayMode.QUICK_TOOLS -> 212.dp
        }
    }

    val cornerRadius by transition.animateDp(
        transitionSpec = { spring(dampingRatio = 0.78f, stiffness = 400f) },
        label = "corner"
    ) { mode ->
        when (mode) {
            IslandDisplayMode.IDLE,
            IslandDisplayMode.COMPACT_SINGLE,
            IslandDisplayMode.COMPACT_SPLIT -> 50.dp
            IslandDisplayMode.EXPANDED_CARD,
            IslandDisplayMode.ORIGIN_DRAG_WHEEL,
            IslandDisplayMode.QUICK_TOOLS -> 32.dp
        }
    }

    val isSplitMode = displayMode == IslandDisplayMode.COMPACT_SPLIT
    val isIdleMode = displayMode == IslandDisplayMode.IDLE

    Box(
        modifier = Modifier
            .offset { burnInOffset }
            .width(totalWidth)
            .height(totalHeight)
            .pointerInput(displayMode) {
                var totalDx = 0f
                var totalDy = 0f
                detectDragGestures(
                    onDragStart = {
                        totalDx = 0f
                        totalDy = 0f
                    },
                    onDragEnd = {
                        if (totalDy < -24f) {
                            if (displayMode == IslandDisplayMode.EXPANDED_CARD ||
                                displayMode == IslandDisplayMode.QUICK_TOOLS ||
                                displayMode == IslandDisplayMode.ORIGIN_DRAG_WHEEL
                            ) {
                                IslandStateEngine.collapseIsland()
                            } else {
                                IslandStateEngine.minimizeToIdle()
                            }
                        } else if (abs(totalDx) > 42f) {
                            IslandStateEngine.minimizeToIdle()
                        } else if (totalDy > 30f &&
                            (displayMode == IslandDisplayMode.COMPACT_SINGLE ||
                                    displayMode == IslandDisplayMode.COMPACT_SPLIT)
                        ) {
                            IslandStateEngine.expandIsland()
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                    }
                )
            }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragReposition(dragAmount.x, dragAmount.y)
                    },
                    onDragEnd = {
                        onDragRepositionEnd()
                    },
                    onDragCancel = {
                        onDragRepositionEnd()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (isSplitMode) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50.dp))
                        .background(Color.Black)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50.dp))
                        .clickable { IslandStateEngine.expandIsland() }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    CompactSingleView(
                        payload = primarySlot,
                        privacy = privacyState
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), CircleShape)
                        .clickable {
                            if (secondarySlot != null) {
                                IslandStateEngine.swapPrimaryAndSecondary()
                            } else {
                                IslandStateEngine.openQuickTools()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    SideCircleContent(secondaryPayload = secondarySlot)
                }
            }
        } else {
            val containerShape = RoundedCornerShape(cornerRadius)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(if (isIdleMode && isSpiritBombCutout) RoundedCornerShape(12.dp) else containerShape)
                    .background(if (isIdleMode) Color.Transparent else Color.Black)
                    .then(
                        if (!isIdleMode) {
                            Modifier.border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF38BDF8).copy(alpha = 0.45f),
                                        Color.White.copy(alpha = 0.12f),
                                        Color(0xFFA855F7).copy(alpha = 0.45f)
                                    )
                                ),
                                shape = containerShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        when (displayMode) {
                            IslandDisplayMode.IDLE -> {
                                if (primarySlot !is IslandPayload.Idle) {
                                    IslandStateEngine.restoreFromMinimized()
                                } else {
                                    IslandStateEngine.openQuickTools()
                                }
                            }
                            IslandDisplayMode.COMPACT_SINGLE -> {
                                IslandStateEngine.expandIsland()
                            }
                            else -> {}
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                when (displayMode) {
                    IslandDisplayMode.IDLE -> IdleThemedCutoutView(
                        privacy = privacyState,
                        activeMinimizedPayload = primarySlot,
                        themeStyle = themeStyle,
                        colorPalette = colorPalette,
                        isIdleTextEnabled = isIdleTextEnabled,
                        idleCustomText = idleCustomText,
                        circleDiameterDp = cutoutConfig.idleCircleSizeDp
                    )
                    IslandDisplayMode.COMPACT_SINGLE -> Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        CompactSingleView(
                            payload = primarySlot,
                            privacy = privacyState
                        )
                    }
                    IslandDisplayMode.EXPANDED_CARD -> Box(modifier = Modifier.padding(14.dp)) {
                        ExpandedCardView(
                            payload = primarySlot,
                            context = context,
                            onExecutePendingIntent = onExecutePendingIntent
                        )
                    }
                    IslandDisplayMode.ORIGIN_DRAG_WHEEL -> Box(modifier = Modifier.padding(14.dp)) {
                        if (primarySlot is IslandPayload.OriginCopyDragAction) {
                            OriginActionWheelView(
                                payload = primarySlot as IslandPayload.OriginCopyDragAction,
                                onLaunchTargetApp = onLaunchTargetApp
                            )
                        }
                    }
                    IslandDisplayMode.QUICK_TOOLS -> Box(modifier = Modifier.padding(14.dp)) {
                        IdleQuickToolsDock(
                            stashItems = stashItems,
                            clipboardHistory = clipboardHistory,
                            quickTiles = quickTiles,
                            onPasteClipboard = onPasteClipboard,
                            onToggleTorch = onToggleTorch,
                            onToggleBluetooth = onToggleBluetooth,
                            onToggleAutoRotate = onToggleAutoRotate,
                            onCycleRingerMode = onCycleRingerMode,
                            onAdjustMediaVolume = onAdjustMediaVolume
                        )
                    }
                    IslandDisplayMode.COMPACT_SPLIT -> {}
                }
            }
        }
    }
}

@Composable
private fun IdleThemedCutoutView(
    privacy: PrivacyIndicatorState,
    activeMinimizedPayload: IslandPayload?,
    themeStyle: String,
    colorPalette: String,
    isIdleTextEnabled: Boolean,
    idleCustomText: String,
    circleDiameterDp: Int
) {
    val infiniteTransition = rememberInfiniteTransition(label = "anime_idle_anim")

    val rotationDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    // Periodic Eye Blink (Open most of the time, quick blink every 3.5s)
    val blinkProgress by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.05f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3600
                1f at 0
                1f at 3250
                0.05f at 3400
                1f at 3550
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "blink"
    )

    val (primaryAccent, secondaryAccent) = remember(colorPalette, activeMinimizedPayload, privacy) {
        when {
            privacy.isCameraActive -> Color(0xFF22C55E) to Color(0xFF4ADE80)
            privacy.isMicActive -> Color(0xFFF97316) to Color(0xFFFACC15)
            activeMinimizedPayload is IslandPayload.MediaActivity ->
                activeMinimizedPayload.accentColor to Color(0xFFA855F7)
            colorPalette == "CRIMSON_BLAZE" -> Color(0xFFEF4444) to Color(0xFF991B1B)
            colorPalette == "ROYAL_AMETHYST" -> Color(0xFFA855F7) to Color(0xFF6366F1)
            colorPalette == "SUNSET_GOLD" -> Color(0xFFFACC15) to Color(0xFFF97316)
            colorPalette == "MATRIX_EMERALD" -> Color(0xFF10B981) to Color(0xFF059669)
            colorPalette == "MONO_SILVER" -> Color(0xFFE2E8F0) to Color(0xFF64748B)
            else -> Color(0xFF38BDF8) to Color(0xFF0284C7) // CYBER_CYAN / Spirit Bomb
        }
    }

    // Roll-Down Text Mode
    if (isIdleTextEnabled && idleCustomText.isNotBlank()) {
        val phrases = remember(idleCustomText) {
            idleCustomText.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                .ifEmpty { listOf(idleCustomText) }
        }
        var phraseIndex by remember { mutableIntStateOf(0) }
        LaunchedEffect(phrases) {
            while (true) {
                delay(2600L)
                phraseIndex = (phraseIndex + 1) % phrases.size
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(50.dp))
                .background(Color.Black.copy(alpha = 0.9f))
                .border(
                    width = 1.8.dp,
                    brush = Brush.horizontalGradient(listOf(primaryAccent, secondaryAccent, primaryAccent)),
                    shape = RoundedCornerShape(50.dp)
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(primaryAccent)
            )
            Spacer(modifier = Modifier.width(8.dp))
            AnimatedContent(
                targetState = phrases[phraseIndex % phrases.size],
                transitionSpec = {
                    (slideInVertically { -it } + fadeIn()) togetherWith
                            (slideOutVertically { it } + fadeOut())
                },
                label = "roll_down_text"
            ) { currentPhrase ->
                Text(
                    text = currentPhrase,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    // Theme 1: Sharingan & Rinnegan Glowing Red Visor Pill (Image 1) + Gojo / Shadow Monarch Visors
    if (themeStyle == "UCHIHA_EYES_VISOR" ||
        themeStyle == "GOJO_INFINITY_EYES" ||
        themeStyle == "SHADOW_MONARCH_EYES"
    ) {
        val visorBorderColor = when (themeStyle) {
            "GOJO_INFINITY_EYES" -> Color(0xFF38BDF8)
            "SHADOW_MONARCH_EYES" -> Color(0xFFA855F7)
            else -> Color(0xFFFF1E1E)
        }

        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = 4.dp.toPx()

            // Outer Neon Red/Cyan/Purple Halo Glow (Like Image 1)
            drawRoundRect(
                color = visorBorderColor.copy(alpha = 0.32f * pulseScale.coerceIn(0.8f, 1.1f)),
                topLeft = Offset(pad * 0.3f, pad * 0.3f),
                size = Size(w - pad * 0.6f, h - pad * 0.6f),
                cornerRadius = CornerRadius(h / 2f, h / 2f),
                style = Stroke(width = 6.dp.toPx())
            )

            // Pitch Black Inner Visor Capsule
            drawRoundRect(
                color = Color.Black,
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2, h - pad * 2),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )

            // Crisp Glowing Neon Rim
            drawRoundRect(
                color = visorBorderColor,
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2, h - pad * 2),
                cornerRadius = CornerRadius(h / 2f, h / 2f),
                style = Stroke(width = 2.4.dp.toPx())
            )

            val leftEyeCenter = Offset(w * 0.25f, h * 0.5f)
            val rightEyeCenter = Offset(w * 0.75f, h * 0.5f)
            val eyeRadius = (h * 0.24f) * blinkProgress

            if (eyeRadius > 1.5f) {
                when (themeStyle) {
                    "UCHIHA_EYES_VISOR" -> {
                        // Left Eye: White sclera slant + Red Sharingan with rotating 3 Tomoe
                        drawOval(
                            color = Color(0xFFE2E8F0),
                            topLeft = Offset(leftEyeCenter.x - h * 0.30f, leftEyeCenter.y - eyeRadius),
                            size = Size(h * 0.60f, eyeRadius * 2f)
                        )
                        drawCircle(
                            color = Color(0xFFDC2626),
                            radius = eyeRadius * 0.85f,
                            center = leftEyeCenter
                        )
                        drawCircle(
                            color = Color.Black,
                            radius = eyeRadius * 0.30f,
                            center = leftEyeCenter
                        )
                        rotate(degrees = rotationDeg, pivot = leftEyeCenter) {
                            val ringR = eyeRadius * 0.56f
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.65f),
                                radius = ringR,
                                center = leftEyeCenter,
                                style = Stroke(width = 1.dp.toPx())
                            )
                            for (i in 0..2) {
                                val angleRad = (i * 120.0) * (Math.PI / 180.0)
                                val tx = leftEyeCenter.x + (ringR * cos(angleRad)).toFloat()
                                val ty = leftEyeCenter.y + (ringR * sin(angleRad)).toFloat()
                                drawCircle(
                                    color = Color.Black,
                                    radius = eyeRadius * 0.16f,
                                    center = Offset(tx, ty)
                                )
                            }
                        }

                        // Right Eye: Concentric Purple Rinnegan (Like Image 1)
                        drawOval(
                            color = Color(0xFFC4B5FD),
                            topLeft = Offset(rightEyeCenter.x - h * 0.30f, rightEyeCenter.y - eyeRadius),
                            size = Size(h * 0.60f, eyeRadius * 2f)
                        )
                        drawCircle(
                            color = Color(0xFF9333EA),
                            radius = eyeRadius * 0.88f,
                            center = rightEyeCenter
                        )
                        for (ring in 1..3) {
                            drawCircle(
                                color = Color(0xFF2E1065),
                                radius = eyeRadius * (ring * 0.26f),
                                center = rightEyeCenter,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        }
                        drawCircle(
                            color = Color.Black,
                            radius = eyeRadius * 0.18f,
                            center = rightEyeCenter
                        )
                    }

                    "GOJO_INFINITY_EYES" -> {
                        listOf(leftEyeCenter, rightEyeCenter).forEach { center ->
                            drawOval(
                                color = Color(0xFFE0F2FE),
                                topLeft = Offset(center.x - h * 0.28f, center.y - eyeRadius),
                                size = Size(h * 0.56f, eyeRadius * 2f)
                            )
                            drawCircle(
                                color = Color(0xFF0284C7),
                                radius = eyeRadius * 0.85f,
                                center = center
                            )
                            drawCircle(
                                color = Color(0xFF7DD3FC),
                                radius = eyeRadius * 0.45f,
                                center = center
                            )
                            drawCircle(
                                color = Color.White,
                                radius = eyeRadius * 0.20f,
                                center = center
                            )
                        }
                    }

                    "SHADOW_MONARCH_EYES" -> {
                        listOf(leftEyeCenter, rightEyeCenter).forEach { center ->
                            val flamePath = Path().apply {
                                moveTo(center.x - h * 0.28f, center.y)
                                quadraticTo(center.x, center.y - eyeRadius * 1.3f, center.x + h * 0.28f, center.y - eyeRadius * 0.3f)
                                quadraticTo(center.x, center.y + eyeRadius * 1.1f, center.x - h * 0.28f, center.y)
                                close()
                            }
                            drawPath(path = flamePath, color = Color(0xFFA855F7))
                            drawCircle(color = Color.White, radius = eyeRadius * 0.28f, center = center)
                        }
                    }
                }
            }
        }
        return
    }

    // Theme 2: Goku Super Saiyan Spirit Bomb Cutout (Image 2)
    if (themeStyle == "SPIRIT_BOMB_CUTOUT") {
        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
            val orbCenter = Offset(size.width / 2f, (circleDiameterDp / 2f + 6f).dp.toPx())
            val orbRadius = (circleDiameterDp / 2f).dp.toPx()

            // Outer Crackling Blue Spirit Bomb Halo
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.28f * pulseScale.coerceIn(0.8f, 1.15f)),
                radius = orbRadius * 1.24f,
                center = orbCenter,
                style = Stroke(width = 5.5.dp.toPx())
            )

            // Rotating Electric Cyan Energy Arcs Around Camera Hole
            rotate(degrees = rotationDeg, pivot = orbCenter) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFF0284C7),
                            Color(0xFF7DD3FC),
                            Color.White,
                            Color(0xFF38BDF8),
                            Color(0xFF0284C7)
                        ),
                        center = orbCenter
                    ),
                    radius = orbRadius,
                    center = orbCenter,
                    style = Stroke(width = 3.2.dp.toPx())
                )

                // 6 Orbiting Spirit Energy Sparks
                for (i in 0..5) {
                    val sparkAngle = (i * 60.0) * (Math.PI / 180.0)
                    val sx = orbCenter.x + ((orbRadius * 1.12f) * cos(sparkAngle)).toFloat()
                    val sy = orbCenter.y + ((orbRadius * 1.12f) * sin(sparkAngle)).toFloat()
                    drawCircle(
                        color = Color(0xFFE0F2FE),
                        radius = 2.2.dp.toPx(),
                        center = Offset(sx, sy)
                    )
                }
            }

            // Mini Super Saiyan Character Silhouette Charging the Spirit Bomb Underneath
            val heroTopY = orbCenter.y + orbRadius + 5.dp.toPx()
            val heroCenterX = orbCenter.x

            // Golden Super Saiyan Spiky Hair
            val hairPath = Path().apply {
                moveTo(heroCenterX, heroTopY + 2.dp.toPx())
                lineTo(heroCenterX - 9.dp.toPx(), heroTopY + 5.dp.toPx())
                lineTo(heroCenterX - 5.dp.toPx(), heroTopY + 9.dp.toPx())
                lineTo(heroCenterX - 11.dp.toPx(), heroTopY + 12.dp.toPx())
                lineTo(heroCenterX, heroTopY + 15.dp.toPx())
                lineTo(heroCenterX + 11.dp.toPx(), heroTopY + 12.dp.toPx())
                lineTo(heroCenterX + 5.dp.toPx(), heroTopY + 9.dp.toPx())
                lineTo(heroCenterX + 9.dp.toPx(), heroTopY + 5.dp.toPx())
                close()
            }
            drawPath(path = hairPath, color = Color(0xFFFACC15))

            // Raised Arms Holding Up the Spirit Bomb Camera Cutout
            drawLine(
                color = Color(0xFFFDE047),
                start = Offset(heroCenterX - 6.dp.toPx(), heroTopY + 15.dp.toPx()),
                end = Offset(heroCenterX - 11.dp.toPx(), heroTopY - 1.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFFDE047),
                start = Offset(heroCenterX + 6.dp.toPx(), heroTopY + 15.dp.toPx()),
                end = Offset(heroCenterX + 11.dp.toPx(), heroTopY - 1.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Red/Orange Martial Arts Gi & Blue Sash (Matching Image 2)
            val torsoPath = Path().apply {
                moveTo(heroCenterX - 7.dp.toPx(), heroTopY + 14.dp.toPx())
                lineTo(heroCenterX + 7.dp.toPx(), heroTopY + 14.dp.toPx())
                lineTo(heroCenterX + 12.dp.toPx(), heroTopY + 34.dp.toPx())
                lineTo(heroCenterX - 12.dp.toPx(), heroTopY + 34.dp.toPx())
                close()
            }
            drawPath(path = torsoPath, color = Color(0xFFDC2626))

            // Blue Belt Sash
            drawLine(
                color = Color(0xFF2563EB),
                start = Offset(heroCenterX - 8.dp.toPx(), heroTopY + 23.dp.toPx()),
                end = Offset(heroCenterX + 14.dp.toPx(), heroTopY + 26.dp.toPx()),
                strokeWidth = 2.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        return
    }

    // Standard & Crimson Ronin Circular Punch-Hole Themes
    ComposeCanvas(modifier = Modifier.fillMaxSize()) {
        val strokeWidthPx = 2.8.dp.toPx()
        val radius = (size.minDimension / 2f) - (strokeWidthPx / 2f)
        val centerOffset = Offset(size.width / 2f, size.height / 2f)

        when (themeStyle) {
            "CRIMSON_RONIN_AURA" -> {
                // Blood-red outer katana glow + rotating crimson/black slash ring (Image 1 Bottom)
                drawCircle(
                    color = Color(0xFFEF4444).copy(alpha = 0.35f * pulseScale.coerceIn(0.8f, 1.15f)),
                    radius = radius * 1.12f,
                    center = centerOffset,
                    style = Stroke(width = strokeWidthPx * 1.8f)
                )
                rotate(degrees = rotationDeg, pivot = centerOffset) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color(0xFFDC2626),
                                Color(0xFFFF4D4D),
                                Color.Black,
                                Color(0xFF991B1B),
                                Color(0xFFDC2626)
                            ),
                            center = centerOffset
                        ),
                        radius = radius,
                        center = centerOffset,
                        style = Stroke(width = strokeWidthPx)
                    )
                }
            }
            "RGB_CHROMA" -> {
                rotate(degrees = rotationDeg, pivot = centerOffset) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color(0xFFFF0055),
                                Color(0xFFFFCC00),
                                Color(0xFF00FF66),
                                Color(0xFF00CCFF),
                                Color(0xFF9933FF),
                                Color(0xFFFF0055)
                            ),
                            center = centerOffset
                        ),
                        radius = radius,
                        center = centerOffset,
                        style = Stroke(width = strokeWidthPx)
                    )
                }
            }
            "DUAL_SCANNER" -> {
                rotate(degrees = rotationDeg, pivot = centerOffset) {
                    drawArc(
                        color = primaryAccent,
                        startAngle = 0f,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = secondaryAccent,
                        startAngle = 180f,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    )
                }
            }
            "STARLIGHT" -> {
                drawCircle(
                    color = primaryAccent.copy(alpha = 0.35f),
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = 1.4.dp.toPx())
                )
                for (i in 0..3) {
                    val angleRad = ((rotationDeg + i * 90f).toDouble()) * (Math.PI / 180.0)
                    val dotX = centerOffset.x + (radius * cos(angleRad)).toFloat()
                    val dotY = centerOffset.y + (radius * sin(angleRad)).toFloat()
                    drawCircle(
                        color = if (i % 2 == 0) primaryAccent else secondaryAccent,
                        radius = 3.dp.toPx(),
                        center = Offset(dotX, dotY)
                    )
                }
            }
            "PULSE_GLOW" -> {
                drawCircle(
                    color = primaryAccent.copy(alpha = 0.85f),
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = strokeWidthPx * pulseScale.coerceIn(0.85f, 1.25f))
                )
            }
            "STEALTH_STATIC" -> {
                drawCircle(
                    color = primaryAccent.copy(alpha = 0.65f),
                    radius = radius,
                    center = centerOffset,
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }
            else -> { // CYBER_SWEEP
                rotate(degrees = rotationDeg, pivot = centerOffset) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                primaryAccent,
                                secondaryAccent,
                                primaryAccent.copy(alpha = 0.25f),
                                secondaryAccent,
                                primaryAccent
                            ),
                            center = centerOffset
                        ),
                        radius = radius,
                        center = centerOffset,
                        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
private fun SideCircleContent(secondaryPayload: IslandPayload?) {
    when (secondaryPayload) {
        is IslandPayload.MediaActivity -> {
            ProceduralAudioWaveform(
                isPlaying = secondaryPayload.isPlaying,
                accentColor = secondaryPayload.accentColor
            )
        }
        is IslandPayload.LiveProgressActivity -> {
            Icon(
                imageVector = Icons.Default.Timer,
                contentDescription = null,
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(18.dp)
            )
        }
        else -> {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = "Quick Tools",
                tint = Color(0xFF38BDF8),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CompactSingleView(
    payload: IslandPayload?,
    privacy: PrivacyIndicatorState
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when (payload) {
            is IslandPayload.MediaActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (payload.albumArt != null) {
                        val artBitmap = remember(payload.albumArt) { payload.albumArt.asImageBitmap() }
                        Image(
                            bitmap = artBitmap,
                            contentDescription = null,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = payload.accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = payload.trackTitle,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ProceduralAudioWaveform(
                    isPlaying = payload.isPlaying,
                    accentColor = payload.accentColor
                )
            }

            is IslandPayload.CommunicationActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (payload.isIncomingCall) Icons.Default.Call else Icons.Default.ChatBubble,
                        contentDescription = null,
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = payload.senderName,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = payload.callDurationText ?: "Now",
                    color = Color(0xFF4ADE80),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            is IslandPayload.LiveProgressActivity -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    CircularProgressIndicator(
                        progress = { payload.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier.size(18.dp),
                        color = payload.accentColor,
                        strokeWidth = 2.dp
                    )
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

            is IslandPayload.SystemAlert -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val icon = when (payload.iconType) {
                        AlertIconType.CHARGING -> Icons.Default.Bolt
                        AlertIconType.BLUETOOTH -> Icons.Default.BluetoothConnected
                        AlertIconType.RINGER_SILENT -> Icons.AutoMirrored.Filled.VolumeOff
                        AlertIconType.BIOMETRIC -> Icons.Default.Fingerprint
                        else -> Icons.Default.Notifications
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = payload.accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = payload.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Text(
                    text = payload.subtitle,
                    color = payload.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }

            else -> {
                if (privacy.isCameraActive || privacy.isMicActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (privacy.isCameraActive) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF22C55E))
                            )
                        }
                        if (privacy.isMicActive) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF97316))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedCardView(
    payload: IslandPayload?,
    context: Context,
    onExecutePendingIntent: (PendingIntent?) -> Unit
) {
    when (payload) {
        is IslandPayload.MediaActivity -> {
            var sliderDraggingPos by remember(payload.trackTitle) { mutableStateOf<Float?>(null) }
            val durationSafe = payload.durationMs.coerceAtLeast(1L)
            val currentPos = sliderDraggingPos?.toLong() ?: payload.progressMs.coerceIn(0L, durationSafe)
            val fraction = (currentPos.toFloat() / durationSafe.toFloat()).coerceIn(0f, 1f)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.DarkGray)
                            .clickable { launchPayloadIntent(payload, onExecutePendingIntent) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (payload.albumArt != null) {
                            val artBitmap = remember(payload.albumArt) { payload.albumArt.asImageBitmap() }
                            Image(
                                bitmap = artBitmap,
                                contentDescription = "Open Player",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Album,
                                contentDescription = "Open Player",
                                tint = payload.accentColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = payload.trackTitle,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = payload.artist,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { launchPayloadIntent(payload, onExecutePendingIntent) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open App",
                            tint = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { IslandStateEngine.collapseIsland() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Collapse",
                            tint = Color.White.copy(alpha = 0.75f)
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = fraction,
                        onValueChange = { newFrac ->
                            sliderDraggingPos = newFrac * durationSafe
                        },
                        onValueChangeFinished = {
                            sliderDraggingPos?.let { targetMs ->
                                payload.onSeekTo(targetMs.toLong())
                            }
                            sliderDraggingPos = null
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = payload.accentColor,
                            activeTrackColor = payload.accentColor,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(currentPos),
                            color = Color.LightGray,
                            fontSize = 10.sp
                        )
                        Text(
                            text = formatDurationMs(payload.durationMs),
                            color = Color.LightGray,
                            fontSize = 10.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = payload.onSkipPrevious) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    FilledIconButton(
                        onClick = payload.onPlayPause,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = payload.accentColor),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = if (payload.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.Black,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    IconButton(onClick = payload.onSkipNext) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }

        is IslandPayload.CommunicationActivity -> {
            var replyText by remember { mutableStateOf("") }
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (payload.isIncomingCall) Icons.Default.PhoneInTalk else Icons.Default.MarkChatUnread,
                        contentDescription = null,
                        tint = Color(0xFF4ADE80),
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = payload.senderName,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1
                        )
                        Text(
                            text = payload.messagePreview,
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { IslandStateEngine.collapseIsland() }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.Gray
                        )
                    }
                }

                if (payload.remoteInput != null && payload.replyActionIntent != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.1f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        BasicTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                            cursorBrush = SolidColor(Color(0xFF38BDF8)),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (replyText.isEmpty()) {
                                    Text("Type inline reply...", color = Color.Gray, fontSize = 13.sp)
                                }
                                inner()
                            }
                        )
                        IconButton(
                            onClick = {
                                if (replyText.isNotBlank()) {
                                    sendInlineReply(
                                        context,
                                        payload.remoteInput,
                                        payload.replyActionIntent,
                                        replyText
                                    )
                                    replyText = ""
                                    IslandStateEngine.dismissCurrent()
                                }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                onExecutePendingIntent(payload.declineIntent)
                                IslandStateEngine.dismissCurrent()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Dismiss", color = Color.White)
                        }
                        if (payload.acceptIntent != null) {
                            Button(
                                onClick = {
                                    onExecutePendingIntent(payload.acceptIntent)
                                    IslandStateEngine.collapseIsland()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Open / Answer", color = Color.Black)
                            }
                        }
                    }
                }
            }
        }

        else -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (payload) {
                            is IslandPayload.LiveProgressActivity -> payload.title
                            is IslandPayload.SystemAlert -> payload.title
                            else -> "Active Task"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    IconButton(onClick = { IslandStateEngine.collapseIsland() }) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Collapse",
                            tint = Color.White
                        )
                    }
                }
                Button(
                    onClick = { IslandStateEngine.minimizeToIdle() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Minimize to Camera Ring")
                }
            }
        }
    }
}

@Composable
private fun OriginActionWheelView(
    payload: IslandPayload.OriginCopyDragAction,
    onLaunchTargetApp: (TargetAppInfo, String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = payload.categoryLabel,
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = payload.extractedText,
                    color = Color.White,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { IslandStateEngine.dismissCurrent() }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.Gray
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(payload.targetApps) { app ->
                val iconBitmap = remember(app.packageName) {
                    app.icon.toComposeBitmap(96).asImageBitmap()
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(64.dp)
                        .clickable {
                            onLaunchTargetApp(app, payload.extractedText)
                            IslandStateEngine.dismissCurrent()
                        }
                ) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = app.label,
                        color = Color.White,
                        fontSize = 11.sp,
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
    stashItems: List<StashItem>,
    clipboardHistory: List<String>,
    quickTiles: QuickTileStates,
    onPasteClipboard: (String) -> Unit,
    onToggleTorch: () -> Unit,
    onToggleBluetooth: () -> Unit,
    onToggleAutoRotate: () -> Unit,
    onCycleRingerMode: () -> Unit,
    onAdjustMediaVolume: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Quick Controls (No Hotspot)",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = { IslandStateEngine.collapseIsland() },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.Gray,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // 4 Direct Hardware Toggles (Hotspot Removed)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickSettingCircleTile(
                icon = if (quickTiles.isTorchOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                label = if (quickTiles.isTorchOn) "Torch ON" else "Torch OFF",
                isActive = quickTiles.isTorchOn,
                onClick = onToggleTorch
            )
            QuickSettingCircleTile(
                icon = Icons.Default.Bluetooth,
                label = if (quickTiles.isBluetoothOn) "BT ON" else "BT OFF",
                isActive = quickTiles.isBluetoothOn,
                onClick = onToggleBluetooth
            )
            QuickSettingCircleTile(
                icon = Icons.Default.ScreenRotation,
                label = if (quickTiles.isAutoRotateOn) "Rotate ON" else "Locked",
                isActive = quickTiles.isAutoRotateOn,
                onClick = onToggleAutoRotate
            )
            val ringerLabel = when (quickTiles.ringerMode) {
                0 -> "Silent"
                1 -> "Vibrate"
                else -> "Ring"
            }
            val ringerIcon = when (quickTiles.ringerMode) {
                0 -> Icons.AutoMirrored.Filled.VolumeOff
                1 -> Icons.Default.Vibration
                else -> Icons.AutoMirrored.Filled.VolumeUp
            }
            QuickSettingCircleTile(
                icon = ringerIcon,
                label = ringerLabel,
                isActive = quickTiles.ringerMode == 2,
                onClick = onCycleRingerMode
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = { onAdjustMediaVolume(-1) },
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Vol -", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text(
                text = "Media Volume",
                color = Color.LightGray,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onAdjustMediaVolume(1) },
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f))
            ) {
                Icon(Icons.Default.Add, contentDescription = "Vol +", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }

        if (clipboardHistory.isNotEmpty() || stashItems.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(clipboardHistory) { clipText ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.clickable {
                            onPasteClipboard(clipText)
                            IslandStateEngine.collapseIsland()
                        }
                    ) {
                        Text(
                            text = clipText,
                            color = Color.White,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 130.dp)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingCircleTile(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isActive) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (isActive) Color(0xFF38BDF8) else Color.LightGray,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun ProceduralAudioWaveform(
    isPlaying: Boolean,
    accentColor: Color
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform")
    val barScales = (0..3).map { index ->
        if (isPlaying) {
            infiniteTransition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 300 + (index * 95),
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$index"
            ).value
        } else {
            0.25f
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(18.dp)
            .padding(end = 2.dp)
    ) {
        barScales.forEach { scale ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(scale)
                    .clip(RoundedCornerShape(50))
                    .background(accentColor)
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

private fun Drawable.toComposeBitmap(targetSizePx: Int = 96): Bitmap {
    if (this is BitmapDrawable && this.bitmap != null) {
        return this.bitmap
    }
    val w = if (intrinsicWidth > 0) intrinsicWidth else targetSizePx
    val h = if (intrinsicHeight > 0) intrinsicHeight else targetSizePx
    val bmp = Bitmap.createBitmap(
        w.coerceAtMost(targetSizePx),
        h.coerceAtMost(targetSizePx),
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}

private fun launchPayloadIntent(
    payload: IslandPayload,
    onExecutePendingIntent: (PendingIntent?) -> Unit
) {
    val intent = when (payload) {
        is IslandPayload.MediaActivity -> payload.contentIntent
        is IslandPayload.CommunicationActivity -> payload.acceptIntent ?: payload.replyActionIntent
        is IslandPayload.LiveProgressActivity -> payload.contentIntent
        else -> null
    }
    onExecutePendingIntent(intent)
}

private fun sendInlineReply(
    context: Context,
    remoteInput: RemoteInput,
    replyActionIntent: PendingIntent,
    text: String
) {
    try {
        val fillInIntent = Intent()
        val results = Bundle()
        results.putCharSequence(remoteInput.resultKey, text)
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillInIntent, results)
        replyActionIntent.send(context, 0, fillInIntent)
    } catch (e: Exception) {
    }
}