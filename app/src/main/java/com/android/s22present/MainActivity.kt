package com.android.s22present

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.palette.graphics.Palette
import com.android.s22present.data.PresetStore
import com.android.s22present.mochi.QgifDrawableView
import com.android.s22present.ui.FontHelper
import com.android.s22present.ui.SmoothMarqueeTextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var cardPreview: MaterialCardView
    private lateinit var imagePreviewBg: ImageView
    private lateinit var previewQgif: QgifDrawableView
    private lateinit var overlayPreview: View
    private lateinit var previewClock: TextClock
    private lateinit var previewBattery: TextView
    private lateinit var previewCenter: SmoothMarqueeTextView
    private lateinit var previewSub: SmoothMarqueeTextView
    private lateinit var previewNotifBanner: SmoothMarqueeTextView
    private lateinit var buttonSettings: MaterialButton
    private lateinit var buttonCustomize: MaterialButton
    private lateinit var buttonPermissionPrompt: MaterialButton

    private var previewGifDrawable: AnimatedImageDrawable? = null
    private var lastLoadedGifPath: String = "__init__"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val topAppBar = findViewById<Toolbar>(R.id.topAppBar)
        setSupportActionBar(topAppBar)
        supportActionBar?.setDisplayShowTitleEnabled(false)

        cardPreview = findViewById(R.id.cardPreview)
        imagePreviewBg = findViewById(R.id.imagePreviewBg)
        previewQgif = findViewById(R.id.previewQgif)
        overlayPreview = findViewById(R.id.overlayPreview)
        previewClock = findViewById(R.id.previewClock)
        previewBattery = findViewById(R.id.previewBattery)
        previewCenter = findViewById(R.id.previewCenter)
        previewSub = findViewById(R.id.previewSub)
        previewNotifBanner = findViewById(R.id.previewNotifBanner)
        buttonSettings = findViewById(R.id.buttonSettings)
        buttonCustomize = findViewById(R.id.buttonCustomize)
        buttonPermissionPrompt = findViewById(R.id.buttonPermissionPrompt)

        PresetStore.syncToGlobals(this)
        readInitialBatteryState()

        val displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        if (getSecondaryDisplay(displayManager) != null) {
            startService(Intent(this, ListenerService::class.java))
        } else {
            Log.w("S22PresMain", "No secondary display connected")
        }

        buttonSettings.setOnClickListener {
            startActivity(Intent(this, AppSettingsActivity::class.java))
        }

        buttonCustomize.setOnClickListener {
            val intent = Intent(this, SettingsActivity::class.java).apply {
                putExtra("initial_mode", "WALLPAPER")
            }
            startActivity(intent)
        }

        buttonPermissionPrompt.setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
    }

    private fun readInitialBatteryState() {
        try {
            val batt = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (batt != null) {
                val level = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = batt.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val status = batt.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                if (level >= 0 && scale > 0) {
                    Globals.batteryLevel = ((level * 100f) / scale).toInt().coerceIn(0, 100)
                }
                Globals.isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
            }
        } catch (_: Exception) {
            // Keep defaults
        }
    }

    private val previewListener = {
        runOnUiThread { updatePreviewUI() }
    }

    override fun onResume() {
        super.onResume()
        PresetStore.syncToGlobals(this)
        readInitialBatteryState()
        Globals.addListener(previewListener)
        checkNotificationPermission()
        updatePreviewUI()
        if (previewQgif.visibility == View.VISIBLE) {
            previewQgif.start()
        }
    }

    override fun onPause() {
        super.onPause()
        Globals.removeListener(previewListener)
        previewGifDrawable?.stop()
        previewQgif.pause()
    }

    override fun onStop() {
        super.onStop()
        previewGifDrawable?.stop()
        previewQgif.pause()
    }

    private fun getSecondaryDisplay(displayManager: DisplayManager): Display? {
        return displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private fun checkNotificationPermission() {
        val permissionsToRequest = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.READ_PHONE_STATE)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.READ_CONTACTS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.READ_CALL_LOG)
        }
        if (permissionsToRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissionsToRequest.toTypedArray(), 101)
        }

        val hasAccess = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        buttonPermissionPrompt.visibility = if (hasAccess) View.GONE else View.VISIBLE
    }

    private fun updatePreviewUI() {
        val sharedPrefs = getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
        val density = resources.displayMetrics.density
        val previewSizeDp = sharedPrefs.getInt("preview_size_dp", 240).coerceIn(200, 300)
        val previewPx = previewSizeDp * density
        if (cardPreview.layoutParams.width != previewPx.toInt()) {
            cardPreview.layoutParams.width = previewPx.toInt()
            cardPreview.layoutParams.height = previewPx.toInt()
            cardPreview.requestLayout()
        }

        val selectedFont = FontHelper.resolveFont(this, Globals.font)
        previewClock.typeface = selectedFont
        previewCenter.typeface = selectedFont
        previewSub.typeface = selectedFont
        previewNotifBanner.typeface = selectedFont

        val fmt = if (Globals.is24h) "HH:mm" else "h:mm a"
        previewClock.format12Hour = fmt
        previewClock.format24Hour = fmt

        val titlePx = previewPx * (16f / 128f) * Globals.titleFontScale
        val subPx = previewPx * (10f / 128f) * Globals.subFontScale
        previewCenter.setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
        previewSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx)

        val spacingPx = (previewPx * (Globals.lineSpacing * 1.33125f / 128f)).toInt()
        val subLp = previewSub.layoutParams as LinearLayout.LayoutParams
        if (subLp.topMargin != spacingPx) {
            subLp.topMargin = spacingPx
            previewSub.layoutParams = subLp
        }

        val musicMarquee = Globals.musicMarqueeInfinite

        // 1. Incoming / Active Call
        if (Globals.isCallActive) {
            showWallpaperLayer(Globals.customGifPath)
            previewClock.visibility = View.GONE
            previewBattery.visibility = View.GONE
            previewNotifBanner.visibility = View.GONE
            previewNotifBanner.isSelected = false
            previewCenter.visibility = View.VISIBLE
            previewSub.visibility = View.VISIBLE
            val callTypeTitle = when {
                Globals.callSubtitle.contains("WhatsApp", ignoreCase = true) -> {
                    if (Globals.callSubtitle.contains("Video", ignoreCase = true)) "WhatsApp Video" else "WhatsApp"
                }
                Globals.callSubtitle.contains("Missed", ignoreCase = true) -> "Missed Call"
                else -> "Incoming"
            }
            previewCenter.text = callTypeTitle
            previewSub.text = Globals.callerName.ifEmpty { "Unknown" }
            previewCenter.setTextColor(when {
                callTypeTitle.contains("WhatsApp", ignoreCase = true) -> Color.parseColor("#69F0AE")
                callTypeTitle.contains("Missed", ignoreCase = true) -> Color.parseColor("#FF8A80")
                else -> Color.parseColor("#80D8FF")
            })
            previewSub.setTextColor(Color.WHITE)
            previewCenter.translationY = 0f
            previewSub.translationY = 0f
            previewCenter.autoScrollEnabled = true
            previewSub.autoScrollEnabled = true
            return
        }

        // 2. Music Walkman Mode
        if (Globals.musicPlaying) {
            previewQgif.pause()
            previewQgif.visibility = View.GONE
            imagePreviewBg.visibility = View.VISIBLE
            overlayPreview.visibility = View.VISIBLE
            overlayPreview.alpha = (Globals.overlayShadowAlpha / 100f).coerceIn(0f, 1f)
            previewClock.visibility = View.GONE
            previewBattery.visibility = View.GONE
            previewNotifBanner.visibility = View.GONE
            previewNotifBanner.autoScrollEnabled = false
            previewCenter.visibility = View.VISIBLE

            val newTitle = Globals.musicTitle.ifEmpty { "Playing Music" }
            if (previewCenter.text.toString() != newTitle) previewCenter.text = newTitle
            if (previewSub.text.toString() != Globals.musicArtist) previewSub.text = Globals.musicArtist
            previewSub.visibility = if (Globals.musicShowArtist && Globals.musicArtist.isNotEmpty()) View.VISIBLE else View.GONE
            previewCenter.translationY = previewPx * (Globals.musicTitleOffsetDp / 128f)
            previewSub.translationY = previewPx * (Globals.musicArtistOffsetDp / 128f)
            previewCenter.autoScrollEnabled = musicMarquee
            previewSub.autoScrollEnabled = musicMarquee

            previewCenter.setTextColor(Globals.musicCustomTitleColor)
            previewSub.setTextColor(Globals.musicCustomArtistColor)

            if (Globals.musicShowAlbumArt && Globals.musicArtwork != null) {
                imagePreviewBg.setImageBitmap(Globals.musicArtwork)
                previewGifDrawable?.stop()
                lastLoadedGifPath = "__artwork__"
            } else {
                loadPreviewBackground(Globals.customGifPath)
            }

            if (Globals.musicPaletteColors && Globals.musicArtwork != null) {
                Palette.from(Globals.musicArtwork!!).generate { palette ->
                    if (palette != null && Globals.musicPlaying) {
                        previewCenter.setTextColor(palette.getLightVibrantColor(Globals.musicCustomTitleColor))
                        previewSub.setTextColor(palette.getLightMutedColor(Globals.musicCustomArtistColor))
                    }
                }
            }
            return
        }

        previewCenter.visibility = View.GONE
        previewCenter.isSelected = false
        previewSub.visibility = View.GONE
        previewSub.isSelected = false

        // Battery badge
        if (Globals.showBattery) {
            val pct = Globals.batteryLevel.coerceIn(0, 100)
            previewBattery.text = if (Globals.isCharging) "⚡$pct%" else "$pct%"
            previewBattery.visibility = View.VISIBLE
            previewBattery.setTextColor(
                if (Globals.coverMode == PresetStore.MODE_MOCHI) Globals.mochiTintColor else Color.parseColor("#E6FFFFFF")
            )
        } else {
            previewBattery.visibility = View.GONE
        }

        // 3. Dasai Mochi .qgif Mode (classic native TextClock above/below .qgif)
        if (Globals.coverMode == PresetStore.MODE_MOCHI) {
            previewGifDrawable?.stop()
            imagePreviewBg.visibility = View.GONE
            overlayPreview.visibility = View.GONE

            previewQgif.visibility = View.VISIBLE
            previewQgif.setTintColor(Globals.mochiTintColor)
            previewQgif.setSpeedMultiplier(Globals.mochiSpeed)

            if (Globals.mochiShowClock) {
                val clockAtTop = Globals.mochiClockPosition == "top"
                val hasNotif = Globals.showNotifications && Globals.currentNotification.isNotEmpty()
                previewQgif.setVerticalAlign(
                    if (clockAtTop) QgifDrawableView.VerticalAlign.BOTTOM else QgifDrawableView.VerticalAlign.TOP
                )
                previewClock.visibility = View.VISIBLE
                previewClock.setTextColor(Globals.mochiTintColor)
                val clockPx = previewPx * (14f / 128f) * Globals.titleFontScale.coerceIn(0.7f, 1.4f)
                previewClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, clockPx)
                val lp = previewClock.layoutParams as FrameLayout.LayoutParams
                lp.gravity = (if (clockAtTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                // Tight mid+bottom resting spot right beneath Mochi; drops cleanly when a notification pill is visible
                val restingMarginPx = (previewPx * 0.22f).toInt()
                val notifMarginPx = (previewPx * 0.18f).toInt()
                val targetTop = if (clockAtTop) restingMarginPx else 0
                val targetBottom = if (clockAtTop) 0 else if (hasNotif) notifMarginPx else restingMarginPx
                val changed = lp.topMargin != targetTop || lp.bottomMargin != targetBottom
                lp.topMargin = targetTop
                lp.bottomMargin = targetBottom
                previewClock.layoutParams = lp
                if (changed) {
                    val fineOffsetPx = previewPx * (Globals.mochiClockOffsetDp / 128f)
                    val notifShiftPx = if (!clockAtTop && hasNotif) (previewPx * 0.04f) else 0f
                    previewClock.animate().translationY(fineOffsetPx + notifShiftPx).setDuration(180).start()
                } else {
                    val fineOffsetPx = previewPx * (Globals.mochiClockOffsetDp / 128f)
                    val notifShiftPx = if (!clockAtTop && hasNotif) (previewPx * 0.04f) else 0f
                    previewClock.translationY = fineOffsetPx + notifShiftPx
                }
            } else {
                previewQgif.setVerticalAlign(QgifDrawableView.VerticalAlign.CENTER)
                previewClock.visibility = View.GONE
            }

            previewQgif.setQgifAsset(Globals.activeQgifName, autoPlay = true)
            updateNotificationBanner(Globals.mochiTintColor)
            return
        }

        // 4. Image / GIF Wallpaper + Native Classic TextClock (Top / Center / Bottom)
        showWallpaperLayer(Globals.customGifPath)
        previewClock.animate().cancel()
        previewClock.translationY = previewPx * (Globals.mediaClockOffsetDp / 128f)
        previewClock.visibility = View.VISIBLE
        previewClock.setTextColor(Globals.clockColor)
        val clockPx = previewPx * (18f / 128f) * Globals.titleFontScale.coerceIn(0.6f, 1.8f)
        previewClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, clockPx)
        val lp = previewClock.layoutParams as FrameLayout.LayoutParams
        val vGrav = when (Globals.clockPosition) {
            "top" -> Gravity.TOP
            "bottom" -> Gravity.BOTTOM
            else -> Gravity.CENTER_VERTICAL
        }
        lp.gravity = vGrav or Gravity.CENTER_HORIZONTAL
        lp.topMargin = if (Globals.clockPosition == "top") (26 * density).toInt() else 0
        lp.bottomMargin = if (Globals.clockPosition == "bottom") (22 * density).toInt() else 0
        previewClock.layoutParams = lp

        updateNotificationBanner(Color.parseColor("#F2F2F7"))
    }

    private fun updateNotificationBanner(textColor: Int) {
        if (Globals.showNotifications && Globals.currentNotification.isNotEmpty()) {
            if (previewNotifBanner.text.toString() != Globals.currentNotification) {
                previewNotifBanner.text = Globals.currentNotification
            }
            previewNotifBanner.setTextColor(textColor)
            previewNotifBanner.visibility = View.VISIBLE
            previewNotifBanner.autoScrollEnabled = Globals.alertMarqueeInfinite
        } else {
            previewNotifBanner.visibility = View.GONE
            previewNotifBanner.autoScrollEnabled = false
        }
    }

    private fun showWallpaperLayer(customGifPath: String) {
        previewQgif.pause()
        previewQgif.visibility = View.GONE
        imagePreviewBg.visibility = View.VISIBLE
        overlayPreview.visibility = View.VISIBLE
        overlayPreview.alpha = (Globals.overlayShadowAlpha / 100f).coerceIn(0f, 1f)
        loadPreviewBackground(customGifPath)
    }

    private fun loadPreviewBackground(customGifPath: String) {
        if (customGifPath == lastLoadedGifPath) {
            previewGifDrawable?.start()
            return
        }
        lastLoadedGifPath = customGifPath

        if (customGifPath.isNotEmpty()) {
            val gifFile = File(customGifPath)
            if (gifFile.exists()) {
                try {
                    val source = ImageDecoder.createSource(gifFile)
                    val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val maxDim = 320
                        val size = info.size
                        if (size.width > maxDim || size.height > maxDim) {
                            val scale = Math.min(maxDim.toFloat() / size.width, maxDim.toFloat() / size.height)
                            decoder.setTargetSize((size.width * scale).toInt(), (size.height * scale).toInt())
                        }
                    }
                    imagePreviewBg.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        previewGifDrawable = drawable
                        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        drawable.start()
                    } else {
                        previewGifDrawable?.stop()
                        previewGifDrawable = null
                    }
                    return
                } catch (e: Exception) {
                    Log.e("S22PresMain", "Error loading custom GIF preview", e)
                }
            }
        }
        imagePreviewBg.setImageResource(R.drawable.moto_razr_v3_wallpaper_by_willcomb_d12rdmr_fullview)
        previewGifDrawable?.stop()
        previewGifDrawable = null
    }
}
