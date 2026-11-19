package com.kgc.island2.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kgc.island2.ai.OriginAiProcessor
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.*
import com.kgc.island2.ui.IslandOverlayScreen
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

class IslandAccessibilityService : AccessibilityService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry

    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = store

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var windowParams: WindowManager.LayoutParams
    private var composeOverlayView: ComposeView? = null
    private var isViewAttached = false

    private var cameraManager: CameraManager? = null
    private var primaryCameraId: String? = null
    private var isTorchActive = false
    private var audioManager: AudioManager? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == primaryCameraId) {
                isTorchActive = enabled
                IslandStateEngine.updateQuickTileState(torch = enabled)
            }
        }
    }

    private val cameraAvailabilityCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            IslandStateEngine.updatePrivacyDots(camera = true)
        }

        override fun onCameraAvailable(cameraId: String) {
            IslandStateEngine.updatePrivacyDots(camera = false)
        }
    }

    private val systemBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    IslandStateEngine.onScreenPowerStateChanged(false)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    IslandStateEngine.onScreenPowerStateChanged(true)
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = ((level * 100f) / scale).toInt()
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL

                    val wasCharging = IslandStateEngine.quickTileStates.value.isCharging
                    IslandStateEngine.updateQuickTileState(batteryPct = pct, isCharging = charging)

                    if (charging && !wasCharging) {
                        val dur = IslandStateEngine.cutoutConfig.value.chargingDurationMs
                        IslandStateEngine.submitPayload(
                            IslandPayload.SystemAlert(
                                id = "charging_state",
                                title = "Charging",
                                subtitle = "$pct%",
                                accentColor = Color(0xFF4ADE80),
                                iconType = AlertIconType.CHARGING,
                                autoDismissMs = dur
                            )
                        )
                    }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val mode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
                    IslandStateEngine.updateQuickTileState(ringerMode = mode)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    val on = state == BluetoothAdapter.STATE_ON
                    IslandStateEngine.updateQuickTileState(bluetooth = on)
                }
                // Direct Broadcast Bridge from Focus Grove Project
                "com.kgc.focusgrove.TIMER_TICK",
                "com.kgc.island2.FOCUS_GROVE_UPDATE" -> {
                    val isFinished = intent.getBooleanExtra("isFinished", false)
                    if (isFinished) {
                        IslandStateEngine.removePayload("focus_grove_session")
                    } else {
                        val remainingText = intent.getStringExtra("remainingTimeText")
                            ?: intent.getStringExtra("remaining_time")
                            ?: "25:00"
                        val progress = intent.getFloatExtra("progressFraction", 0.5f)
                        val title = intent.getStringExtra("sessionTitle") ?: "Focus Grove"
                        val species = intent.getStringExtra("treeSpecies") ?: "Emerald Pine"
                        val paused = intent.getBooleanExtra("isPaused", false)

                        IslandStateEngine.submitPayload(
                            IslandPayload.FocusGroveActivity(
                                id = "focus_grove_session",
                                sessionTitle = title,
                                treeSpecies = species,
                                remainingTimeText = remainingText,
                                progressFraction = progress,
                                isPaused = paused
                            )
                        )
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        IslandStateEngine.loadPersistedPreferences(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager

        try {
            primaryCameraId = cameraManager?.cameraIdList?.firstOrNull()
            cameraManager?.registerTorchCallback(torchCallback, null)
            cameraManager?.registerAvailabilityCallback(cameraAvailabilityCallback, null)
        } catch (e: Exception) {
        }

        syncInitialHardwareStates()
        registerSystemReceivers()
        attachIslandOverlayWindow()
        observeDisplayModeAndCutout()
    }

    private fun syncInitialHardwareStates() {
        try {
            val btManager = getSystemService(BLUETOOTH_SERVICE) as? BluetoothManager
            val btOn = btManager?.adapter?.isEnabled == true
            val rotateOn = Settings.System.getInt(
                contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                0
            ) == 1
            val ringer = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
            val maxVol = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
            val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
            val bright = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f

            IslandStateEngine.updateQuickTileState(
                bluetooth = btOn,
                autoRotate = rotateOn,
                ringerMode = ringer,
                volumeFraction = (curVol.toFloat() / maxVol).coerceIn(0f, 1f),
                brightnessFraction = bright.coerceIn(0f, 1f)
            )
        } catch (e: Exception) {
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerSystemReceivers() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction("com.kgc.focusgrove.TIMER_TICK")
            addAction("com.kgc.island2.FOCUS_GROVE_UPDATE")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemBroadcastReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(systemBroadcastReceiver, filter)
        }
    }

    private fun attachIslandOverlayWindow() {
        if (isViewAttached) return
        val density = resources.displayMetrics.density
        val cfg = IslandStateEngine.cutoutConfig.value

        windowParams = WindowManager.LayoutParams(
            (cfg.idleCircleSizeDp * density).toInt(),
            (cfg.idleCircleSizeDp * density).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = cfg.offsetX
            y = cfg.offsetY
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandAccessibilityService)
            setViewTreeViewModelStoreOwner(this@IslandAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@IslandAccessibilityService)

            setContent {
                IslandOverlayScreen(
                    onToggleTorch = { toggleFlashlight() },
                    onToggleBluetooth = { toggleBluetoothDirectly() },
                    onToggleAutoRotate = { toggleAutoRotateDirectly() },
                    onCycleRingerMode = { cycleRingerModeDirectly() },
                    onVolumeChange = { setMusicVolume(it) },
                    onBrightnessChange = { setScreenBrightness(it) },
                    onDragReposition = { dx, dy ->
                        IslandStateEngine.updateDraggedOffsetInMemory(dx, dy)
                    },
                    onDragRepositionEnd = {
                        IslandStateEngine.commitCutoutConfigToDisk(this@IslandAccessibilityService)
                    }
                )
            }
        }

        try {
            windowManager.addView(view, windowParams)
            composeOverlayView = view
            isViewAttached = true
        } catch (e: Exception) {
        }
    }

    private fun observeDisplayModeAndCutout() {
        serviceScope.launch {
            combine(
                IslandStateEngine.displayMode,
                IslandStateEngine.cutoutConfig
            ) { mode: IslandDisplayMode, config: CutoutConfig ->
                Pair(mode, config)
            }.collectLatest { pair ->
                val mode = pair.first
                val config = pair.second
                if (!isViewAttached || composeOverlayView == null) return@collectLatest

                val density = resources.displayMetrics.density
                val circlePx = (config.idleCircleSizeDp.coerceIn(22, 54) * density).toInt()
                val idleW = if (config.idleTickerEnabled && config.idleTickerText.isNotBlank()) {
                    (156 * density).toInt()
                } else {
                    circlePx
                }

                val (targetW, targetH) = when (mode) {
                    IslandDisplayMode.HIDDEN -> Pair((26 * density).toInt(), (26 * density).toInt())
                    IslandDisplayMode.IDLE -> Pair(idleW, circlePx)
                    IslandDisplayMode.COMPACT_SINGLE -> Pair((225 * density).toInt(), (38 * density).toInt())
                    IslandDisplayMode.COMPACT_SPLIT -> Pair((284 * density).toInt(), (38 * density).toInt())
                    IslandDisplayMode.EXPANDED_CARD -> Pair((356 * density).toInt(), (208 * density).toInt())
                    IslandDisplayMode.ORIGIN_DRAG_WHEEL -> Pair((356 * density).toInt(), (185 * density).toInt())
                    IslandDisplayMode.QUICK_TOOLS -> Pair((356 * density).toInt(), (224 * density).toInt())
                }

                windowParams.width = targetW
                windowParams.height = targetH

                if (config.isLandscape && (mode == IslandDisplayMode.IDLE || mode == IslandDisplayMode.HIDDEN)) {
                    windowParams.gravity = if (config.landscapeRotation == Surface.ROTATION_270) {
                        Gravity.CENTER_VERTICAL or Gravity.END
                    } else {
                        Gravity.CENTER_VERTICAL or Gravity.START
                    }
                    windowParams.x = config.landscapeCutoutX
                    windowParams.y = config.landscapeCutoutY
                } else {
                    windowParams.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    windowParams.x = config.offsetX
                    windowParams.y = config.offsetY
                }

                try {
                    windowManager.updateViewLayout(composeOverlayView, windowParams)
                } catch (e: Exception) {
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLand = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        val rotation = try {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        } catch (e: Exception) {
            Surface.ROTATION_0
        }
        val cur = IslandStateEngine.cutoutConfig.value
        IslandStateEngine.updateCutoutConfig(
            cur.copy(isLandscape = isLand, landscapeRotation = rotation)
        )
    }

    private fun toggleFlashlight() {
        try {
            val id = primaryCameraId ?: return
            val next = !isTorchActive
            cameraManager?.setTorchMode(id, next)
            isTorchActive = next
            IslandStateEngine.updateQuickTileState(torch = next)
        } catch (e: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun toggleBluetoothDirectly() {
        try {
            val btManager = getSystemService(BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: return
            val currentlyEnabled = adapter.isEnabled
            @Suppress("DEPRECATION")
            val changed = if (currentlyEnabled) adapter.disable() else adapter.enable()
            if (changed) {
                IslandStateEngine.updateQuickTileState(bluetooth = !currentlyEnabled)
            } else {
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
        } catch (e: Exception) {
        }
    }

    private fun toggleAutoRotateDirectly() {
        try {
            if (Settings.System.canWrite(this)) {
                val cur = Settings.System.getInt(
                    contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    0
                )
                val next = if (cur == 1) 0 else 1
                Settings.System.putInt(
                    contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    next
                )
                IslandStateEngine.updateQuickTileState(autoRotate = next == 1)
            }
        } catch (e: Exception) {
        }
    }

    private fun cycleRingerModeDirectly() {
        try {
            val am = audioManager ?: return
            val next = when (am.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            am.ringerMode = next
            IslandStateEngine.updateQuickTileState(ringerMode = next)
        } catch (e: Exception) {
            try {
                audioManager?.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                IslandStateEngine.updateQuickTileState(ringerMode = AudioManager.RINGER_MODE_VIBRATE)
            } catch (ex: Exception) {
            }
        }
    }

    private fun setMusicVolume(fraction: Float) {
        try {
            val am = audioManager ?: return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (fraction.coerceIn(0f, 1f) * max).toInt()
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            IslandStateEngine.updateQuickTileState(volumeFraction = fraction)
        } catch (e: Exception) {
        }
    }

    private fun setScreenBrightness(fraction: Float) {
        try {
            if (Settings.System.canWrite(this)) {
                val target = (fraction.coerceIn(0.05f, 1f) * 255).toInt()
                Settings.System.putInt(
                    contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    target
                )
                IslandStateEngine.updateQuickTileState(brightnessFraction = fraction)
            }
        } catch (e: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkg = event.packageName?.toString() ?: return
                if (pkg.contains("biometric", ignoreCase = true) ||
                    pkg.contains("fingerprint", ignoreCase = true)
                ) {
                    IslandStateEngine.submitPayload(
                        IslandPayload.SystemAlert(
                            id = "biometric_auth",
                            title = "Biometric Verify",
                            subtitle = "Active",
                            accentColor = Color(0xFF38BDF8),
                            iconType = AlertIconType.BIOMETRIC
                        )
                    )
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                val text = event.text?.joinToString(" ")?.trim().orEmpty()
                if (text.length in 4..180) {
                    serviceScope.launch {
                        OriginAiProcessor.processCopiedText(this@IslandAccessibilityService, text)
                    }
                }
            }
            else -> {}
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        serviceScope.cancel()
        try {
            unregisterReceiver(systemBroadcastReceiver)
            cameraManager?.unregisterTorchCallback(torchCallback)
            cameraManager?.unregisterAvailabilityCallback(cameraAvailabilityCallback)
            if (isViewAttached && composeOverlayView != null) {
                windowManager.removeView(composeOverlayView)
                isViewAttached = false
            }
        } catch (e: Exception) {
        }
    }
}