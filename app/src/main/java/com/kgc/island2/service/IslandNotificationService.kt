package com.kgc.island2.service

import android.app.Notification
import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.Color
import com.kgc.island2.engine.IslandStateEngine
import com.kgc.island2.model.IslandPayload
import kotlinx.coroutines.*

class IslandNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var progressTickerJob: Job? = null

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            activeController?.let { publishMediaState(it) }
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            activeController?.let { publishMediaState(it) }
        }
    }

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindToTopController(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            mediaSessionManager = getSystemService(MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val comp = ComponentName(this, IslandNotificationService::class.java)
            mediaSessionManager?.addOnActiveSessionsChangedListener(sessionListener, comp)
            bindToTopController(mediaSessionManager?.getActiveSessions(comp))
        } catch (e: Exception) {
        }
    }

    private fun bindToTopController(controllers: List<MediaController>?) {
        val top = controllers?.firstOrNull()
        if (top?.sessionToken != activeController?.sessionToken) {
            try {
                activeController?.unregisterCallback(mediaCallback)
            } catch (e: Exception) {
            }
            activeController = top
            try {
                activeController?.registerCallback(mediaCallback)
            } catch (e: Exception) {
            }
        }
        if (top != null) {
            publishMediaState(top)
        } else {
            progressTickerJob?.cancel()
            IslandStateEngine.removePayloadById("media_session")
        }
    }

    private fun publishMediaState(controller: MediaController) {
        val meta = controller.metadata ?: return
        val state = controller.playbackState
        val pbState = state?.state ?: PlaybackState.STATE_NONE

        if (pbState == PlaybackState.STATE_STOPPED || pbState == PlaybackState.STATE_NONE) {
            progressTickerJob?.cancel()
            IslandStateEngine.removePayloadById("media_session")
            return
        }

        val isPlaying = pbState == PlaybackState.STATE_PLAYING
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: "Unknown Track"
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: "Unknown Artist"
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(1L)
        val rawArt = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val scaledArt = rawArt?.let { scaleBitmapSafe(it, 160) }

        val basePos = state?.position ?: 0L
        val lastUpdate = state?.lastPositionUpdateTime ?: 0L
        val currentPos = if (isPlaying && lastUpdate > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - lastUpdate
            (basePos + (elapsed * (state?.playbackSpeed ?: 1f)).toLong()).coerceIn(0L, duration)
        } else {
            basePos.coerceIn(0L, duration)
        }

        val launchIntent = packageManager.getLaunchIntentForPackage(controller.packageName)
        val contentPending = controller.sessionActivity

        IslandStateEngine.submitPayload(
            IslandPayload.MediaActivity(
                id = "media_session",
                packageName = controller.packageName,
                trackTitle = title,
                artist = artist,
                albumArt = scaledArt,
                isPlaying = isPlaying,
                progress = (currentPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                progressMs = currentPos,
                durationMs = duration,
                accentColor = Color(0xFF38BDF8),
                contentIntent = contentPending,
                onPlayPause = {
                    val cur = controller.playbackState?.state
                    if (cur == PlaybackState.STATE_PLAYING) {
                        controller.transportControls.pause()
                    } else {
                        controller.transportControls.play()
                    }
                },
                onSkipNext = { controller.transportControls.skipToNext() },
                onSkipPrevious = { controller.transportControls.skipToPrevious() },
                onSeekTo = { posMs -> controller.transportControls.seekTo(posMs) }
            )
        )

        progressTickerJob?.cancel()
        if (isPlaying) {
            progressTickerJob = serviceScope.launch {
                delay(1000L)
                activeController?.let { publishMediaState(it) }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        val extras = n.extras ?: return

        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val maxProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1)
        val isIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)

        if (maxProgress > 0 && !isIndeterminate) {
            val frac = (progress.toFloat() / maxProgress.toFloat()).coerceIn(0f, 1f)
            val pct = (frac * 100).toInt()
            IslandStateEngine.submitPayload(
                IslandPayload.LiveProgressActivity(
                    id = sbn.key,
                    title = title.ifEmpty { "Ongoing Task" },
                    subtitle = text,
                    etaOrTimerText = "$pct%",
                    progressFraction = frac,
                    contentIntent = n.contentIntent
                )
            )
            return
        }

        var remoteInput: android.app.RemoteInput? = null
        var replyIntent: android.app.PendingIntent? = null
        n.actions?.forEach { action ->
            val inputs = action.remoteInputs
            if (!inputs.isNullOrEmpty() && action.actionIntent != null) {
                remoteInput = inputs.first()
                replyIntent = action.actionIntent
            }
        }

        val isCall = n.category == Notification.CATEGORY_CALL
        if (isCall || remoteInput != null || n.category == Notification.CATEGORY_MESSAGE) {
            IslandStateEngine.submitPayload(
                IslandPayload.CommunicationActivity(
                    id = sbn.key,
                    senderName = title.ifEmpty { "Incoming" },
                    messagePreview = text,
                    isIncomingCall = isCall,
                    callDurationText = if (isCall) "Call" else "Msg",
                    acceptIntent = n.contentIntent,
                    declineIntent = n.deleteIntent,
                    replyActionIntent = replyIntent,
                    remoteInput = remoteInput
                )
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        IslandStateEngine.removePayloadById(key)
    }

    private fun scaleBitmapSafe(src: Bitmap, maxPx: Int): Bitmap {
        return try {
            if (src.width <= maxPx && src.height <= maxPx) src
            else Bitmap.createScaledBitmap(src, maxPx, maxPx, true)
        } catch (e: Exception) {
            src
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        progressTickerJob?.cancel()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
        } catch (e: Exception) {
        }
        serviceScope.cancel()
    }
}