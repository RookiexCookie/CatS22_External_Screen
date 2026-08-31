package com.android.s22present

import android.graphics.Bitmap

// Stores shared runtime state between services and presentation handler.
class Globals {
    companion object {
        var style = "0"
        var clockStyle = "digital" // "digital" or "analog"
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
        
        // Callback to notify PresentationHandler of changes
        @Volatile var onStateChanged: (() -> Unit)? = null

        fun notifyStateChanged() {
            onStateChanged?.invoke()
        }
    }
}