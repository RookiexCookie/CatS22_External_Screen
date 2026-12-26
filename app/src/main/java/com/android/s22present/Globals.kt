package com.android.s22present

import android.graphics.Bitmap

// Stores shared runtime state between services and presentation handler.
class Globals {
    companion object {
        var style = "0"
        var coverMode = "WALLPAPER" // "WALLPAPER" or "MOCHI"
        var activePresetId = "default"
        var activeQgifName = "cat.qgif"
        var mochiTintColor = android.graphics.Color.WHITE
        var mochiShowClock = false
        var mochiClockPosition = "bottom" // "top" or "bottom"
        var mochiSpeed = 1.0f

        var clockStyle = "digital" // "digital" or "analog"
        var clockPosition = "center" // "top", "center", or "bottom"
        var mediaClockOffsetDp = 0f // Separate fine Y-adjust for Media section
        var mochiClockOffsetDp = 0f // Separate fine Y-adjust for Mochi section
        var clockColor = android.graphics.Color.WHITE
        var showBattery = true
        @Volatile var batteryLevel = 100
        @Volatile var isCharging = false
        var font = "0" // "0" Default, "1" Retro, "2" Monospace, "3" Serif, "4" Sans-Light
        var fontScale = 1.0f // Deprecated fallback
        var is24h = false
        var titleFontScale = 1.0f
        var subFontScale = 1.0f
        var lineSpacing = 4.0f
        var marqueeInfinite = true
        var customGifPath = ""
        var wallpaperShuffleEnabled = false
        var downsampleMaxDim = 320 // 0 (Original), 320 (High), 192 (Balanced), 128 (Native 1:1)
        var showNotifications = true
        var mainOffsetX = 0f
        var mainOffsetY = 0f
        var subOffsetX = 0f
        var subOffsetY = 0f

        // Music Mode Customization Settings
        var musicShowAlbumArt = true
        var musicPaletteColors = true
        var musicShowArtist = true
        var musicMarqueeInfinite = true
        var musicCustomTitleColor = android.graphics.Color.WHITE
        var musicCustomArtistColor = android.graphics.Color.parseColor("#B0B0BC")
        var musicTitleOffsetDp = 0f
        var musicArtistOffsetDp = 0f
        var overlayShadowAlpha = 70f // 0..100 vignette / shadow intensity

        // Alerts Customization Settings
        var alertsEnabled = true
        var alertTimeoutSec = 10
        var alertIgnoreOngoing = true
        var alertMarqueeInfinite = true
        var blacklistedPackages: Set<String> = emptySet()
        var priorityPackages: Set<String> = emptySet()

        // Media & Notification State
        @Volatile var musicPlaying = false
        @Volatile var musicTitle = ""
        @Volatile var musicArtist = ""
        @Volatile var musicArtwork: Bitmap? = null
        @Volatile var currentNotification = ""

        // Call State
        @Volatile var isCallActive = false
        @Volatile var callerName = ""
        @Volatile var callSubtitle = "Incoming Call"
        @Volatile var callPackage = ""
        
        // Callbacks to notify listeners of changes
        @Volatile var onStateChanged: (() -> Unit)? = null
        private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

        fun addListener(listener: () -> Unit) {
            listeners.add(listener)
        }

        fun removeListener(listener: () -> Unit) {
            listeners.remove(listener)
        }

        fun notifyStateChanged() {
            onStateChanged?.invoke()
            for (listener in listeners) {
                try {
                    listener.invoke()
                } catch (e: Exception) {
                    // Ignored
                }
            }
        }
    }
}