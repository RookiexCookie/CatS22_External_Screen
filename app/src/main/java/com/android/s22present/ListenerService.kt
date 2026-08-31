package com.android.s22present

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.Display

class ListenerService : Service(), DisplayManager.DisplayListener {

    private var activePresentation: PresentationHandler? = null
    private lateinit var displayManager: DisplayManager

    override fun onCreate() {
        super.onCreate()
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(this, null)
        Log.i("S22PresListServ", "ListenerService created and display listener registered")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i("S22PresListServ", "onStartCommand called")
        loadPreferences()
        updatePresentation()
        return START_STICKY
    }

    private fun loadPreferences() {
        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        Globals.style = sharedPrefs.getString("style", "0") ?: "0"
        Globals.font = sharedPrefs.getString("font", "0") ?: "0"
        Globals.titleFontScale = sharedPrefs.getFloat("title_font_scale", 1.0f)
        Globals.subFontScale = sharedPrefs.getFloat("sub_font_scale", 1.0f)
        Globals.lineSpacing = sharedPrefs.getFloat("line_spacing_scale", sharedPrefs.getFloat("line_spacing", 4.0f))
        Globals.marqueeInfinite = sharedPrefs.getBoolean("is_scrolling", sharedPrefs.getBoolean("marquee_infinite", true))
        Globals.customGifPath = sharedPrefs.getString("custom_gif_path", "") ?: ""
        Globals.showNotifications = sharedPrefs.getBoolean("show_notifications", true)
        Globals.mainOffsetX = sharedPrefs.getFloat("main_offset_x", 0.0f)
        Globals.mainOffsetY = sharedPrefs.getFloat("main_offset_y", 0.0f)
        Globals.subOffsetX = sharedPrefs.getFloat("sub_offset_x", 0.0f)
        Globals.subOffsetY = sharedPrefs.getFloat("sub_offset_y", 0.0f)
        Globals.musicShowAlbumArt = sharedPrefs.getBoolean("music_show_album_art", true)
        Globals.musicPaletteColors = sharedPrefs.getBoolean("music_palette_colors", true)
        Globals.musicShowArtist = sharedPrefs.getBoolean("music_show_artist", true)
        Globals.musicMarqueeInfinite = sharedPrefs.getBoolean("music_marquee_infinite", true)

        // Alerts Preferences
        Globals.alertIgnoreOngoing = sharedPrefs.getBoolean("alert_ignore_ongoing", true)
        Globals.alertTimeoutSec = sharedPrefs.getInt("alert_timeout_sec", 10)
        Globals.alertMarqueeInfinite = sharedPrefs.getBoolean("alert_marquee_infinite", true)
        Globals.blacklistedPackages = sharedPrefs.getStringSet("alert_blacklisted_packages", emptySet()) ?: emptySet()
        Globals.priorityPackages = sharedPrefs.getStringSet("alert_priority_packages", emptySet()) ?: emptySet()
    }

    private fun getSecondaryDisplay(): Display? {
        return displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    @Synchronized
    private fun updatePresentation() {
        val secondaryDisplay = getSecondaryDisplay()
        if (secondaryDisplay != null) {
            if (activePresentation == null || activePresentation?.display?.displayId != secondaryDisplay.displayId) {
                activePresentation?.dismiss()
                try {
                    activePresentation = PresentationHandler(this, secondaryDisplay).apply {
                        show()
                    }
                    Log.i("S22PresListServ", "Presentation attached to secondary display: ${secondaryDisplay.name}")
                } catch (e: Exception) {
                    Log.e("S22PresListServ", "Failed to show presentation", e)
                }
            } else {
                // If already attached, trigger UI refresh
                Globals.notifyStateChanged()
            }
        } else {
            Log.w("S22PresListServ", "No secondary display available")
            activePresentation?.dismiss()
            activePresentation = null
        }
    }

    override fun onDisplayAdded(displayId: Int) {
        Log.i("S22PresListServ", "Display added: $displayId")
        updatePresentation()
    }

    override fun onDisplayRemoved(displayId: Int) {
        Log.i("S22PresListServ", "Display removed: $displayId")
        updatePresentation()
    }

    override fun onDisplayChanged(displayId: Int) {
        Log.i("S22PresListServ", "Display changed: $displayId")
        updatePresentation()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(this)
        activePresentation?.dismiss()
        activePresentation = null
        Log.i("S22PresListServ", "ListenerService destroyed and presentation dismissed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}

@Suppress("DEPRECATION")
class NotificationService : NotificationListenerService() {
    
    private val activeNotifications = mutableMapOf<String, String>()
    private val handler = Handler(Looper.getMainLooper())
    private val dismissRunnable = Runnable {
        Globals.currentNotification = ""
        Globals.notifyStateChanged()
    }
    private val musicPauseRunnable = Runnable {
        Globals.musicPlaying = false
        Globals.musicArtwork = null
        Globals.musicTitle = ""
        Globals.musicArtist = ""
        Globals.notifyStateChanged()
    }

    override fun onCreate() {
        Log.i("S22PresNotifServInit", "Listening for notifications...")
        super.onCreate()
    }

    private fun processMediaPlayback(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification.extras
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        
        val isMedia = template?.contains("MediaStyle") == true || token != null
        var isPlaying = false

        if (token != null) {
            try {
                val controller = MediaController(this, token)
                val state = controller.playbackState
                if (state != null && state.state == PlaybackState.STATE_PLAYING) {
                    isPlaying = true
                    
                    val metadata = controller.metadata
                    Globals.musicTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: extras.getString("android.title") ?: ""
                    Globals.musicArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: extras.getString("android.text") ?: ""
                    Globals.musicArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) 
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                }
            } catch (e: Exception) {
                Log.e("S22PresNotifServ", "Error checking media state", e)
            }
        } else if (isMedia) {
            // Fallback for media players that don't correctly pass the MediaSession token
            isPlaying = true
            Globals.musicTitle = extras.getString("android.title") ?: ""
            Globals.musicArtist = extras.getString("android.text") ?: ""
            Globals.musicArtwork = null
        }

        return isPlaying
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getString("android.title")
        val text = extras.getString("android.text")

        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        val isMedia = template?.contains("MediaStyle") == true || token != null

        // Handle Media
        if (isMedia) {
            val isPlaying = processMediaPlayback(sbn)
            if (isPlaying) {
                // Cancel pending pause timer and switch immediately
                handler.removeCallbacks(musicPauseRunnable)
                Globals.musicPlaying = true
                Globals.notifyStateChanged()
            } else {
                // Keep last played track visible for 5 seconds grace period before reverting to clock
                if (Globals.musicPlaying) {
                    handler.removeCallbacks(musicPauseRunnable)
                    handler.postDelayed(musicPauseRunnable, 5000L)
                }
            }
            return
        }

        // Check if external alerts are enabled
        if (!Globals.showNotifications) {
            return
        }

        // Check Blacklist
        val pkg = sbn.packageName
        if (Globals.blacklistedPackages.contains(pkg)) {
            Log.d("S22PresNotifServ", "Dropped blacklisted notification from $pkg")
            return
        }

        // Check Ongoing / Background Service flag
        if (Globals.alertIgnoreOngoing && (sbn.isOngoing || (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT != 0))) {
            Log.d("S22PresNotifServ", "Dropped ongoing notification from $pkg")
            return
        }

        // Handle Normal Notifications
        if (!title.isNullOrEmpty() || !text.isNullOrEmpty()) {
            val notifText = "${title ?: ""}: ${text ?: ""}"
            activeNotifications[sbn.key] = notifText
            
            // Set current notification
            Globals.currentNotification = notifText
            Globals.notifyStateChanged()

            // Schedule auto-dismissal timeout (no persistent / stuck notifications)
            handler.removeCallbacks(dismissRunnable)
            if (Globals.alertTimeoutSec > 0) {
                handler.postDelayed(dismissRunnable, Globals.alertTimeoutSec * 1000L)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // If the removed notification was the media player, start 5s grace period
        val extras = sbn.notification.extras
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        if (template?.contains("MediaStyle") == true || token != null) {
            if (Globals.musicPlaying) {
                handler.removeCallbacks(musicPauseRunnable)
                handler.postDelayed(musicPauseRunnable, 5000L)
            }
        }

        // Remove from our active notifications queue
        if (activeNotifications.containsKey(sbn.key)) {
            activeNotifications.remove(sbn.key)
            val nextNotif = activeNotifications.values.lastOrNull() ?: ""
            Globals.currentNotification = nextNotif
            Globals.notifyStateChanged()

            handler.removeCallbacks(dismissRunnable)
            if (nextNotif.isNotEmpty() && Globals.alertTimeoutSec > 0) {
                handler.postDelayed(dismissRunnable, Globals.alertTimeoutSec * 1000L)
            }
        }
    }
}
