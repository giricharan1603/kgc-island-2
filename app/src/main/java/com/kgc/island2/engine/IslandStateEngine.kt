package com.kgc.island2.engine

import android.content.Context
import androidx.compose.ui.unit.IntOffset
import com.kgc.island2.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

object IslandStateEngine {

    private const val PREFS_NAME = "kgc_island2_prefs"
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _primarySlot = MutableStateFlow<IslandPayload>(IslandPayload.Idle)
    val primarySlot: StateFlow<IslandPayload> = _primarySlot.asStateFlow()

    private val _secondarySlot = MutableStateFlow<IslandPayload?>(null)
    val secondarySlot: StateFlow<IslandPayload?> = _secondarySlot.asStateFlow()

    private val _displayMode = MutableStateFlow(IslandDisplayMode.IDLE)
    val displayMode: StateFlow<IslandDisplayMode> = _displayMode.asStateFlow()

    private val _privacyState = MutableStateFlow(PrivacyIndicatorState())
    val privacyState: StateFlow<PrivacyIndicatorState> = _privacyState.asStateFlow()

    private val _quickTileStates = MutableStateFlow(QuickTileStates())
    val quickTileStates: StateFlow<QuickTileStates> = _quickTileStates.asStateFlow()

    private val _cutoutConfig = MutableStateFlow(CutoutConfig())
    val cutoutConfig: StateFlow<CutoutConfig> = _cutoutConfig.asStateFlow()

    private val _burnInOffset = MutableStateFlow(IntOffset(0, 0))
    val burnInOffset: StateFlow<IntOffset> = _burnInOffset.asStateFlow()

    private val _stashItems = MutableStateFlow<List<StashItem>>(emptyList())
    val stashItems: StateFlow<List<StashItem>> = _stashItems.asStateFlow()

    private val _clipboardHistory = MutableStateFlow<List<String>>(emptyList())
    val clipboardHistory: StateFlow<List<String>> = _clipboardHistory.asStateFlow()

    private val _dragTargetApps = MutableStateFlow<List<TargetAppInfo>>(emptyList())
    val dragTargetApps: StateFlow<List<TargetAppInfo>> = _dragTargetApps.asStateFlow()

    private val _pinnedShortcutPackages = MutableStateFlow<Set<String>>(emptySet())
    val pinnedShortcutPackages: StateFlow<Set<String>> = _pinnedShortcutPackages.asStateFlow()

    private val _pinnedShortcuts = MutableStateFlow<List<PinnedAppShortcut>>(emptyList())
    val pinnedShortcuts: StateFlow<List<PinnedAppShortcut>> = _pinnedShortcuts.asStateFlow()

    private val _isScreenInteractive = MutableStateFlow(true)
    val isScreenInteractive: StateFlow<Boolean> = _isScreenInteractive.asStateFlow()

    private val ongoingTasks = ConcurrentHashMap<String, IslandPayload>()
    private val notificationBurstTracker = ConcurrentHashMap<String, MutableList<Long>>()
    private var autoDismissJob: Job? = null
    private var burnInJob: Job? = null

    private var isUserMinimized = false
    private var isStealthHidden = false

    init {
        startBurnInProtectionLoop()
    }

    fun isFocusGroveRunning(): Boolean {
        return ongoingTasks.values.any { it is IslandPayload.FocusGroveActivity }
    }

    fun submitPayload(payload: IslandPayload) {
        if (!_cutoutConfig.value.isMasterEnabled) return

        engineScope.launch {
            // Focus Grove DND Shield: suppress non-call social popups while Focus Grove is running
            if (_cutoutConfig.value.focusGroveDndShield &&
                isFocusGroveRunning() &&
                payload is IslandPayload.CommunicationActivity &&
                !payload.isOngoingCall
            ) {
                return@launch
            }

            when (payload) {
                is IslandPayload.SystemAlert -> {
                    if (payload.isOngoing) {
                        ongoingTasks[payload.id] = payload
                        recalculateSlots()
                    } else {
                        isStealthHidden = false
                        val previousPrimary = _primarySlot.value
                        _primarySlot.value = payload
                        _displayMode.value = IslandDisplayMode.COMPACT_SINGLE

                        autoDismissJob?.cancel()
                        autoDismissJob = launch {
                            delay(payload.autoDismissMs)
                            restoreOngoingState(previousPrimary)
                        }
                    }
                }

                is IslandPayload.OriginAiSuggestion,
                is IslandPayload.OriginCopyDragAction -> {
                    isStealthHidden = false
                    val previousPrimary = _primarySlot.value
                    _primarySlot.value = payload
                    _displayMode.value = IslandDisplayMode.COMPACT_SINGLE

                    autoDismissJob?.cancel()
                    autoDismissJob = launch {
                        delay(5500L)
                        restoreOngoingState(previousPrimary)
                    }
                }

                is IslandPayload.CommunicationActivity -> {
                    isUserMinimized = false
                    isStealthHidden = false
                    if (payload.isOngoingCall) {
                        ongoingTasks[payload.id] = payload
                        recalculateSlots()
                    } else {
                        val cooledPayload = applyNotificationCooldown(payload)
                        _primarySlot.value = cooledPayload
                        _displayMode.value = IslandDisplayMode.COMPACT_SINGLE
                        autoDismissJob?.cancel()
                        autoDismissJob = launch {
                            delay(4200L)
                            recalculateSlots()
                        }
                    }
                }

                is IslandPayload.FocusGroveActivity,
                is IslandPayload.MediaActivity,
                is IslandPayload.LiveProgressActivity -> {
                    val isNewTask = !ongoingTasks.containsKey(payload.id)
                    if (isNewTask) {
                        isUserMinimized = false
                        isStealthHidden = false
                    }
                    ongoingTasks[payload.id] = payload
                    recalculateSlots()
                }

                IslandPayload.Idle -> {
                    recalculateSlots()
                }
            }
        }
    }

    fun removePayload(id: String) {
        ongoingTasks.remove(id)
        if (ongoingTasks.isEmpty()) {
            isUserMinimized = false
        }
        recalculateSlots()
    }

    fun removePayloadById(id: String) = removePayload(id)

    private fun restoreOngoingState(fallback: IslandPayload) {
        if (ongoingTasks.isNotEmpty()) {
            recalculateSlots()
        } else if (fallback !is IslandPayload.SystemAlert &&
            fallback !is IslandPayload.OriginAiSuggestion &&
            fallback !is IslandPayload.OriginCopyDragAction &&
            fallback !is IslandPayload.Idle
        ) {
            _primarySlot.value = fallback
            _displayMode.value = if (isStealthHidden) IslandDisplayMode.HIDDEN else IslandDisplayMode.COMPACT_SINGLE
        } else {
            _primarySlot.value = IslandPayload.Idle
            _displayMode.value = if (isStealthHidden) IslandDisplayMode.HIDDEN else IslandDisplayMode.IDLE
        }
    }

    private fun recalculateSlots() {
        if (!_cutoutConfig.value.isMasterEnabled) {
            _displayMode.value = IslandDisplayMode.HIDDEN
            return
        }
        if (isStealthHidden) {
            _displayMode.value = IslandDisplayMode.HIDDEN
            return
        }

        val sorted = ongoingTasks.values.sortedWith(
            compareBy<IslandPayload> { it.priority.level }.thenByDescending { it.timestamp }
        )
        when {
            sorted.isEmpty() -> {
                _primarySlot.value = IslandPayload.Idle
                _secondarySlot.value = null
                if (_displayMode.value != IslandDisplayMode.QUICK_TOOLS) {
                    _displayMode.value = IslandDisplayMode.IDLE
                }
            }
            sorted.size == 1 -> {
                _primarySlot.value = sorted[0]
                _secondarySlot.value = null
                if (isUserMinimized) {
                    _displayMode.value = IslandDisplayMode.IDLE
                } else if (_displayMode.value != IslandDisplayMode.EXPANDED_CARD &&
                    _displayMode.value != IslandDisplayMode.QUICK_TOOLS
                ) {
                    _displayMode.value = IslandDisplayMode.COMPACT_SINGLE
                }
            }
            else -> {
                _primarySlot.value = sorted[0]
                _secondarySlot.value = sorted[1]
                if (isUserMinimized) {
                    _displayMode.value = IslandDisplayMode.IDLE
                } else if (_displayMode.value != IslandDisplayMode.EXPANDED_CARD &&
                    _displayMode.value != IslandDisplayMode.QUICK_TOOLS
                ) {
                    _displayMode.value = IslandDisplayMode.COMPACT_SPLIT
                }
            }
        }
    }

    fun swapPrimaryAndSecondary() {
        val currentPrimary = _primarySlot.value
        val currentSecondary = _secondarySlot.value
        if (currentSecondary != null && currentPrimary !is IslandPayload.Idle) {
            val now = System.currentTimeMillis()
            val updatedSecondary = when (currentSecondary) {
                is IslandPayload.FocusGroveActivity -> currentSecondary.copy(timestamp = now + 10)
                is IslandPayload.MediaActivity -> currentSecondary.copy(timestamp = now + 10)
                is IslandPayload.LiveProgressActivity -> currentSecondary.copy(timestamp = now + 10)
                is IslandPayload.CommunicationActivity -> currentSecondary.copy(timestamp = now + 10)
                else -> currentSecondary
            }
            ongoingTasks[updatedSecondary.id] = updatedSecondary
            recalculateSlots()
        } else {
            _displayMode.value = IslandDisplayMode.QUICK_TOOLS
        }
    }

    private fun applyNotificationCooldown(incoming: IslandPayload.CommunicationActivity): IslandPayload.CommunicationActivity {
        val now = System.currentTimeMillis()
        val history = notificationBurstTracker.getOrPut(incoming.id) { mutableListOf() }
        history.removeAll { now - it > 10_000L }
        history.add(now)

        return if (history.size >= 3) {
            incoming.copy(
                messageOrStatus = "(${history.size}) ${incoming.messageOrStatus}",
                burstCount = history.size
            )
        } else {
            incoming
        }
    }

    fun onIdleCircleTapped() {
        isStealthHidden = false
        if (isUserMinimized && ongoingTasks.isNotEmpty()) {
            isUserMinimized = false
            recalculateSlots()
        } else {
            _displayMode.value = IslandDisplayMode.QUICK_TOOLS
        }
    }

    fun wakeFromHidden() {
        isStealthHidden = false
        isUserMinimized = false
        recalculateSlots()
    }

    fun hideToStealth() {
        isStealthHidden = true
        _displayMode.value = IslandDisplayMode.HIDDEN
    }

    fun minimizeToIdle() {
        isUserMinimized = true
        _displayMode.value = IslandDisplayMode.IDLE
    }

    fun restoreFromMinimized() {
        isStealthHidden = false
        isUserMinimized = false
        recalculateSlots()
    }

    fun dismissCurrent() {
        handleUpwardSwipeGesture()
    }

    fun openQuickTools() {
        isStealthHidden = false
        _displayMode.value = IslandDisplayMode.QUICK_TOOLS
    }

    fun expandIsland() {
        isStealthHidden = false
        isUserMinimized = false
        if (_primarySlot.value !is IslandPayload.Idle) {
            _displayMode.value = IslandDisplayMode.EXPANDED_CARD
        } else {
            _displayMode.value = IslandDisplayMode.QUICK_TOOLS
        }
    }

    fun collapseIsland() {
        recalculateSlots()
    }

    /**
     * Step-by-step Upward Swipe Gesture:
     * 1. EXPANDED_CARD / QUICK_TOOLS / ORIGIN_DRAG_WHEEL -> Collapses to COMPACT pill or IDLE ring.
     * 2. COMPACT_SINGLE / COMPACT_SPLIT / IDLE -> Completely hides the island (HIDDEN mode).
     */
    fun handleUpwardSwipeGesture() {
        when (_displayMode.value) {
            IslandDisplayMode.EXPANDED_CARD,
            IslandDisplayMode.QUICK_TOOLS,
            IslandDisplayMode.ORIGIN_DRAG_WHEEL -> {
                if (ongoingTasks.isNotEmpty()) {
                    _displayMode.value = if (ongoingTasks.size > 1) {
                        IslandDisplayMode.COMPACT_SPLIT
                    } else {
                        IslandDisplayMode.COMPACT_SINGLE
                    }
                } else {
                    _displayMode.value = IslandDisplayMode.IDLE
                }
            }
            IslandDisplayMode.COMPACT_SINGLE,
            IslandDisplayMode.COMPACT_SPLIT,
            IslandDisplayMode.IDLE -> {
                isStealthHidden = true
                _displayMode.value = IslandDisplayMode.HIDDEN
            }
            IslandDisplayMode.HIDDEN -> {
                wakeFromHidden()
            }
        }
    }

    fun handleDismissSwipe() = handleUpwardSwipeGesture()

    fun setDragWheelActive(active: Boolean, apps: List<TargetAppInfo> = emptyList()) {
        if (active) {
            isStealthHidden = false
            _dragTargetApps.value = apps
            _displayMode.value = IslandDisplayMode.ORIGIN_DRAG_WHEEL
        } else {
            recalculateSlots()
        }
    }

    fun updatePrivacyDots(camera: Boolean? = null, mic: Boolean? = null) {
        _privacyState.update {
            it.copy(
                isCameraActive = camera ?: it.isCameraActive,
                isMicActive = mic ?: it.isMicActive
            )
        }
    }

    fun updateQuickTileState(
        torch: Boolean? = null,
        bluetooth: Boolean? = null,
        autoRotate: Boolean? = null,
        ringerMode: Int? = null,
        batteryPct: Int? = null,
        isCharging: Boolean? = null,
        volumeFraction: Float? = null,
        brightnessFraction: Float? = null
    ) {
        _quickTileStates.update {
            it.copy(
                isTorchOn = torch ?: it.isTorchOn,
                isBluetoothOn = bluetooth ?: it.isBluetoothOn,
                isAutoRotateOn = autoRotate ?: it.isAutoRotateOn,
                ringerMode = ringerMode ?: it.ringerMode,
                batteryPct = batteryPct ?: it.batteryPct,
                isCharging = isCharging ?: it.isCharging,
                volumeFraction = volumeFraction ?: it.volumeFraction,
                brightnessFraction = brightnessFraction ?: it.brightnessFraction
            )
        }
    }

    fun addToStash(item: StashItem) {
        _stashItems.update { (listOf(item) + it).take(10) }
    }

    fun addClipboardEntry(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _clipboardHistory.update { current ->
            (listOf(clean) + current.filterNot { it == clean }).take(8)
        }
    }

    fun recordClipboard(text: String) = addClipboardEntry(text)

    fun updateCutoutConfig(config: CutoutConfig) {
        _cutoutConfig.value = config
        if (!config.isMasterEnabled) {
            _displayMode.value = IslandDisplayMode.HIDDEN
        } else if (_displayMode.value == IslandDisplayMode.HIDDEN && !isStealthHidden) {
            recalculateSlots()
        }
    }

    fun updateDraggedOffsetInMemory(dxPx: Int, dyPx: Int) {
        val cur = _cutoutConfig.value
        if (cur.isLandscape) {
            _cutoutConfig.value = cur.copy(
                landscapeCutoutX = (cur.landscapeCutoutX + dxPx).coerceIn(-600, 600),
                landscapeCutoutY = (cur.landscapeCutoutY + dyPx).coerceIn(-400, 400),
                hasCustomLandscapePos = true
            )
        } else {
            _cutoutConfig.value = cur.copy(
                offsetX = (cur.offsetX + dxPx).coerceIn(-350, 350),
                offsetY = (cur.offsetY + dyPx).coerceIn(-100, 350),
                hasCustomPortraitPos = true
            )
        }
    }

    fun commitCutoutConfigToDisk(context: Context) {
        saveCutoutConfigToPrefs(context, _cutoutConfig.value)
    }

    fun hasCustomLandscapePosition(): Boolean = _cutoutConfig.value.hasCustomLandscapePos
    fun hasCustomPortraitPosition(): Boolean = _cutoutConfig.value.hasCustomPortraitPos

    fun saveCutoutConfigToPrefs(context: Context, config: CutoutConfig) {
        _cutoutConfig.value = config
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putInt("offsetX", config.offsetX)
                .putInt("offsetY", config.offsetY)
                .putInt("baseWidthDp", config.baseWidthDp)
                .putInt("baseHeightDp", config.baseHeightDp)
                .putInt("idleCircleSizeDp", config.idleCircleSizeDp)
                .putInt("landscapeCutoutX", config.landscapeCutoutX)
                .putInt("landscapeCutoutY", config.landscapeCutoutY)
                .putBoolean("hasCustomPortraitPos", config.hasCustomPortraitPos)
                .putBoolean("hasCustomLandscapePos", config.hasCustomLandscapePos)
                .putBoolean("isHoldAndDragEnabled", config.isHoldAndDragEnabled)
                .putLong("chargingDurationMs", config.chargingDurationMs)
                .putString("circleAnimationStyle", config.circleAnimationStyle.name)
                .putString("colorPalette", config.colorPalette.name)
                .putBoolean("idleTickerEnabled", config.idleTickerEnabled)
                .putString("idleTickerText", config.idleTickerText)
                .putBoolean("showLiveLyricsInPill", config.showLiveLyricsInPill)
                .putBoolean("focusGroveDndShield", config.focusGroveDndShield)
                .putBoolean("autoUnhideOnUnlock", config.autoUnhideOnUnlock)
                .putBoolean("isMasterEnabled", config.isMasterEnabled)
                .apply()
        } catch (e: Exception) {
        }
    }

    fun loadPersistedPreferences(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val styleName = prefs.getString("circleAnimationStyle", CircleAnimationStyle.CYBER_SWEEP.name)
                ?: CircleAnimationStyle.CYBER_SWEEP.name
            val style = try {
                CircleAnimationStyle.valueOf(styleName)
            } catch (e: Exception) {
                CircleAnimationStyle.CYBER_SWEEP
            }

            val paletteName = prefs.getString("colorPalette", IslandColorPalette.CYBER_CYAN.name)
                ?: IslandColorPalette.CYBER_CYAN.name
            val palette = try {
                IslandColorPalette.valueOf(paletteName)
            } catch (e: Exception) {
                IslandColorPalette.CYBER_CYAN
            }

            val sizeDp = prefs.getInt("idleCircleSizeDp", 30)
            _cutoutConfig.value = _cutoutConfig.value.copy(
                offsetX = prefs.getInt("offsetX", 0),
                offsetY = prefs.getInt("offsetY", 10),
                baseWidthDp = prefs.getInt("baseWidthDp", sizeDp),
                baseHeightDp = prefs.getInt("baseHeightDp", sizeDp),
                idleCircleSizeDp = sizeDp,
                landscapeCutoutX = prefs.getInt("landscapeCutoutX", 14),
                landscapeCutoutY = prefs.getInt("landscapeCutoutY", 0),
                hasCustomPortraitPos = prefs.getBoolean("hasCustomPortraitPos", false),
                hasCustomLandscapePos = prefs.getBoolean("hasCustomLandscapePos", false),
                isHoldAndDragEnabled = prefs.getBoolean("isHoldAndDragEnabled", true),
                chargingDurationMs = prefs.getLong("chargingDurationMs", 6500L),
                circleAnimationStyle = style,
                colorPalette = palette,
                idleTickerEnabled = prefs.getBoolean("idleTickerEnabled", false),
                idleTickerText = prefs.getString("idleTickerText", "KGC ISLAND • READY") ?: "KGC ISLAND • READY",
                showLiveLyricsInPill = prefs.getBoolean("showLiveLyricsInPill", true),
                focusGroveDndShield = prefs.getBoolean("focusGroveDndShield", false),
                autoUnhideOnUnlock = prefs.getBoolean("autoUnhideOnUnlock", true),
                isMasterEnabled = prefs.getBoolean("isMasterEnabled", true)
            )

            val savedPkgs = prefs.getStringSet("pinned_packages", emptySet()) ?: emptySet()
            _pinnedShortcutPackages.value = savedPkgs
            updatePinnedShortcutsList(context)
        } catch (e: Exception) {
        }
    }

    fun resetOffsetsToHardwareCutout(context: Context) {
        val updated = _cutoutConfig.value.copy(
            offsetX = 0,
            offsetY = 10,
            landscapeCutoutX = 14,
            landscapeCutoutY = 0,
            hasCustomPortraitPos = false,
            hasCustomLandscapePos = false
        )
        saveCutoutConfigToPrefs(context, updated)
    }

    fun togglePinnedPackage(context: Context, packageName: String) {
        val current = _pinnedShortcutPackages.value.toMutableSet()
        if (current.contains(packageName)) {
            current.remove(packageName)
        } else if (current.size < 8) {
            current.add(packageName)
        }
        _pinnedShortcutPackages.value = current
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putStringSet("pinned_packages", current).apply()
        } catch (e: Exception) {
        }
        updatePinnedShortcutsList(context)
    }

    fun updatePinnedShortcutsList(context: Context) {
        engineScope.launch(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val list = _pinnedShortcutPackages.value.mapNotNull { pkg ->
                    try {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        val label = pm.getApplicationLabel(appInfo).toString()
                        val icon = pm.getApplicationIcon(appInfo)
                        val launch = pm.getLaunchIntentForPackage(pkg)
                        PinnedAppShortcut(label = label, packageName = pkg, icon = icon, launchIntent = launch)
                    } catch (e: Exception) {
                        null
                    }
                }
                _pinnedShortcuts.value = list
            } catch (e: Exception) {
            }
        }
    }

    fun onScreenPowerStateChanged(isInteractive: Boolean) {
        _isScreenInteractive.value = isInteractive
        if (!isInteractive) {
            burnInJob?.cancel()
        } else {
            if (_cutoutConfig.value.autoUnhideOnUnlock && isStealthHidden) {
                wakeFromHidden()
            }
            startBurnInProtectionLoop()
        }
    }

    private fun startBurnInProtectionLoop() {
        burnInJob?.cancel()
        burnInJob = engineScope.launch {
            var step = 0.0
            while (isActive) {
                delay(180_000L)
                step += 0.8
                val dx = (cos(step) * 2).toInt()
                val dy = (sin(step) * 2).toInt()
                _burnInOffset.value = IntOffset(dx, dy)
            }
        }
    }
}