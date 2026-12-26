package com.android.s22present.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import com.android.s22present.Globals
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class WallpaperPreset(
    val id: String,
    val name: String,
    val filePath: String,
    val isDefault: Boolean = false
)

object PresetStore {

    const val PREFS_NAME = "s22present_prefs"
    const val DEFAULT_PRESET_ID = "default"
    const val MODE_WALLPAPER = "WALLPAPER"
    const val MODE_MOCHI = "MOCHI"

    const val KEY_COVER_MODE = "cover_mode"
    const val KEY_ACTIVE_PRESET_ID = "active_preset_id"
    const val KEY_ACTIVE_QGIF = "active_qgif_name"
    const val KEY_CLOCK_POSITION = "clock_position" // "top", "center", "bottom"
    const val KEY_MEDIA_CLOCK_OFFSET = "media_clock_offset_dp"
    const val KEY_MOCHI_CLOCK_OFFSET = "mochi_clock_offset_dp"
    const val KEY_CLOCK_COLOR = "clock_color"
    const val KEY_SHOW_BATTERY = "show_battery"
    const val KEY_MOCHI_TINT = "mochi_tint_color"
    const val KEY_MOCHI_SHOW_CLOCK = "mochi_show_clock"
    const val KEY_MOCHI_CLOCK_POSITION = "mochi_clock_position" // "top" or "bottom"
    const val KEY_MOCHI_SPEED = "mochi_speed"
    const val KEY_MUSIC_CUSTOM_TITLE_COLOR = "music_custom_title_color"
    const val KEY_MUSIC_CUSTOM_ARTIST_COLOR = "music_custom_artist_color"
    const val KEY_MUSIC_TITLE_OFFSET = "music_title_offset_dp"
    const val KEY_MUSIC_ARTIST_OFFSET = "music_artist_offset_dp"
    const val KEY_OVERLAY_SHADOW_ALPHA = "overlay_shadow_alpha"
    const val KEY_PRESETS_JSON = "wallpaper_presets_json"

    val MOCHI_TINT_SWATCHES = intArrayOf(
        Color.parseColor("#FFFFFF"), // Crisp White
        Color.parseColor("#B8C4FF"), // Soft Ice
        Color.parseColor("#80D8FF"), // Ice Cyan
        Color.parseColor("#D0BCFF"), // Lavender
        Color.parseColor("#69F0AE"), // Mint Green
        Color.parseColor("#FF80AB")  // Soft Pink
    )

    val MUSIC_COLOR_SWATCHES = intArrayOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#B8C4FF"),
        Color.parseColor("#80D8FF"),
        Color.parseColor("#D0BCFF"),
        Color.parseColor("#69F0AE"),
        Color.parseColor("#FF8A80")
    )

    private fun presetsDir(context: Context): File {
        return File(context.filesDir, "presets").apply {
            if (!exists()) mkdirs()
        }
    }

    /**
     * Loads presets from SharedPreferences, migrating any legacy custom_wallpaper.gif
     * into the preset list automatically.
     */
    fun loadPresets(context: Context): List<WallpaperPreset> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val result = mutableListOf<WallpaperPreset>()
        result.add(
            WallpaperPreset(
                id = DEFAULT_PRESET_ID,
                name = "Classic Razr",
                filePath = "",
                isDefault = true
            )
        )

        val jsonStr = prefs.getString(KEY_PRESETS_JSON, null)
        if (!jsonStr.isNullOrBlank()) {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id")
                    val name = obj.optString("name", "Preset")
                    val path = obj.optString("filePath", "")
                    if (id.isNotEmpty() && id != DEFAULT_PRESET_ID && path.isNotEmpty() && File(path).exists()) {
                        result.add(WallpaperPreset(id = id, name = name, filePath = path, isDefault = false))
                    }
                }
            } catch (_: Exception) {
                // Corrupt JSON falls back cleanly to default + legacy migration
            }
        } else {
            // Migrate legacy single custom wallpaper if it exists
            val legacyPath = prefs.getString("custom_gif_path", "") ?: ""
            if (legacyPath.isNotEmpty() && File(legacyPath).exists()) {
                val migrated = WallpaperPreset(
                    id = "legacy_custom",
                    name = "Custom 1",
                    filePath = legacyPath,
                    isDefault = false
                )
                result.add(migrated)
                savePresetsList(context, result)
                prefs.edit().putString(KEY_ACTIVE_PRESET_ID, migrated.id).apply()
            }
        }

        return result
    }

    private fun savePresetsList(context: Context, presets: List<WallpaperPreset>) {
        val arr = JSONArray()
        for (p in presets) {
            if (p.isDefault) continue
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("filePath", p.filePath)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESETS_JSON, arr.toString())
            .apply()
    }

    /**
     * Copies a user-selected image/PNG/GIF URI into internal cached storage and registers it as a preset.
     */
    fun addPresetFromUri(context: Context, uri: Uri): WallpaperPreset? {
        return try {
            val mime = context.contentResolver.getType(uri)
            val rawExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?.takeIf { it.isNotBlank() }
                ?: "gif"
            val isGif = rawExt.equals("gif", ignoreCase = true)
            val id = UUID.randomUUID().toString()
            val outFile: File
            val label: String

            if (isGif) {
                outFile = File(presetsDir(context), "preset_$id.gif")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: return null
                val existingCount = loadPresets(context).count { !it.isDefault } + 1
                label = "GIF $existingCount"
            } else {
                // Compress static photo imports to 256x256 WebP (~15-25 KB instead of multi-MB photos)
                outFile = File(presetsDir(context), "preset_$id.webp")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 512 || bounds.outHeight / sample > 512) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                } ?: return null
                val maxDim = 256
                val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                    val scale = Math.min(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    ).also { if (it != decoded) decoded.recycle() }
                } else {
                    decoded
                }
                FileOutputStream(outFile).use { output ->
                    val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                    scaled.compress(fmt, 85, output)
                }
                scaled.recycle()
                val existingCount = loadPresets(context).count { !it.isDefault } + 1
                label = "Image $existingCount"
            }

            val existing = loadPresets(context).toMutableList()
            val preset = WallpaperPreset(
                id = id,
                name = label,
                filePath = outFile.absolutePath,
                isDefault = false
            )
            existing.add(preset)
            savePresetsList(context, existing)
            preset
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Deletes a user-added wallpaper preset. Never deletes the built-in default preset.
     */
    fun deletePreset(context: Context, presetId: String): Boolean {
        if (presetId == DEFAULT_PRESET_ID) return false
        val existing = loadPresets(context).toMutableList()
        val target = existing.find { it.id == presetId } ?: return false
        if (target.isDefault) return false

        existing.remove(target)
        savePresetsList(context, existing)

        try {
            val file = File(target.filePath)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Ignored
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_ACTIVE_PRESET_ID, DEFAULT_PRESET_ID) == presetId) {
            selectWallpaperPreset(context, existing.first())
        }
        return true
    }

    fun selectWallpaperPreset(context: Context, preset: WallpaperPreset) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_COVER_MODE, MODE_WALLPAPER)
            .putString(KEY_ACTIVE_PRESET_ID, preset.id)
            .putString("custom_gif_path", preset.filePath)
            .apply()

        Globals.coverMode = MODE_WALLPAPER
        Globals.activePresetId = preset.id
        Globals.customGifPath = preset.filePath
        Globals.notifyStateChanged()
    }

    fun selectClockPosition(context: Context, position: String) {
        val safe = if (position in listOf("top", "center", "bottom")) position else "center"
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLOCK_POSITION, safe)
            .apply()
        Globals.clockPosition = safe
        Globals.notifyStateChanged()
    }

    fun selectMochiQgif(context: Context, qgifFileName: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_COVER_MODE, MODE_MOCHI)
            .putString(KEY_ACTIVE_QGIF, qgifFileName)
            .apply()

        Globals.coverMode = MODE_MOCHI
        Globals.activeQgifName = qgifFileName
        Globals.notifyStateChanged()
    }

    fun syncToGlobals(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        Globals.coverMode = prefs.getString(KEY_COVER_MODE, MODE_WALLPAPER) ?: MODE_WALLPAPER
        Globals.activePresetId = prefs.getString(KEY_ACTIVE_PRESET_ID, DEFAULT_PRESET_ID) ?: DEFAULT_PRESET_ID
        Globals.activeQgifName = prefs.getString(KEY_ACTIVE_QGIF, "cat.qgif") ?: "cat.qgif"
        val rawPos = prefs.getString(KEY_CLOCK_POSITION, "center") ?: "center"
        Globals.clockPosition = if (rawPos in listOf("top", "center", "bottom")) rawPos else "center"
        Globals.mediaClockOffsetDp = prefs.getFloat(KEY_MEDIA_CLOCK_OFFSET, 0f).coerceIn(-24f, 24f)
        Globals.mochiClockOffsetDp = prefs.getFloat(KEY_MOCHI_CLOCK_OFFSET, 0f).coerceIn(-24f, 24f)
        Globals.clockColor = prefs.getInt(KEY_CLOCK_COLOR, Color.WHITE)
        Globals.showBattery = prefs.getBoolean(KEY_SHOW_BATTERY, true)
        Globals.mochiTintColor = prefs.getInt(KEY_MOCHI_TINT, Color.WHITE)
        Globals.mochiShowClock = prefs.getBoolean(KEY_MOCHI_SHOW_CLOCK, false)
        Globals.mochiClockPosition = prefs.getString(KEY_MOCHI_CLOCK_POSITION, "bottom") ?: "bottom"
        Globals.mochiSpeed = prefs.getFloat(KEY_MOCHI_SPEED, 1.0f)

        Globals.musicShowAlbumArt = prefs.getBoolean("music_show_album_art", true)
        Globals.musicPaletteColors = prefs.getBoolean("music_palette_colors", true)
        Globals.musicShowArtist = prefs.getBoolean("music_show_artist", true)
        Globals.musicMarqueeInfinite = prefs.getBoolean("music_marquee_infinite", true)
        Globals.musicCustomTitleColor = prefs.getInt(KEY_MUSIC_CUSTOM_TITLE_COLOR, Color.WHITE)
        Globals.musicCustomArtistColor = prefs.getInt(KEY_MUSIC_CUSTOM_ARTIST_COLOR, Color.parseColor("#B0B0BC"))
        Globals.musicTitleOffsetDp = prefs.getFloat(KEY_MUSIC_TITLE_OFFSET, 0f).coerceIn(-24f, 24f)
        Globals.musicArtistOffsetDp = prefs.getFloat(KEY_MUSIC_ARTIST_OFFSET, 0f).coerceIn(-24f, 24f)
        Globals.overlayShadowAlpha = prefs.getFloat(KEY_OVERLAY_SHADOW_ALPHA, 70f).coerceIn(0f, 100f)

        Globals.font = prefs.getString("font", "0") ?: "0"
        Globals.is24h = prefs.getBoolean("is_24h", false)
        Globals.titleFontScale = prefs.getFloat("title_font_scale", 1.0f)
        Globals.subFontScale = prefs.getFloat("sub_font_scale", 1.0f)
        Globals.lineSpacing = prefs.getFloat("line_spacing_scale", prefs.getFloat("line_spacing", 4.0f))
        Globals.marqueeInfinite = prefs.getBoolean("is_scrolling", true)
        Globals.downsampleMaxDim = prefs.getInt("downsample_dim", 320)
        Globals.mainOffsetX = prefs.getFloat("main_offset_x", 0.0f)
        Globals.mainOffsetY = prefs.getFloat("main_offset_y", 0.0f)
        Globals.subOffsetX = prefs.getFloat("sub_offset_x", 0.0f)
        Globals.subOffsetY = prefs.getFloat("sub_offset_y", 0.0f)

        val showAlerts = prefs.getBoolean("show_notifications", true)
        Globals.showNotifications = showAlerts
        Globals.alertsEnabled = showAlerts
        Globals.alertIgnoreOngoing = prefs.getBoolean("alert_ignore_ongoing", true)
        Globals.alertTimeoutSec = prefs.getInt("alert_timeout_sec", 10)
        Globals.alertMarqueeInfinite = prefs.getBoolean("alert_marquee_infinite", true)
        Globals.blacklistedPackages = prefs.getStringSet("alert_blacklisted_packages", emptySet()) ?: emptySet()
        Globals.priorityPackages = prefs.getStringSet("alert_priority_packages", emptySet()) ?: emptySet()

        // Ensure customGifPath matches the active preset
        val activePreset = loadPresets(context).find { it.id == Globals.activePresetId }
        Globals.customGifPath = activePreset?.filePath ?: (prefs.getString("custom_gif_path", "") ?: "")
    }
}
