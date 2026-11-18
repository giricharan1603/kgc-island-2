package com.kgc.island2.service

import android.accessibilityservice.AccessibilityService
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.AlertIconType
import com.kgc.island2.model.CutoutConfig
import com.kgc.island2.model.IslandDisplayMode
import com.kgc.island2.model.IslandPayload
import com.kgc.island2.model.TargetAppInfo
import com.kgc.island2.ui.IslandOverlayScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class IslandAccessibilityService : AccessibilityService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var windowParams: WindowManager.LayoutParams
    private var composeOverlayView: ComposeView? = null
    private var isViewAttached = false

    private lateinit var cameraManager: CameraManager
    private lateinit var audioManager: AudioManager
    private lateinit var clipboardManager: ClipboardManager

    private var torchCameraId: String? = null
    private var isTorchOn = false
    private var isBluetoothOn = false
    private var lastChargingState = false
    private var lastClipboardText = ""

    private val prefs by lazy {
        getSharedPreferences("kgc_island2_prefs", Context.MODE_PRIVATE)
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            isTorchOn = enabled
            syncQuickTiles()
        }
    }

    private val systemBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                            status == BatteryManager.BATTERY_STATUS_FULL
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)

                    if (isCharging && !lastChargingState) {
                        IslandStateEngine.submitPayload(
                            IslandPayload.SystemAlert(
                                id = "charging_state",
                                title = "⚡ $pct%",
                                subtitle = "Super Charging",
                                accentColor = Color(0xFF4ADE80),
                                iconType = AlertIconType.CHARGING,
                                autoDismissMs = 6500L
                            )
                        )
                    }
                    lastChargingState = isCharging
                }

                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    isBluetoothOn = (state == BluetoothAdapter.STATE_ON)
                    syncQuickTiles()
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    syncQuickTiles()
                }

                Intent.ACTION_SCREEN_OFF -> {
                    IslandStateEngine.onScreenPowerStateChanged(false)
                }

                Intent.ACTION_SCREEN_ON -> {
                    IslandStateEngine.onScreenPowerStateChanged(true)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        cameraManager = getSystemService(CAMERA_SERVICE) as CameraManager
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager

        loadSavedCutoutPrefs()

        try {
            torchCameraId = cameraManager.cameraIdList.firstOrNull()
            cameraManager.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
        }

        try {
            val btManager = getSystemService(BLUETOOTH_SERVICE) as? BluetoothManager
            isBluetoothOn = btManager?.adapter?.isEnabled == true
        } catch (e: Exception) {
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        attachComposeOverlayWindow()
        registerSystemReceivers()
        syncQuickTiles()

        serviceScope.launch {
            combine(
                IslandStateEngine.displayMode,
                IslandStateEngine.cutoutConfig
            ) { mode: IslandDisplayMode, config: CutoutConfig ->
                Pair(mode, config)
            }.collectLatest { pair ->
                updateOverlayWindowGeometry(pair.first, pair.second)
            }
        }
    }

    private fun attachComposeOverlayWindow() {
        if (isViewAttached) return
        val density = resources.displayMetrics.density
        val cfg = IslandStateEngine.cutoutConfig.value

        windowParams = WindowManager.LayoutParams(
            (cfg.idleCircleSizeDp * density).roundToInt(),
            (cfg.idleCircleSizeDp * density).roundToInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = cfg.offsetX
            y = cfg.offsetY
        }

        composeOverlayView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandAccessibilityService)
            setViewTreeViewModelStoreOwner(this@IslandAccessibilityService)
            setViewTreeSavedStateRegistryOwner(this@IslandAccessibilityService)
            setContent {
                IslandOverlayScreen(
                    onLaunchTargetApp = { app, text -> launchTargetAppWithText(app, text) },
                    onPasteClipboard = { text -> pasteIntoFocusedNode(text) },
                    onExecutePendingIntent = { pendingIntent -> executePendingIntent(pendingIntent) },
                    onToggleTorch = { toggleTorchDirect() },
                    onToggleBluetooth = { toggleBluetoothDirect() },
                    onToggleAutoRotate = { toggleAutoRotateDirect() },
                    onCycleRingerMode = { cycleRingerModeDirect() },
                    onAdjustMediaVolume = { dir -> adjustMediaVolumeDirect(dir) },
                    onDragReposition = { dx, dy -> handleLiveDragReposition(dx, dy) },
                    onDragRepositionEnd = { saveCurrentCutoutPrefs() }
                )
            }
        }

        try {
            windowManager.addView(composeOverlayView, windowParams)
            isViewAttached = true
        } catch (e: Exception) {
        }
    }

    private fun updateOverlayWindowGeometry(mode: IslandDisplayMode, config: CutoutConfig) {
        if (!isViewAttached || composeOverlayView == null) return
        val density = resources.displayMetrics.density
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val themeStyle = prefs.getString("idle_theme_style", "UCHIHA_EYES_VISOR").orEmpty()
        val isIdleTextEnabled = prefs.getBoolean("idle_text_enabled", false)
        val idleCustomText = prefs.getString("idle_custom_text", "").orEmpty()

        val isVisorTheme = themeStyle == "UCHIHA_EYES_VISOR" ||
                themeStyle == "GOJO_INFINITY_EYES" ||
                themeStyle == "SHADOW_MONARCH_EYES"
        val isSpiritBombCutout = themeStyle == "SPIRIT_BOMB_CUTOUT"

        val (targetW, targetH) = when (mode) {
            IslandDisplayMode.IDLE -> {
                when {
                    isIdleTextEnabled && idleCustomText.isNotBlank() ->
                        Pair((188 * density).roundToInt(), (36 * density).roundToInt())
                    isVisorTheme ->
                        Pair((134 * density).roundToInt(), (42 * density).roundToInt())
                    isSpiritBombCutout ->
                        Pair(
                            ((config.idleCircleSizeDp + 28) * density).roundToInt(),
                            ((config.idleCircleSizeDp + 60) * density).roundToInt()
                        )
                    else ->
                        Pair(
                            (config.idleCircleSizeDp * density).roundToInt(),
                            (config.idleCircleSizeDp * density).roundToInt()
                        )
                }
            }
            IslandDisplayMode.COMPACT_SINGLE -> Pair((218 * density).roundToInt(), (40 * density).roundToInt())
            IslandDisplayMode.COMPACT_SPLIT -> Pair((270 * density).roundToInt(), (40 * density).roundToInt())
            IslandDisplayMode.EXPANDED_CARD,
            IslandDisplayMode.ORIGIN_DRAG_WHEEL,
            IslandDisplayMode.QUICK_TOOLS -> Pair((360 * density).roundToInt(), (216 * density).roundToInt())
        }

        windowParams.width = targetW
        windowParams.height = targetH

        if (isLandscape && mode == IslandDisplayMode.IDLE) {
            // API 29+ safe way to read screen rotation via attached View
            val rotation = try {
                composeOverlayView?.display?.rotation ?: Surface.ROTATION_90
            } catch (e: Exception) {
                Surface.ROTATION_90
            }
            windowParams.gravity = if (rotation == Surface.ROTATION_270) {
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

    private fun handleLiveDragReposition(dx: Float, dy: Float) {
        val current = IslandStateEngine.cutoutConfig.value
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val updated = if (isLandscape) {
            current.copy(
                landscapeCutoutX = (current.landscapeCutoutX + dx.roundToInt()).coerceIn(-300, 500),
                landscapeCutoutY = (current.landscapeCutoutY + dy.roundToInt()).coerceIn(-400, 400)
            )
        } else {
            current.copy(
                offsetX = (current.offsetX + dx.roundToInt()).coerceIn(-400, 400),
                offsetY = (current.offsetY + dy.roundToInt()).coerceIn(-30, 350)
            )
        }
        IslandStateEngine.updateCutoutConfig(updated)
    }

    private fun loadSavedCutoutPrefs() {
        try {
            val current = IslandStateEngine.cutoutConfig.value
            val size = prefs.getInt("circle_size_dp", current.idleCircleSizeDp)
            IslandStateEngine.updateCutoutConfig(
                current.copy(
                    offsetX = prefs.getInt("port_x", current.offsetX),
                    offsetY = prefs.getInt("port_y", current.offsetY),
                    landscapeCutoutX = prefs.getInt("land_x", current.landscapeCutoutX),
                    landscapeCutoutY = prefs.getInt("land_y", current.landscapeCutoutY),
                    baseWidthDp = size,
                    baseHeightDp = size,
                    idleCircleSizeDp = size
                )
            )
        } catch (e: Exception) {
        }
    }

    private fun saveCurrentCutoutPrefs() {
        try {
            val cfg = IslandStateEngine.cutoutConfig.value
            prefs.edit().apply {
                putInt("port_x", cfg.offsetX)
                putInt("port_y", cfg.offsetY)
                putInt("land_x", cfg.landscapeCutoutX)
                putInt("land_y", cfg.landscapeCutoutY)
                putInt("circle_size_dp", cfg.idleCircleSizeDp)
                apply()
            }
        } catch (e: Exception) {
        }
    }

    private fun toggleTorchDirect() {
        try {
            val id = torchCameraId ?: cameraManager.cameraIdList.firstOrNull() ?: return
            val next = !isTorchOn
            cameraManager.setTorchMode(id, next)
            isTorchOn = next
            syncQuickTiles()
        } catch (e: Exception) {
        }
    }

    @Suppress("MissingPermission")
    private fun toggleBluetoothDirect() {
        try {
            val btManager = getSystemService(BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: return
            val next = !adapter.isEnabled
            @Suppress("DEPRECATION")
            val changed = if (next) adapter.enable() else adapter.disable()
            if (changed) {
                isBluetoothOn = next
                syncQuickTiles()
            } else {
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        } catch (e: Exception) {
        }
    }

    private fun toggleAutoRotateDirect() {
        try {
            if (Settings.System.canWrite(this)) {
                val cur = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                val next = if (cur == 1) 0 else 1
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, next)
                syncQuickTiles()
            }
        } catch (e: Exception) {
        }
    }

    private fun cycleRingerModeDirect() {
        try {
            val nextMode = when (audioManager.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            audioManager.ringerMode = nextMode
            syncQuickTiles()
        } catch (e: Exception) {
        }
    }

    private fun adjustMediaVolumeDirect(direction: Int) {
        try {
            val dirFlag = if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dirFlag, 0)
        } catch (e: Exception) {
        }
    }

    private fun syncQuickTiles() {
        val autoRotate = try {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        } catch (e: Exception) {
            false
        }
        IslandStateEngine.updateQuickTileState(
            torch = isTorchOn,
            bluetooth = isBluetoothOn,
            autoRotate = autoRotate
        )
    }

    private fun registerSystemReceivers() {
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(systemBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(systemBroadcastReceiver, filter)
            }
        } catch (e: Exception) {
        }
    }

    private fun launchTargetAppWithText(app: TargetAppInfo, text: String) {
        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage(app.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(sendIntent)
        } catch (e: Exception) {
            try {
                app.launchIntent?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(it)
                }
            } catch (ex: Exception) {
            }
        }
    }

    private fun pasteIntoFocusedNode(text: String) {
        try {
            val root = rootInActiveWindow ?: return
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return
            val clip = ClipData.newPlainText("island_paste", text)
            clipboardManager.setPrimaryClip(clip)
            focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (e: Exception) {
        }
    }

    private fun executePendingIntent(pendingIntent: PendingIntent?) {
        try {
            pendingIntent?.send()
        } catch (e: Exception) {
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateOverlayWindowGeometry(
            IslandStateEngine.displayMode.value,
            IslandStateEngine.cutoutConfig.value
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            try {
                val clip = clipboardManager.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val copied = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty().trim()
                    if (copied.length in 2..300 && copied != lastClipboardText) {
                        lastClipboardText = copied
                        IslandStateEngine.recordClipboard(copied)
                    }
                }
            } catch (e: Exception) {
            }
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(systemBroadcastReceiver)
        } catch (e: Exception) {
        }
        try {
            cameraManager.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {
        }
        if (isViewAttached && composeOverlayView != null) {
            try {
                windowManager.removeView(composeOverlayView)
            } catch (e: Exception) {
            }
        }
        serviceScope.cancel()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}