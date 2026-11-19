package com.kgc.island2.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

class IslandNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var progressTickerJob: Job? = null

    private val lyricsCache = ConcurrentHashMap<String, List<LyricLine>>()
    private var currentTrackKey: String = ""

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            bindPrimaryMediaController(controllers)
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishMediaState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishMediaState()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            mediaSessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val component = ComponentName(this, IslandNotificationService::class.java)
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            bindPrimaryMediaController(mediaSessionManager?.getActiveSessions(component))
        } catch (e: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        try {
            requestRebind(ComponentName(this, IslandNotificationService::class.java))
        } catch (e: Exception) {
        }
    }

    private fun bindPrimaryMediaController(controllers: List<MediaController>?) {
        val next = controllers?.firstOrNull()
        if (next?.packageName == activeController?.packageName && activeController != null) {
            publishMediaState()
            return
        }
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (e: Exception) {
        }
        activeController = next
        try {
            activeController?.registerCallback(controllerCallback)
        } catch (e: Exception) {
        }
        publishMediaState()
    }

    private fun publishMediaState() {
        val controller = activeController
        if (controller == null) {
            progressTickerJob?.cancel()
            IslandStateEngine.removePayload("media_session")
            return
        }

        val metadata = controller.metadata
        val playbackState = controller.playbackState
        val stateCode = playbackState?.state ?: PlaybackState.STATE_NONE

        if (stateCode == PlaybackState.STATE_STOPPED ||
            stateCode == PlaybackState.STATE_NONE ||
            metadata == null
        ) {
            progressTickerJob?.cancel()
            IslandStateEngine.removePayload("media_session")
            return
        }

        val isPlaying = stateCode == PlaybackState.STATE_PLAYING
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Unknown Track"
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: controller.packageName
        val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(1L)
        val pos = playbackState?.position?.coerceAtLeast(0L) ?: 0L

        val rawArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val smallArt = downscaleBitmap(rawArt, 128)
        val accent = extractAccentColor(smallArt)

        val trackKey = "$title|$artist"
        if (trackKey != currentTrackKey) {
            currentTrackKey = trackKey
            fetchSyncedLyricsAsync(title, artist)
        }

        val currentLyric = resolveLyricForTimestamp(trackKey, pos)

        IslandStateEngine.submitPayload(
            IslandPayload.MediaActivity(
                id = "media_session",
                trackTitle = title,
                artist = artist,
                albumArt = smallArt,
                isPlaying = isPlaying,
                progress = (pos.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                currentPositionMs = pos,
                durationMs = duration,
                currentLyricLine = currentLyric,
                appPackageName = controller.packageName,
                contentIntent = controller.sessionActivity,
                onPlayPause = {
                    val st = controller.playbackState?.state
                    if (st == PlaybackState.STATE_PLAYING) {
                        controller.transportControls.pause()
                    } else {
                        controller.transportControls.play()
                    }
                },
                onNext = { controller.transportControls.skipToNext() },
                onPrevious = { controller.transportControls.skipToPrevious() },
                onSeekTo = { targetMs -> controller.transportControls.seekTo(targetMs) },
                accentColor = accent
            )
        )

        manageProgressTicker(isPlaying)
    }

    private fun manageProgressTicker(isPlaying: Boolean) {
        progressTickerJob?.cancel()
        if (!isPlaying) return
        progressTickerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val mode = IslandStateEngine.displayMode.value
                val showLyrics = IslandStateEngine.cutoutConfig.value.showLiveLyricsInPill
                if (IslandStateEngine.isScreenInteractive.value &&
                    (mode == IslandDisplayMode.EXPANDED_CARD ||
                            (showLyrics && (mode == IslandDisplayMode.COMPACT_SINGLE || mode == IslandDisplayMode.COMPACT_SPLIT)))
                ) {
                    publishMediaState()
                }
            }
        }
    }

    private fun fetchSyncedLyricsAsync(title: String, artist: String) {
        val key = "$title|$artist"
        if (lyricsCache.containsKey(key)) return

        serviceScope.launch(Dispatchers.IO) {
            try {
                val qTitle = URLEncoder.encode(title, "UTF-8")
                val qArtist = URLEncoder.encode(artist, "UTF-8")
                val url = URL("https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3500
                    readTimeout = 3500
                    setRequestProperty("User-Agent", "KgcIsland2/2.0")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val synced = json.optString("syncedLyrics", "")
                    if (synced.isNotBlank()) {
                        val parsed = parseLrcContent(synced)
                        if (parsed.isNotEmpty()) {
                            lyricsCache[key] = parsed
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun parseLrcContent(lrc: String): List<LyricLine> {
        val regex = Regex("""\[(\d{2}):(\d{2})\.(\d{2,3})](.*)""")
        val lines = mutableListOf<LyricLine>()
        lrc.lineSequence().forEach { line ->
            val match = regex.find(line.trim())
            if (match != null) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val msRaw = match.groupValues[3]
                val ms = if (msRaw.length == 2) (msRaw.toLongOrNull() ?: 0L) * 10 else (msRaw.toLongOrNull() ?: 0L)
                val text = match.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    lines.add(LyricLine(timeMs = (min * 60_000L) + (sec * 1000L) + ms, text = text))
                }
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun resolveLyricForTimestamp(key: String, positionMs: Long): String? {
        val list = lyricsCache[key] ?: return null
        return list.lastOrNull { it.timeMs <= positionMs + 350L }?.text
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notif = sbn.notification ?: return
        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        // Zero-Config Focus Grove Notification Bridge
        if (pkg.contains("focusgrove", ignoreCase = true) ||
            title.contains("Focus Grove", ignoreCase = true)
        ) {
            val prog = extras.getInt(Notification.EXTRA_PROGRESS, 0)
            val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 100).coerceAtLeast(1)
            val fraction = if (max > 0) (prog.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0.5f
            val timeRegex = Regex("""\b\d{1,2}:\d{2}\b""")
            val timeMatch = timeRegex.find(text)?.value ?: timeRegex.find(title)?.value ?: text.take(8)

            IslandStateEngine.submitPayload(
                IslandPayload.FocusGroveActivity(
                    id = "focus_grove_session",
                    sessionTitle = title.ifBlank { "Focus Grove" },
                    treeSpecies = "Focus Tree",
                    remainingTimeText = timeMatch.ifBlank { "Active" },
                    progressFraction = fraction,
                    appPackageName = pkg,
                    contentIntent = notif.contentIntent
                )
            )
            return
        }

        // Ongoing progress notifications (Timers, Delivery, Ride-sharing)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1)
        if (progress >= 0 && progressMax > 0) {
            IslandStateEngine.submitPayload(
                IslandPayload.LiveProgressActivity(
                    id = "progress_${sbn.key}",
                    title = title,
                    subtitle = text,
                    etaOrTimerText = "${((progress.toFloat() / progressMax) * 100).toInt()}%",
                    progressFraction = (progress.toFloat() / progressMax).coerceIn(0f, 1f),
                    contentIntent = notif.contentIntent
                )
            )
            return
        }

        // Calls and Messaging notifications
        val category = notif.category
        if (category == Notification.CATEGORY_CALL ||
            category == Notification.CATEGORY_MESSAGE ||
            pkg.contains("whatsapp") ||
            pkg.contains("telegram") ||
            pkg.contains("messaging")
        ) {
            var replyIntent = notif.contentIntent
            var resultKey: String? = null
            notif.actions?.forEach { action ->
                val remoteInputs = action.remoteInputs
                if (!remoteInputs.isNullOrEmpty()) {
                    replyIntent = action.actionIntent
                    resultKey = remoteInputs.first().resultKey
                }
            }

            IslandStateEngine.submitPayload(
                IslandPayload.CommunicationActivity(
                    id = "comm_${sbn.key}",
                    senderOrCaller = title,
                    messageOrStatus = text,
                    isOngoingCall = category == Notification.CATEGORY_CALL && sbn.isOngoing,
                    contentIntent = notif.contentIntent,
                    replyActionIntent = replyIntent,
                    remoteInputResultKey = resultKey
                )
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName.orEmpty()
        if (pkg.contains("focusgrove", ignoreCase = true)) {
            IslandStateEngine.removePayload("focus_grove_session")
        }
        IslandStateEngine.removePayload("progress_${sbn.key}")
        IslandStateEngine.removePayload("comm_${sbn.key}")
    }

    private fun downscaleBitmap(src: Bitmap?, maxDim: Int): Bitmap? {
        if (src == null) return null
        return try {
            Bitmap.createScaledBitmap(src, maxDim, maxDim, true)
        } catch (e: Exception) {
            src
        }
    }

    private fun extractAccentColor(bitmap: Bitmap?): Color {
        if (bitmap == null) return Color(0xFF38BDF8)
        return try {
            val palette = Palette.from(bitmap).generate()
            val rgb = palette.getVibrantColor(palette.getLightVibrantColor(0xFF38BDF8.toInt()))
            Color(rgb)
        } catch (e: Exception) {
            Color(0xFF38BDF8)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        progressTickerJob?.cancel()
        serviceScope.cancel()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (e: Exception) {
        }
    }

}