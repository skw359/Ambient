package com.ambient.launcher.media

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.tv.TvContract
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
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
data class WatchNextItem(
    val id: Long,
    val packageName: String,
    val title: String,
    /** "S3 E2", "Episode 2", an episode title, or empty. */
    val subtitle: String,
    /** 0..1 when the app reported position and duration. */
    val progress: Float?,
    val imageUri: String?,
    val intentUri: String?,
    val posterUri: String? = null,
    val remainingMs: Long? = null,
    val episodeTitle: String = "",
    val description: String = "",
)

enum class WatchNextAccess {
    /** The TV provider or its permission does not exist on this device. */
    UNSUPPORTED,
    /** READ_TV_LISTINGS has not been granted (Settings > Keep watching, or scripts/grant-permissions). */
    NOT_GRANTED,
    GRANTED,
}

/**
 * Reads Android TV's Watch Next table (TvContract.WatchNextPrograms).
 *
 * What a third-party launcher can actually see (verified against AOSP TvProvider, Android 12):
 *  - Without permissions, a query returns only rows Ambient itself published (none).
 *  - With android.permission.READ_TV_LISTINGS (a runtime "dangerous" permission the user can grant,
 *    or `adb shell pm grant`), rows from every app whose `searchable` column is 1 (the default)
 *    become readable.
 *  - Full access (ACCESS_ALL_EPG_DATA / ACCESS_WATCHED_PROGRAMS) is signature|privileged and is
 *    not available to a sideloaded launcher.
 * Only data that apps chose to publish is shown; nothing is inferred or fabricated.
 */
class WatchNextRepository(private val context: Context, private val scope: CoroutineScope) {
    private val _items = MutableStateFlow<List<WatchNextItem>>(emptyList())
    val items: StateFlow<List<WatchNextItem>> = _items

    /** The TV provider and its permission are part of the firmware, so they are looked up once. */
    private val supported by lazy {
        val pm = context.packageManager
        pm.resolveContentProvider(TvContract.AUTHORITY, 0) != null &&
            runCatching { pm.getPermissionInfo(PERMISSION, 0) }.isSuccess
    }

    private val _access = MutableStateFlow(computeAccess())
    val access: StateFlow<WatchNextAccess> = _access

    private val images = LruCache<String, ImageBitmap>(24)
    private var refreshJob: Job? = null
    private var observing = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(debounceMs = 500)
    }

    private fun computeAccess(): WatchNextAccess {
        if (!supported) return WatchNextAccess.UNSUPPORTED
        return if (context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            WatchNextAccess.GRANTED
        } else {
            WatchNextAccess.NOT_GRANTED
        }
    }

    /** Call while the home screen is visible; stops observing in [stop]. */
    fun start() {
        _access.value = computeAccess()
        if (_access.value == WatchNextAccess.GRANTED && !observing) {
            runCatching {
                context.contentResolver.registerContentObserver(TvContract.WatchNextPrograms.CONTENT_URI, true, observer)
                observing = true
            }
        }
        refresh()
    }

    fun stop() {
        if (observing) {
            context.contentResolver.unregisterContentObserver(observer)
            observing = false
        }
    }

    fun refresh(debounceMs: Long = 0) {
        if (_access.value != WatchNextAccess.GRANTED) {
            _items.value = emptyList()
            return
        }
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            if (debounceMs > 0) delay(debounceMs)
            _items.value = query()
        }
    }

    private fun query(): List<WatchNextItem> {
        val projection = arrayOf(
            TvContract.WatchNextPrograms._ID,
            TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME,
            TvContract.WatchNextPrograms.COLUMN_TITLE,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContract.WatchNextPrograms.COLUMN_THUMBNAIL_URI,
            TvContract.WatchNextPrograms.COLUMN_INTENT_URI,
            TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
            TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_BROWSABLE,
            TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION,
            TvContract.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO,
            TvContract.WatchNextPrograms.COLUMN_THUMBNAIL_ASPECT_RATIO,
        )
        val rows = ArrayList<Pair<Long, WatchNextItem>>()
        try {
            context.contentResolver.query(TvContract.WatchNextPrograms.CONTENT_URI, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val type = c.getInt(11)
                    // Keep "continue" and "next episode" entries; skip watchlist/new.
                    if (type != TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE &&
                        type != TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
                    ) continue
                    if (!c.isNull(13) && c.getInt(13) == 0) continue
                    val title = c.getString(2)?.trim().orEmpty()
                    if (title.isEmpty()) continue
                    val season = c.getString(4)?.trim().orEmpty()
                    val episode = c.getString(5)?.trim().orEmpty()
                    val episodeTitle = c.getString(3)?.trim().orEmpty()
                    val subtitle = when {
                        season.isNotEmpty() && episode.isNotEmpty() -> "S$season E$episode"
                        episode.isNotEmpty() -> "Episode $episode"
                        else -> episodeTitle
                    }
                    val position = if (c.isNull(6)) 0L else c.getLong(6)
                    val duration = if (c.isNull(7)) 0L else c.getLong(7)
                    val progress = if (duration > 0 && position > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null
                    val poster = c.getString(8)?.ifEmpty { null }
                    val thumbnail = c.getString(9)?.ifEmpty { null }
                    rows += c.getLong(12) to WatchNextItem(
                        id = c.getLong(0),
                        packageName = c.getString(1).orEmpty(),
                        title = title,
                        subtitle = subtitle,
                        progress = progress,
                        imageUri = thumbnail ?: poster,
                        intentUri = c.getString(10),
                        posterUri = if (thumbnail != null && isPortrait(c.getInt(16)) && !isPortrait(c.getInt(15))) thumbnail
                        else poster ?: thumbnail,
                        remainingMs = if (progress != null) (duration - position).coerceAtLeast(0L) else null,
                        episodeTitle = episodeTitle.takeIf { it != subtitle }.orEmpty(),
                        description = c.getString(14)?.trim().orEmpty(),
                    )
                }
            }
        } catch (e: Exception) {
            // SecurityException (permission revoked) or provider missing.
            Log.i(TAG, "Watch Next unavailable: ${e.message}")
            return emptyList()
        }
        return rows.sortedByDescending { it.first }.map { it.second }.take(MAX_ITEMS)
    }

    private fun isPortrait(aspectRatio: Int) =
        aspectRatio == TvContract.PreviewPrograms.ASPECT_RATIO_2_3 ||
            aspectRatio == ASPECT_RATIO_MOVIE_POSTER

    /** Resumes playback through the app-provided intent, falling back to opening the app. */
    fun resume(activityContext: Context, item: WatchNextItem): Boolean {
        val intent = item.intentUri?.let { runCatching { Intent.parseUri(it, Intent.URI_INTENT_SCHEME) }.getOrNull() }
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(item.packageName)
            ?: context.packageManager.getLaunchIntentForPackage(item.packageName)
            ?: return false
        return try {
            activityContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Resume failed for ${item.packageName}", e)
            false
        }
    }

    /** Loads artwork sized for the card thumbnail (content://, android.resource:// or https://). */
    suspend fun image(item: WatchNextItem, targetWidth: Int): ImageBitmap? = load(item.imageUri, targetWidth, 0)

    suspend fun poster(item: WatchNextItem, width: Int, height: Int): ImageBitmap? = load(item.posterUri, width, height)

    private suspend fun load(uri: String?, minWidth: Int, minHeight: Int): ImageBitmap? {
        if (uri == null) return null
        val key = "$minWidth x $minHeight $uri"
        images.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val bytes = when (Uri.parse(uri).scheme?.lowercase()) {
                    "http", "https" -> Http.getBytes(uri)
                    else -> context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                } ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= minWidth && bounds.outHeight / (sample * 2) >= minHeight) sample *= 2
                val bmp: Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return@withContext null
                bmp.prepareToDraw()
                bmp.asImageBitmap().also { images.put(key, it) }
            } catch (e: Exception) {
                null
            }
        }
    }

    fun onPermissionResult() {
        _access.value = computeAccess()
        start()
    }

    companion object {
        const val PERMISSION = "android.permission.READ_TV_LISTINGS"
        private const val TAG = "AmbientWatchNext"
        private const val MAX_ITEMS = 20
        private const val ASPECT_RATIO_MOVIE_POSTER = 5
    }
}
