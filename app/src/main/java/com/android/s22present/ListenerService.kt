package com.android.s22present

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Display

class ListenerService : Service(), DisplayManager.DisplayListener {

    private var activePresentation: PresentationHandler? = null
    private lateinit var displayManager: DisplayManager
    private var telephonyManager: TelephonyManager? = null

    private val testCallReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.getStringExtra("action") ?: "start"
            if (action == "stop") {
                Globals.isCallActive = false
                Globals.callerName = ""
                Globals.callSubtitle = ""
                Globals.callPackage = ""
                Globals.notifyStateChanged()
                Log.i("S22PresCall", "Test call stopped via broadcast")
            } else {
                val rawCaller = intent.getStringExtra("caller") ?: "+919142081459"
                val resolvedName = ContactHelper.resolveName(context, rawCaller)
                val rawType = intent.getStringExtra("type") ?: "Incoming"
                val type = when {
                    rawType.contains("WhatsApp", ignoreCase = true) -> {
                        if (rawType.contains("Video", ignoreCase = true)) "WhatsApp Video" else "WhatsApp"
                    }
                    rawType.contains("Missed", ignoreCase = true) -> "Missed Call"
                    else -> "Incoming"
                }
                Globals.isCallActive = true
                Globals.callerName = resolvedName
                Globals.callSubtitle = type
                Globals.callPackage = if (type.startsWith("WhatsApp")) "com.whatsapp" else "org.codeaurora.dialer"
                Globals.notifyStateChanged()
                Log.i("S22PresCall", "Test call started via broadcast: $resolvedName ($type)")
            }
        }
    }

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            super.onCallStateChanged(state, phoneNumber)
            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    val number = phoneNumber ?: ""
                    if (number.isNotEmpty() && !Globals.isCallActive) {
                        val name = ContactHelper.resolveName(this@ListenerService, number)
                        Globals.isCallActive = true
                        Globals.callerName = name
                        Globals.callSubtitle = "Incoming"
                        Globals.callPackage = "telephony"
                        Globals.notifyStateChanged()
                    }
                }
                TelephonyManager.CALL_STATE_IDLE -> {
                    if (Globals.isCallActive && Globals.callPackage != "com.whatsapp" && Globals.callPackage != "com.whatsapp.w4b") {
                        Globals.isCallActive = false
                        Globals.callerName = ""
                        Globals.callSubtitle = ""
                        Globals.callPackage = ""
                        Globals.notifyStateChanged()
                    }
                }
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else return
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (Globals.batteryLevel != pct || Globals.isCharging != charging) {
                Globals.batteryLevel = pct
                Globals.isCharging = charging
                Globals.notifyStateChanged()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(this, null)

        try {
            val initialBatt = registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (initialBatt != null) {
                val level = initialBatt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = initialBatt.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val status = initialBatt.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                if (level >= 0 && scale > 0) {
                    Globals.batteryLevel = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                }
                Globals.isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        } catch (e: Exception) {
            Log.e("S22PresListServ", "Error registering battery receiver", e)
        }

        try {
            telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
        } catch (e: Exception) {
            Log.e("S22PresListServ", "Error registering phone state listener", e)
        }

        try {
            registerReceiver(testCallReceiver, IntentFilter("com.android.s22present.TEST_CALL"))
        } catch (e: Exception) {
            Log.e("S22PresListServ", "Error registering test call receiver", e)
        }

        Log.i("S22PresListServ", "ListenerService created and display/telephony listeners registered")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i("S22PresListServ", "onStartCommand called")
        loadPreferences()
        updatePresentation()
        return START_STICKY
    }

    private fun loadPreferences() {
        com.android.s22present.data.PresetStore.syncToGlobals(this)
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
        try {
            unregisterReceiver(testCallReceiver)
        } catch (e: Exception) {
            // Ignored
        }
        try {
            unregisterReceiver(batteryReceiver)
        } catch (e: Exception) {
            // Ignored
        }
        try {
            @Suppress("DEPRECATION")
            telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
        } catch (e: Exception) {
            Log.e("S22PresListServ", "Error unregistering phone state listener", e)
        }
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
    private var activeCallKey: String? = null
    private var activeMediaPackage: String? = null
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

    private fun processMediaPlayback(sbn: StatusBarNotification): Pair<Boolean, Boolean> {
        val extras = sbn.notification.extras
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        
        val isMedia = template?.contains("MediaStyle") == true || token != null
        var isPlaying = false
        var hasChanged = false

        if (token != null) {
            try {
                val controller = MediaController(this, token)
                val state = controller.playbackState
                if (state != null && state.state == PlaybackState.STATE_PLAYING) {
                    isPlaying = true
                    
                    val metadata = controller.metadata
                    val newTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: extras.getString("android.title") ?: ""
                    val newArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: extras.getString("android.text") ?: ""
                    val rawArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) 
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    val newArtwork = rawArtwork?.let { bmp ->
                        val maxArt = 160
                        if (bmp.width > maxArt || bmp.height > maxArt) {
                            val scale = Math.min(maxArt.toFloat() / bmp.width, maxArt.toFloat() / bmp.height)
                            android.graphics.Bitmap.createScaledBitmap(
                                bmp,
                                (bmp.width * scale).toInt().coerceAtLeast(1),
                                (bmp.height * scale).toInt().coerceAtLeast(1),
                                true
                            )
                        } else {
                            bmp
                        }
                    }

                    if (!Globals.musicPlaying ||
                        Globals.musicTitle != newTitle ||
                        Globals.musicArtist != newArtist ||
                        (newArtwork != null && Globals.musicArtwork != newArtwork)) {
                        hasChanged = true
                    }

                    Globals.musicTitle = newTitle
                    Globals.musicArtist = newArtist
                    if (newArtwork != null) {
                        Globals.musicArtwork = newArtwork
                    }
                }
            } catch (e: Exception) {
                Log.e("S22PresNotifServ", "Error checking media state", e)
            }
        } else if (isMedia) {
            // Fallback for media players that don't correctly pass the MediaSession token
            isPlaying = true
            val newTitle = extras.getString("android.title") ?: ""
            val newArtist = extras.getString("android.text") ?: ""
            if (!Globals.musicPlaying || Globals.musicTitle != newTitle || Globals.musicArtist != newArtist) {
                hasChanged = true
            }
            Globals.musicTitle = newTitle
            Globals.musicArtist = newArtist
            Globals.musicArtwork = null
        }

        return Pair(isPlaying, hasChanged)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence("android.text")?.toString()

        Log.i("S22PresNotifServ", "Notification posted: pkg=${sbn.packageName}, title=$title, text=$text, cat=${sbn.notification.category}, flags=${sbn.notification.flags}")

        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        val isMedia = template?.contains("MediaStyle") == true || token != null

        // Handle Media
        if (isMedia) {
            val (isPlaying, hasChanged) = processMediaPlayback(sbn)
            if (isPlaying) {
                activeMediaPackage = sbn.packageName
                // Cancel pending pause timer and switch immediately
                handler.removeCallbacks(musicPauseRunnable)
                val wasPlaying = Globals.musicPlaying
                Globals.musicPlaying = true
                if (!wasPlaying || hasChanged) {
                    Globals.notifyStateChanged()
                }
            } else {
                // Keep last played track visible for 5 seconds grace period before reverting to clock
                // Only if this pause event comes from the active player
                if (Globals.musicPlaying && (activeMediaPackage == null || activeMediaPackage == sbn.packageName)) {
                    handler.removeCallbacks(musicPauseRunnable)
                    handler.postDelayed(musicPauseRunnable, 5000L)
                }
            }
            return
        }

        // 1. Check for Active Calls BEFORE showNotifications check so calls always show
        if (ContactHelper.isCallNotification(sbn)) {
            val (callerName, callSubtitle) = ContactHelper.getCallInfo(this, sbn)
            activeCallKey = sbn.key
            Globals.isCallActive = true
            Globals.callerName = callerName
            Globals.callSubtitle = callSubtitle
            Globals.callPackage = sbn.packageName
            Globals.notifyStateChanged()
            Log.i("S22PresCall", "Incoming call detected: $callerName ($callSubtitle) from ${sbn.packageName}")
            return
        }

        // 2. Check for Missed Call
        if (ContactHelper.isMissedCallNotification(sbn)) {
            if (Globals.isCallActive && (sbn.key == activeCallKey || sbn.packageName == Globals.callPackage)) {
                Globals.isCallActive = false
                Globals.callerName = ""
                Globals.callSubtitle = ""
                Globals.callPackage = ""
                activeCallKey = null
            }
            if (!Globals.showNotifications) return
            val (callerName, _) = ContactHelper.getCallInfo(this, sbn)
            val notifText = "Missed Call: $callerName"
            activeNotifications[sbn.key] = notifText
            if (Globals.currentNotification != notifText) {
                Globals.currentNotification = notifText
                Globals.notifyStateChanged()
            }

            handler.removeCallbacks(dismissRunnable)
            if (Globals.alertTimeoutSec > 0) {
                handler.postDelayed(dismissRunnable, Globals.alertTimeoutSec * 1000L)
            }
            return
        }

        // Check if external alerts are enabled
        if (!Globals.showNotifications) {
            return
        }

        // Skip WhatsApp / messaging group summary notifications ("2 new messages") so top message stays visible
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            Log.d("S22PresNotifServ", "Skipped group summary from ${sbn.packageName}")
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

        // Handle Normal Notifications & WhatsApp Messages
        if (!title.isNullOrEmpty() || !text.isNullOrEmpty()) {
            val resolvedSender = ContactHelper.resolveName(this, title ?: "")
            val notifText = if (resolvedSender.isNotEmpty() && !text.isNullOrEmpty()) {
                "$resolvedSender: $text"
            } else if (resolvedSender.isNotEmpty()) {
                resolvedSender
            } else {
                text ?: ""
            }
            activeNotifications[sbn.key] = notifText
            if (Globals.currentNotification != notifText) {
                Globals.currentNotification = notifText
                Globals.notifyStateChanged()
            }

            // Schedule auto-dismissal timeout (no persistent / stuck notifications)
            handler.removeCallbacks(dismissRunnable)
            if (Globals.alertTimeoutSec > 0) {
                handler.postDelayed(dismissRunnable, Globals.alertTimeoutSec * 1000L)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // If the removed notification was the active call, dismiss call mode
        if (sbn.key == activeCallKey || (Globals.isCallActive && sbn.packageName == Globals.callPackage)) {
            Log.i("S22PresCall", "Call ended/notification removed: ${sbn.packageName}")
            Globals.isCallActive = false
            Globals.callerName = ""
            Globals.callSubtitle = ""
            Globals.callPackage = ""
            activeCallKey = null
            Globals.notifyStateChanged()
        }

        // If the removed notification was the media player, start 5s grace period
        val extras = sbn.notification.extras
        val token = extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        if (template?.contains("MediaStyle") == true || token != null) {
            if (Globals.musicPlaying && (activeMediaPackage == null || activeMediaPackage == sbn.packageName)) {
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
