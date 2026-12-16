package com.ambient.launcher.media

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.ambient.launcher.core.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class NowPlaying(
    val title: String,
    val artist: String,
    val playing: Boolean,
    val artwork: ImageBitmap?,
)

/**
 * What Spotify is playing, read from its media session. Other apps' sessions are ignored.
 *
 * Needs notification access ([NowPlayingListener]); without it [current] stays null. Observes only
 * between [start] and [stop], i.e. while the home screen is in front.
 */
class NowPlayingRepository(private val context: Context, private val scope: CoroutineScope) {
    private val _current = MutableStateFlow<NowPlaying?>(null)
    val current: StateFlow<NowPlaying?> = _current

    private val _access = MutableStateFlow(hasAccess())
    val access: StateFlow<Boolean> = _access

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, NowPlayingListener::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var observing = false
    private var controller: MediaController? = null
    private var artworkKey: String? = null
    private var artwork: ImageBitmap? = null
    private var artworkJob: Job? = null
    private var expiryJob: Job? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { attach(it.orEmpty()) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() {
            detach()
            publish()
        }
    }

    private fun hasAccess(): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, NowPlayingListener::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun start() {
        _access.value = hasAccess()
        if (!_access.value || sessions == null) {
            stop()
            _current.value = null
            return
        }
        try {
            if (!observing) {
                sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
                observing = true
            }
            attach(sessions.getActiveSessions(listener))
        } catch (e: SecurityException) {
            // Access was revoked between the check and the call.
            Log.i(TAG, "Media sessions unavailable: ${e.message}")
            _current.value = null
        }
    }

    fun stop() {
        if (observing) {
            sessions?.removeOnActiveSessionsChangedListener(sessionsChanged)
            observing = false
        }
        detach()
        expiryJob?.cancel()
    }

    private fun attach(active: List<MediaController>) {
        val spotify = active.firstOrNull { it.packageName == SPOTIFY }
        if (spotify?.sessionToken != controller?.sessionToken) {
            detach()
            controller = spotify?.also { it.registerCallback(callback, handler) }
        }
        publish()
    }

    private fun detach() {
        controller?.unregisterCallback(callback)
        controller = null
    }

    private fun publish() {
        expiryJob?.cancel()
        val c = controller
        val metadata = c?.metadata
        val state = c?.playbackState
        val title = metadata?.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
        val pausedFor = state?.lastPositionUpdateTime?.takeIf { it > 0 }?.let { SystemClock.elapsedRealtime() - it }
        val status = state?.state
        val playing = status == PlaybackState.STATE_PLAYING || status == PlaybackState.STATE_BUFFERING
        if (metadata == null || !NowPlayingRules.shows(title, playing, status == PlaybackState.STATE_PAUSED, pausedFor)) {
            _current.value = null
            return
        }
        val artist = metadata.text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
        val key = "$title\n$artist\n${metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()}"
        if (key != artworkKey) {
            artworkKey = key
            artwork = null
            artworkJob?.cancel()
        }
        _current.value = NowPlaying(title, artist, playing, artwork)
        // The cover often arrives in a later metadata update than the title.
        if (artwork == null && artworkJob?.isActive != true) loadArtwork(key, metadata)
        if (!playing) {
            expiryJob = scope.launch {
                delay(NowPlayingRules.PAUSED_TIMEOUT_MS - (pausedFor ?: 0L))
                _current.value = null
            }
        }
    }

    private fun MediaMetadata.text(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { getText(it)?.toString()?.trim()?.ifEmpty { null } }

    private fun loadArtwork(key: String, metadata: MediaMetadata) {
        val bitmap = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val uri = metadata.text(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
        if (bitmap == null && uri == null) return
        artworkJob = scope.launch {
            val image = withContext(Dispatchers.IO) {
                runCatching { (bitmap ?: decode(uri!!))?.let(::thumbnail) }.getOrNull()
            } ?: return@launch
            if (key == artworkKey) {
                artwork = image
                _current.value = _current.value?.copy(artwork = image)
            }
        }
    }

    private fun decode(uri: String): Bitmap? {
        val parsed = android.net.Uri.parse(uri)
        val bytes = when (parsed.scheme?.lowercase()) {
            "http", "https" -> Http.getBytes(uri)
            else -> context.contentResolver.openInputStream(parsed)?.use { it.readBytes() }
        } ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun thumbnail(source: Bitmap): ImageBitmap {
        val longest = maxOf(source.width, source.height)
        val scaled = if (longest <= ARTWORK_PX) source else Bitmap.createScaledBitmap(
            source,
            (source.width * ARTWORK_PX / longest).coerceAtLeast(1),
            (source.height * ARTWORK_PX / longest).coerceAtLeast(1),
            true,
        )
        scaled.prepareToDraw()
        return scaled.asImageBitmap()
    }

    fun playPause() {
        val c = controller ?: return
        if (_current.value?.playing == true) c.transportControls.pause() else c.transportControls.play()
    }

    /** Opens Spotify on its now-playing screen when the session offers one. */
    fun open(activityContext: Context): Boolean {
        val pending: PendingIntent? = controller?.sessionActivity
        if (pending != null) {
            try {
                val options = if (Build.VERSION.SDK_INT >= 34) {
                    @Suppress("DEPRECATION")
                    ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        .toBundle()
                } else {
                    null
                }
                pending.send(activityContext, 0, null, null, null, null, options)
                return true
            } catch (e: PendingIntent.CanceledException) {
                Log.i(TAG, "Session activity gone: ${e.message}")
            }
        }
        val intent = context.packageManager.getLeanbackLaunchIntentForPackage(SPOTIFY) ?: return false
        return runCatching { activityContext.startActivity(intent) }.isSuccess
    }

    companion object {
        const val SPOTIFY = "com.spotify.tv.android"
        private const val ARTWORK_PX = 192
        private const val TAG = "AmbientNowPlaying"
    }
}
