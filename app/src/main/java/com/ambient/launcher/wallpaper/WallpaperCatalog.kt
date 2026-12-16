package com.ambient.launcher.wallpaper

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

enum class DayPeriod { DAWN, DAY, DUSK, NIGHT }

sealed interface WallpaperSource {
    /** Bundled image (and optional precomputed foreground mask) under assets/wallpapers. */
    data class Asset(val image: String, val mask: String?) : WallpaperSource

    /** User-imported image; its depth mask is generated on device and cached. */
    data class UserFile(val file: File) : WallpaperSource
}

data class WallpaperEntry(
    val id: String,
    val title: String,
    val location: String,
    /** Empty means "suits any time of day". */
    val periods: Set<DayPeriod>,
    val source: WallpaperSource,
    val credit: String = "",
    val license: String = "",
    val licenseUrl: String = "",
    val sourceUrl: String = "",
) {
    val bundled: Boolean get() = source is WallpaperSource.Asset
}

/**
 * Lists bundled wallpapers (assets/wallpapers/catalog.json) and user wallpapers. Users add
 * wallpapers by importing through a document picker when the device has one, or by pushing files
 * over ADB into [importDir] (see scripts/push-wallpaper.ps1).
 */
class WallpaperCatalog(private val context: Context, private val scope: CoroutineScope) {
    private val _entries = MutableStateFlow<List<WallpaperEntry>>(emptyList())
    val entries: StateFlow<List<WallpaperEntry>> = _entries

    /** /sdcard/Android/data/com.ambient.launcher/files/wallpapers (no storage permission needed). */
    val importDir: File? get() = context.getExternalFilesDir("wallpapers")

    /** Parsed once; a second scan at startup waits for the first instead of parsing again. */
    private val bundled by lazy { readBundled() }

    init {
        rescan()
    }

    fun rescan() {
        scope.launch(Dispatchers.IO) {
            _entries.value = bundled + scanImported()
        }
    }

    private fun readBundled(): List<WallpaperEntry> = try {
        val json = context.assets.open("wallpapers/catalog.json").use { it.readBytes().decodeToString() }
        val arr = JSONObject(json).getJSONArray("wallpapers")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val periods = o.optJSONArray("timeOfDay")?.let { p ->
                (0 until p.length()).mapNotNull { idx ->
                    DayPeriod.entries.firstOrNull { it.name.equals(p.optString(idx), ignoreCase = true) }
                }
            }.orEmpty().toSet()
            WallpaperEntry(
                id = o.getString("id"),
                title = o.optString("title"),
                location = o.optString("location"),
                periods = periods,
                source = WallpaperSource.Asset(
                    image = o.getString("image"),
                    mask = if (o.isNull("mask")) null else o.optString("mask").ifEmpty { null },
                ),
                credit = o.optString("credit"),
                license = o.optString("license"),
                licenseUrl = o.optString("licenseUrl"),
                sourceUrl = o.optString("source"),
            )
        }
    } catch (e: Exception) {
        Log.e(TAG, "Bundled wallpaper catalog unreadable", e)
        emptyList()
    }

    private fun scanImported(): List<WallpaperEntry> {
        val dir = importDir ?: return emptyList()
        val files = dir.listFiles { f ->
            f.isFile && f.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp")
        } ?: return emptyList()
        return files.sortedBy { it.lastModified() }.map { f ->
            WallpaperEntry(
                id = USER_PREFIX + f.name,
                title = f.nameWithoutExtension.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() },
                location = "Imported",
                periods = emptySet(),
                source = WallpaperSource.UserFile(f),
            )
        }
    }

    /** Copies a picked image into [importDir]; returns the new entry id. */
    suspend fun import(uri: Uri): String? = withContext(Dispatchers.IO) {
        val dir = importDir ?: return@withContext null
        val type = context.contentResolver.getType(uri).orEmpty()
        val ext = when {
            type.endsWith("png") -> "png"
            type.endsWith("webp") -> "webp"
            else -> "jpg"
        }
        val target = File(dir, "imported-${System.currentTimeMillis()}.$ext")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { input.copyTo(it) }
            } ?: return@withContext null
        } catch (e: Exception) {
            Log.w(TAG, "Import failed", e)
            target.delete()
            return@withContext null
        }
        _entries.value = bundled + scanImported()
        USER_PREFIX + target.name
    }

    companion object {
        const val USER_PREFIX = "user:"
        private const val TAG = "AmbientWallpapers"
    }
}
