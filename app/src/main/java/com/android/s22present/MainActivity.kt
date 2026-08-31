package com.android.s22present

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.palette.graphics.Palette
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var cardPreview: MaterialCardView
    private lateinit var imagePreviewBg: ImageView
    private lateinit var previewClock: TextClock
    private lateinit var previewCenter: TextView
    private lateinit var previewSub: TextView
    private lateinit var buttonSettings: MaterialButton
    private lateinit var buttonCustomize: MaterialButton
    private lateinit var buttonPermissionPrompt: MaterialButton

    private var previewGifDrawable: AnimatedImageDrawable? = null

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
        previewClock = findViewById(R.id.previewClock)
        previewCenter = findViewById(R.id.previewCenter)
        previewSub = findViewById(R.id.previewSub)
        buttonSettings = findViewById(R.id.buttonSettings)
        buttonCustomize = findViewById(R.id.buttonCustomize)
        buttonPermissionPrompt = findViewById(R.id.buttonPermissionPrompt)

        // Check if secondary display exists and launch service
        val displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val secondaryDisplay = getSecondaryDisplay(displayManager)
        if (secondaryDisplay != null) {
            val serviceIntent = Intent(this, ListenerService::class.java)
            startService(serviceIntent)
        } else {
            Log.w("S22PresMain", "No secondary display connected")
        }

        // Navigation listeners
        buttonSettings.setOnClickListener {
            startActivity(Intent(this, AppSettingsActivity::class.java))
        }

        buttonCustomize.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        buttonPermissionPrompt.setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
    }

    override fun onResume() {
        super.onResume()
        checkNotificationPermission()
        updatePreviewUI()
    }

    override fun onPause() {
        super.onPause()
        previewGifDrawable?.stop()
    }

    override fun onStop() {
        super.onStop()
        previewGifDrawable?.stop()
    }

    private fun getSecondaryDisplay(displayManager: DisplayManager): Display? {
        return displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()
            ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    private fun checkNotificationPermission() {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(this)
        val hasAccess = enabledPackages.contains(packageName)
        buttonPermissionPrompt.visibility = if (hasAccess) View.GONE else View.VISIBLE
    }

    private fun updatePreviewUI() {
        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        val font = sharedPrefs.getString("font", "0") ?: "0"
        val titleFontScale = sharedPrefs.getFloat("title_font_scale", 1.0f)
        val subFontScale = sharedPrefs.getFloat("sub_font_scale", 1.0f)
        val customGifPath = sharedPrefs.getString("custom_gif_path", "") ?: ""
        val is24h = sharedPrefs.getBoolean("is_24h", false)
        val isScrolling = sharedPrefs.getBoolean("is_scrolling", true)

        // Dynamic preview frame scaling from App Settings slider (200dp - 300dp)
        val density = resources.displayMetrics.density
        val previewSizeDp = sharedPrefs.getInt("preview_size_dp", 220).coerceIn(200, 300)
        val previewPx = previewSizeDp * density
        if (cardPreview.layoutParams.width != previewPx.toInt()) {
            cardPreview.layoutParams.width = previewPx.toInt()
            cardPreview.layoutParams.height = previewPx.toInt()
            cardPreview.requestLayout()
        }

        // Apply typeface from curated font collection
        val selectedFont = when (font) {
            "1" -> try { resources.getFont(R.font.vt323) } catch (e: Exception) { Typeface.DEFAULT }
            "2" -> try { resources.getFont(R.font.press_start_2p) } catch (e: Exception) { Typeface.DEFAULT }
            "3" -> try { resources.getFont(R.font.silkscreen) } catch (e: Exception) { Typeface.DEFAULT }
            "4" -> try { resources.getFont(R.font.pixelify_sans) } catch (e: Exception) { Typeface.DEFAULT }
            "5" -> try { resources.getFont(R.font.dseg7) } catch (e: Exception) { Typeface.DEFAULT }
            "6" -> try { resources.getFont(R.font.dotgothic16) } catch (e: Exception) { Typeface.DEFAULT }
            "7" -> try { resources.getFont(R.font.sharetechmono) } catch (e: Exception) { Typeface.DEFAULT }
            else -> Typeface.DEFAULT
        }

        previewClock.typeface = selectedFont
        previewCenter.typeface = selectedFont
        previewSub.typeface = selectedFont

        // Clock 12h/24h format
        previewClock.format12Hour = if (is24h) "HH:mm" else "h:mm a"
        previewClock.format24Hour = if (is24h) "HH:mm" else "h:mm a"

        // 1:1 WYSIWYG Proportional Font Sizing relative to 128x128 physical screen (213 dpi / density = 1.33125)
        val titlePx = previewPx * 0.2288f * titleFontScale
        val subPx = previewPx * 0.1456f * subFontScale

        previewClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
        previewCenter.setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
        previewSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, subPx)

        // Proportional Line Spacing
        val lineSpacing = sharedPrefs.getFloat("line_spacing_scale", sharedPrefs.getFloat("line_spacing", 4.0f))
        val spacingPx = (previewPx * (lineSpacing * 1.33125f / 128f)).toInt()
        val subLayoutParams = previewSub.layoutParams as LinearLayout.LayoutParams
        subLayoutParams.topMargin = spacingPx
        previewSub.layoutParams = subLayoutParams

        // Proportional XY Translation Offsets
        val mainOffsetY = sharedPrefs.getFloat("main_offset_y", 0.0f)
        val mainOffsetX = sharedPrefs.getFloat("main_offset_x", 0.0f)
        val subOffsetY = sharedPrefs.getFloat("sub_offset_y", 0.0f)
        val subOffsetX = sharedPrefs.getFloat("sub_offset_x", 0.0f)

        previewClock.translationX = previewPx * (mainOffsetX * 1.33125f / 128f)
        previewClock.translationY = previewPx * (mainOffsetY * 1.33125f / 128f)

        previewCenter.translationX = previewPx * (mainOffsetX * 1.33125f / 128f)
        previewCenter.translationY = previewPx * (mainOffsetY * 1.33125f / 128f)

        previewSub.translationX = previewPx * (subOffsetX * 1.33125f / 128f)
        previewSub.translationY = previewPx * (subOffsetY * 1.33125f / 128f)

        // Marquee Auto-Scroll activation
        val musicMarquee = sharedPrefs.getBoolean("music_marquee_infinite", isScrolling)
        val alertMarquee = sharedPrefs.getBoolean("alert_marquee_infinite", isScrolling)

        previewCenter.marqueeRepeatLimit = if (musicMarquee) -1 else 1
        previewCenter.isSelected = musicMarquee

        previewSub.marqueeRepeatLimit = if (alertMarquee) -1 else 1
        previewSub.isSelected = alertMarquee

        val musicShowAlbumArt = sharedPrefs.getBoolean("music_show_album_art", true)
        val musicPaletteColors = sharedPrefs.getBoolean("music_palette_colors", true)
        val musicShowArtist = sharedPrefs.getBoolean("music_show_artist", true)

        if (Globals.musicPlaying) {
            previewClock.visibility = View.GONE
            previewCenter.visibility = View.VISIBLE
            previewCenter.text = Globals.musicTitle.ifEmpty { "Playing Music" }
            previewSub.text = Globals.musicArtist
            previewSub.visibility = if (musicShowArtist && Globals.musicArtist.isNotEmpty()) View.VISIBLE else View.GONE

            if (musicShowAlbumArt && Globals.musicArtwork != null) {
                imagePreviewBg.setImageBitmap(Globals.musicArtwork)
                previewGifDrawable?.stop()
            } else {
                loadPreviewBackground(customGifPath)
            }

            if (musicPaletteColors && Globals.musicArtwork != null) {
                Palette.from(Globals.musicArtwork!!).generate { palette ->
                    if (palette != null) {
                        previewCenter.setTextColor(palette.getLightVibrantColor(Color.WHITE))
                        previewSub.setTextColor(palette.getLightMutedColor(Color.LTGRAY))
                    }
                }
            } else {
                previewCenter.setTextColor(Color.WHITE)
                previewSub.setTextColor(Color.LTGRAY)
            }
        } else {
            previewClock.visibility = View.VISIBLE
            previewCenter.visibility = View.GONE

            if (Globals.showNotifications && Globals.currentNotification.isNotEmpty()) {
                previewSub.text = Globals.currentNotification
                previewSub.visibility = View.VISIBLE
            } else {
                previewSub.visibility = View.GONE
            }

            loadPreviewBackground(customGifPath)
            previewClock.setTextColor(Color.WHITE)
            previewSub.setTextColor(Color.LTGRAY)
        }
    }

    private fun loadPreviewBackground(customGifPath: String) {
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
                            val newWidth = (size.width * scale).toInt()
                            val newHeight = (size.height * scale).toInt()
                            decoder.setTargetSize(newWidth, newHeight)
                        }
                    }
                    imagePreviewBg.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        previewGifDrawable = drawable
                        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        drawable.start()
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
