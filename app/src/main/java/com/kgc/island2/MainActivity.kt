package com.kgc.island2

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.*
import com.kgc.island2.service.IslandAccessibilityService
import com.kgc.island2.ui.toComposeBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ObsidianBg = Color(0xFF070A12)
private val GlassCardBg = Color(0xFF131B2E)
private val CardBorderColor = Color(0x1FFFFFFF)
private val EmeraldOk = Color(0xFF10B981)
private val AmberWarn = Color(0xFFF59E0B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IslandStateEngine.loadPersistedPreferences(this)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = ObsidianBg,
                    surface = GlassCardBg,
                    primary = Color(0xFF38BDF8),
                    secondary = Color(0xFF10B981)
                )
            ) {
                KgcStudioDashboard()
            }
        }
    }
}

@Composable
fun KgcStudioDashboard() {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val cutoutConfig by IslandStateEngine.cutoutConfig.collectAsState()
    val displayMode by IslandStateEngine.displayMode.collectAsState()
    val pinnedPackages by IslandStateEngine.pinnedShortcutPackages.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }

    var isAccEnabled by remember { mutableStateOf(false) }
    var isNotifEnabled by remember { mutableStateOf(false) }
    var isWriteSettingsEnabled by remember { mutableStateOf(false) }
    var isBatteryExempt by remember { mutableStateOf(false) }
    var isBtGranted by remember { mutableStateOf(false) }

    val btLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> isBtGranted = granted }

    fun refreshPermissions() {
        isAccEnabled = checkAccessibilityEnabled(context)
        isNotifEnabled = checkNotificationListenerEnabled(context)
        isWriteSettingsEnabled = Settings.System.canWrite(context)
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        isBatteryExempt = pm.isIgnoringBatteryOptimizations(context.packageName)
        isBtGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                    PackageManager.PERMISSION_GRANTED
        } else true
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val grantedCount = listOf(
        isAccEnabled,
        isNotifEnabled,
        isWriteSettingsEnabled,
        isBatteryExempt,
        isBtGranted
    ).count { it }

    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF0C1220),
                tonalElevation = 8.dp
            ) {
                val tabs = listOf(
                    Triple(0, "Status", Icons.Default.Shield),
                    Triple(1, "Style", Icons.Default.Palette),
                    Triple(2, "Calibrate", Icons.Default.Tune),
                    Triple(3, "Lab & Dock", Icons.Default.Science)
                )
                tabs.forEach { (index, title, icon) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            selectedTab = index
                        },
                        icon = { Icon(icon, contentDescription = title) },
                        label = { Text(title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = cutoutConfig.colorPalette.primary,
                            selectedTextColor = cutoutConfig.colorPalette.primary,
                            indicatorColor = cutoutConfig.colorPalette.primary.copy(alpha = 0.15f),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            // Top Brand Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "KGC ISLAND 2",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Flagship Cutout Engine • Focus Grove Ready",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
                if (displayMode == IslandDisplayMode.HIDDEN) {
                    Button(
                        onClick = { IslandStateEngine.wakeFromHidden() },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Wake Island", fontSize = 12.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }

            when (selectedTab) {
                0 -> StatusAndPermissionsTab(
                    context = context,
                    config = cutoutConfig,
                    grantedCount = grantedCount,
                    isAccEnabled = isAccEnabled,
                    isNotifEnabled = isNotifEnabled,
                    isWriteSettingsEnabled = isWriteSettingsEnabled,
                    isBatteryExempt = isBatteryExempt,
                    isBtGranted = isBtGranted,
                    onRequestBt = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    }
                )
                1 -> AppearanceAndTickerTab(context = context, config = cutoutConfig)
                2 -> PrecisionCalibrationTab(context = context, config = cutoutConfig)
                3 -> QuickDockAndLiveLabTab(
                    context = context,
                    pinnedPackages = pinnedPackages
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatusAndPermissionsTab(
    context: Context,
    config: CutoutConfig,
    grantedCount: Int,
    isAccEnabled: Boolean,
    isNotifEnabled: Boolean,
    isWriteSettingsEnabled: Boolean,
    isBatteryExempt: Boolean,
    isBtGranted: Boolean,
    onRequestBt: () -> Unit
) {
    var expandChecklist by remember(grantedCount) { mutableStateOf(grantedCount < 5) }

    // Hero Island Health Score Card
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        config.colorPalette.primary.copy(alpha = 0.22f),
                        GlassCardBg
                    )
                )
            )
            .border(1.dp, config.colorPalette.primary.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(config.colorPalette.primary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (grantedCount == 5) Icons.Default.Verified else Icons.Default.Security,
                            contentDescription = null,
                            tint = config.colorPalette.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (grantedCount == 5) "All Systems Operational" else "$grantedCount / 5 Permissions Ready",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Swipe up on island anytime to collapse or hide",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                }
                Switch(
                    checked = config.isMasterEnabled,
                    onCheckedChange = {
                        IslandStateEngine.saveCutoutConfigToPrefs(
                            context,
                            config.copy(isMasterEnabled = it)
                        )
                    }
                )
            }
        }
    }

    // Collapsible 5-Permission Checklist
    GlassSectionCard(
        title = "SYSTEM PERMISSIONS ($grantedCount/5)",
        trailing = {
            TextButton(onClick = { expandChecklist = !expandChecklist }) {
                Text(
                    text = if (expandChecklist) "Hide" else "Show",
                    color = config.colorPalette.primary,
                    fontSize = 12.sp
                )
            }
        }
    ) {
        AnimatedVisibility(visible = expandChecklist) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PermissionRowItem(
                    title = "1. Accessibility Overlay Engine",
                    subtitle = "Renders the cutout island & gesture host",
                    isGranted = isAccEnabled,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                )
                PermissionRowItem(
                    title = "2. Notification, Lyrics & Focus Grove Bridge",
                    subtitle = "Streams Spotify, synced lyrics & Focus Grove timers",
                    isGranted = isNotifEnabled,
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                )
                PermissionRowItem(
                    title = "3. Modify System Settings",
                    subtitle = "Direct in-island Auto-Rotate & Brightness control",
                    isGranted = isWriteSettingsEnabled,
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                )
                PermissionRowItem(
                    title = "4. Unrestricted Battery Optimization",
                    subtitle = "Prevents OS from killing island in background",
                    isGranted = isBatteryExempt,
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                )
                PermissionRowItem(
                    title = "5. Bluetooth Direct Toggle",
                    subtitle = "Allows turning Bluetooth ON/OFF inside Quick Tools",
                    isGranted = isBtGranted,
                    onClick = onRequestBt
                )
            }
        }
        if (!expandChecklist) {
            Text(
                text = "✓ All 5 core permissions verified. Tap 'Show' to inspect.",
                color = EmeraldOk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    // Focus Grove & Stealth Gesture Settings Card
    GlassSectionCard(title = "FOCUS GROVE & STEALTH BEHAVIOR") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Focus Grove Deep DND Shield",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Suppresses social chat popups while a Focus Grove timer is active",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = config.focusGroveDndShield,
                    onCheckedChange = {
                        IslandStateEngine.saveCutoutConfigToPrefs(
                            context,
                            config.copy(focusGroveDndShield = it)
                        )
                    }
                )
            }

            HorizontalDivider(color = CardBorderColor)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-Unhide on Phone Unlock",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Restores the island automatically after you swipe up to hide it",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = config.autoUnhideOnUnlock,
                    onCheckedChange = {
                        IslandStateEngine.saveCutoutConfigToPrefs(
                            context,
                            config.copy(autoUnhideOnUnlock = it)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun AppearanceAndTickerTab(
    context: Context,
    config: CutoutConfig
) {
    var tickerDraft by remember(config.idleTickerText) { mutableStateOf(config.idleTickerText) }

    // Custom Idle Roll-Down / Marquee Ticker Card
    GlassSectionCard(title = "IDLE ROLL-DOWN / MARQUEE TICKER") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Show Custom Scrolling Text When Idle",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Morphs idle ring into a sleek scrolling status pill",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = config.idleTickerEnabled,
                    onCheckedChange = {
                        IslandStateEngine.saveCutoutConfigToPrefs(
                            context,
                            config.copy(idleTickerEnabled = it)
                        )
                    }
                )
            }

            OutlinedTextField(
                value = tickerDraft,
                onValueChange = {
                    tickerDraft = it
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(idleTickerText = it)
                    )
                },
                label = { Text("Custom Idle Ticker Message") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // Live Lyrics Toggle
    GlassSectionCard(title = "REAL-TIME SYNCED LYRICS (LRCLIB)") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Show Synced Lyrics in Compact Music Pill",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Streams time-synced karaoke lyrics inside the pill & expanded card",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = config.showLiveLyricsInPill,
                onCheckedChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(showLiveLyricsInPill = it)
                    )
                }
            )
        }
    }

    // 6 Accent Color Palettes
    GlassSectionCard(title = "ISLAND ACCENT PALETTE") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandColorPalette.entries.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { palette ->
                        val selected = config.colorPalette == palette
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) palette.primary.copy(alpha = 0.22f) else Color(0xFF0B101D))
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) palette.primary else CardBorderColor,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    IslandStateEngine.saveCutoutConfigToPrefs(
                                        context,
                                        config.copy(colorPalette = palette)
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(palette.primary, palette.secondary)))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = palette.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    // 8 Camera Circle Animation Styles Grid
    GlassSectionCard(title = "8 CAMERA RING ANIMATION STYLES") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleAnimationStyle.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { style ->
                        val isSelected = config.circleAnimationStyle == style
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) config.colorPalette.primary.copy(alpha = 0.18f)
                                    else Color(0xFF0B101D)
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) config.colorPalette.primary else CardBorderColor,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    IslandStateEngine.saveCutoutConfigToPrefs(
                                        context,
                                        config.copy(circleAnimationStyle = style)
                                    )
                                }
                                .padding(12.dp)
                        ) {
                            Text(
                                text = style.label,
                                color = if (isSelected) config.colorPalette.primary else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = style.subtitle,
                                color = Color(0xFF94A3B8),
                                fontSize = 10.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrecisionCalibrationTab(
    context: Context,
    config: CutoutConfig
) {
    GlassSectionCard(
        title = "PORTRAIT CUTOUT ALIGNMENT",
        trailing = {
            TextButton(onClick = { IslandStateEngine.resetOffsetsToHardwareCutout(context) }) {
                Text("Reset Default", color = Color(0xFF38BDF8), fontSize = 12.sp)
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PrecisionStepperSlider(
                label = "Horizontal Offset (X)",
                value = config.offsetX,
                valueRange = -220..220,
                unit = "px",
                accent = config.colorPalette.primary,
                onValueChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(offsetX = it, hasCustomPortraitPos = true)
                    )
                }
            )

            PrecisionStepperSlider(
                label = "Vertical Offset (Y)",
                value = config.offsetY,
                valueRange = -60..180,
                unit = "px",
                accent = config.colorPalette.primary,
                onValueChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(offsetY = it, hasCustomPortraitPos = true)
                    )
                }
            )

            PrecisionStepperSlider(
                label = "Camera Ring Diameter",
                value = config.idleCircleSizeDp,
                valueRange = 22..54,
                unit = "dp",
                accent = config.colorPalette.secondary,
                onValueChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(
                            idleCircleSizeDp = it,
                            baseWidthDp = it,
                            baseHeightDp = it
                        )
                    )
                }
            )
        }
    }

    GlassSectionCard(title = "LANDSCAPE (HORIZONTAL) PUNCH-HOLE") {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PrecisionStepperSlider(
                label = "Landscape Edge Margin (X)",
                value = config.landscapeCutoutX,
                valueRange = -120..260,
                unit = "px",
                accent = config.colorPalette.primary,
                onValueChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(landscapeCutoutX = it, hasCustomLandscapePos = true)
                    )
                }
            )

            PrecisionStepperSlider(
                label = "Landscape Vertical Shift (Y)",
                value = config.landscapeCutoutY,
                valueRange = -240..240,
                unit = "px",
                accent = config.colorPalette.primary,
                onValueChange = {
                    IslandStateEngine.saveCutoutConfigToPrefs(
                        context,
                        config.copy(landscapeCutoutY = it, hasCustomLandscapePos = true)
                    )
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hold & Drag Island on Screen",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Long-press the floating island to drag it directly onto your camera hole",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = config.isHoldAndDragEnabled,
                    onCheckedChange = {
                        IslandStateEngine.saveCutoutConfigToPrefs(
                            context,
                            config.copy(isHoldAndDragEnabled = it)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun QuickDockAndLiveLabTab(
    context: Context,
    pinnedPackages: Set<String>
) {
    // 1-Tap Live Test Lab (Focus Grove, Synced Lyrics, Charging, Split Mode)
    GlassSectionCard(title = "LIVE ENGINE VERIFICATION LAB") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        IslandStateEngine.submitPayload(
                            IslandPayload.FocusGroveActivity(
                                id = "focus_grove_session",
                                sessionTitle = "Deep Work • Focus Grove",
                                treeSpecies = "Emerald Pine",
                                remainingTimeText = "18:45",
                                progressFraction = 0.64f
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Icon(Icons.Default.Park, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Focus Grove", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        IslandStateEngine.submitPayload(
                            IslandPayload.MediaActivity(
                                id = "media_session",
                                trackTitle = "Starboy",
                                artist = "The Weeknd",
                                isPlaying = true,
                                progress = 0.42f,
                                currentPositionMs = 92_000L,
                                durationMs = 230_000L,
                                currentLyricLine = "Look what you've done • I'm a motherfuckin' Starboy"
                            )
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38BDF8))
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Lyrics Pill", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        IslandStateEngine.submitPayload(
                            IslandPayload.SystemAlert(
                                id = "charging_test",
                                title = "SuperVOOC Charging",
                                subtitle = "88%",
                                accentColor = Color(0xFF4ADE80),
                                iconType = AlertIconType.CHARGING
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Charging Alert", fontSize = 12.sp, color = Color.White)
                }

                OutlinedButton(
                    onClick = {
                        IslandStateEngine.removePayload("focus_grove_session")
                        IslandStateEngine.removePayload("media_session")
                        IslandStateEngine.collapseIsland()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear Active Tests", fontSize = 12.sp, color = Color(0xFFF87171))
                }
            }
        }
    }

    // Searchable Installed Apps Grid for Quick Tools Dock
    var searchQuery by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<PinnedAppShortcut>>(emptyList()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolves = pm.queryIntentActivities(mainIntent, 0)
                val apps = resolves.mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString() ?: pkg
                    val icon = info.loadIcon(pm)
                    PinnedAppShortcut(label = label, packageName = pkg, icon = icon)
                }.distinctBy { it.packageName }.sortedBy { it.label }
                installedApps = apps
            } catch (e: Exception) {
            }
        }
    }

    GlassSectionCard(title = "QUICK TOOLS APP DOCK (${pinnedPackages.size}/8 PINNED)") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search installed apps to pin...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            val filtered = remember(installedApps, searchQuery, pinnedPackages) {
                installedApps.filter {
                    searchQuery.isBlank() || it.label.contains(searchQuery, ignoreCase = true)
                }.sortedByDescending { pinnedPackages.contains(it.packageName) }.take(24)
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered) { app ->
                    val isPinned = pinnedPackages.contains(app.packageName)
                    val bmp = remember(app.packageName) { app.icon?.toComposeBitmap(64) }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isPinned) EmeraldOk.copy(alpha = 0.2f) else Color(0xFF0B101D))
                            .border(
                                width = 1.dp,
                                color = if (isPinned) EmeraldOk else CardBorderColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                IslandStateEngine.togglePinnedPackage(context, app.packageName)
                            }
                            .padding(8.dp)
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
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
}

@Composable
private fun GlassSectionCard(
    title: String,
    trailing: @Composable (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(GlassCardBg)
            .border(1.dp, CardBorderColor, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            trailing?.invoke()
        }
        content()
    }
}

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0B101D))
            .border(
                width = 1.dp,
                color = if (isGranted) EmeraldOk.copy(alpha = 0.35f) else AmberWarn.copy(alpha = 0.35f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (isGranted) EmeraldOk.copy(alpha = 0.16f) else AmberWarn.copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (isGranted) "Active" else "Enable",
                color = if (isGranted) EmeraldOk else AmberWarn,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PrecisionStepperSlider(
    label: String,
    value: Int,
    valueRange: IntRange,
    unit: String,
    accent: Color,
    onValueChange: (Int) -> Unit
) {
    val view = LocalView.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onValueChange((value - 1).coerceIn(valueRange))
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "-1", modifier = Modifier.size(14.dp))
                }
                Box(
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.15f))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "$value $unit",
                        color = accent,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                FilledTonalIconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onValueChange((value + 1).coerceIn(valueRange))
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "+1", modifier = Modifier.size(14.dp))
                }
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onValueChange(it.toInt())
            },
            valueRange = valueRange.first.toFloat()..valueRange.last.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent
            )
        )
    }
}

private fun checkAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(context, IslandAccessibilityService::class.java).flattenToString()
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    return enabled.contains(expected) || enabled.contains(context.packageName)
}

private fun checkNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false
    return flat.contains(context.packageName)
}