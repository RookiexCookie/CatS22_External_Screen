package com.android.s22present

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.io.File
import java.io.FileOutputStream

class SettingsActivity : AppCompatActivity() {

    private lateinit var textClockStyleValue: TextView
    private lateinit var textFontValue: TextView
    private lateinit var textGifStatus: TextView
    private lateinit var buttonClearGif: MaterialButton
    private lateinit var switchWallpaperShuffle: MaterialSwitch
    private lateinit var switch24h: MaterialSwitch
    private lateinit var switchMarquee: MaterialSwitch
    private lateinit var sliderTitleScale: Slider
    private lateinit var textDownsamplingValue: TextView
    private lateinit var sliderSubScale: Slider
    private lateinit var sliderSpacing: Slider
    private lateinit var sliderMainOffsetY: Slider
    private lateinit var sliderMainOffsetX: Slider
    private lateinit var sliderSubOffsetY: Slider
    private lateinit var sliderSubOffsetX: Slider

    private lateinit var switchMusicAlbumArt: MaterialSwitch
    private lateinit var switchMusicPalette: MaterialSwitch
    private lateinit var switchMusicShowArtist: MaterialSwitch
    private lateinit var switchMusicMarquee: MaterialSwitch

    private lateinit var switchAlertsEnabled: MaterialSwitch
    private lateinit var switchAlertsIgnoreOngoing: MaterialSwitch
    private lateinit var sliderAlertTimeout: Slider
    private lateinit var switchAlertsMarquee: MaterialSwitch

    private val fontLabels = arrayOf(
        "System Default",
        "Retro (VT323 Pixel)",
        "Press Start 2P (8-Bit)",
        "Silkscreen (128px Bitmap)",
        "Pixel Operator (Handheld)",
        "Seven Segment (Alarm Clock)",
        "Dot Matrix (LED Board)",
        "LCD Style (Casio Watch)"
    )
    private val fontValues = arrayOf("0", "1", "2", "3", "4", "5", "6", "7")

    private val clockStyleLabels = arrayOf(
        "Digital (Modern)",
        "Analog Dial (Classic)"
    )
    private val clockStyleValues = arrayOf("digital", "analog")

    private val downsampleLabels = arrayOf(
        "Original (Max Quality)",
        "High Quality (320px)",
        "Balanced (192px)",
        "Pixel Native (128px 1:1)"
    )
    private val downsampleValues = intArrayOf(0, 320, 192, 128)

    private val gifPickerLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri>? ->
        if (!uris.isNullOrEmpty()) {
            try {
                val wallpapersDir = File(filesDir, "wallpapers")
                if (!wallpapersDir.exists()) wallpapersDir.mkdirs()

                var lastSavedPath = ""
                for ((index, uri) in uris.withIndex()) {
                    val fileName = "wp_${System.currentTimeMillis()}_$index.gif"
                    val internalFile = File(wallpapersDir, fileName)
                    val inputStream = contentResolver.openInputStream(uri)
                    val outputStream = FileOutputStream(internalFile)
                    inputStream?.use { input ->
                        outputStream.use { output ->
                            input.copyTo(output)
                        }
                    }
                    lastSavedPath = internalFile.absolutePath
                }

                // Also save as primary custom wallpaper
                val mainFile = File(filesDir, "custom_wallpaper.gif")
                if (lastSavedPath.isNotEmpty()) {
                    File(lastSavedPath).copyTo(mainFile, overwrite = true)
                }

                val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
                sharedPrefs.edit().putString("custom_gif_path", mainFile.absolutePath).apply()
                Globals.customGifPath = mainFile.absolutePath
                Globals.notifyStateChanged()

                val totalLoaded = wallpapersDir.listFiles()?.size ?: 1
                textGifStatus.text = if (totalLoaded > 1) "$totalLoaded Wallpapers" else "Custom Wallpaper"
                buttonClearGif.visibility = View.VISIBLE
                Toast.makeText(this, "Loaded $totalLoaded Wallpaper(s)", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to load media: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_settings)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainSettings)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val toolbar = findViewById<Toolbar>(R.id.toolbarSettings)
        toolbar.setNavigationOnClickListener { finish() }

        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        val density = resources.displayMetrics.density

        fun attachCardFocusGlow(control: View, card: MaterialCardView) {
            control.setOnFocusChangeListener { _, hasFocus ->
                card.strokeWidth = if (hasFocus) (2.5f * density).toInt() else (1f * density).toInt()
            }
        }

        // ================== TOP MODE TABS ==================
        val toggleGroupModes = findViewById<MaterialButtonToggleGroup>(R.id.toggleGroupModes)
        val containerClock = findViewById<LinearLayout>(R.id.containerClock)
        val containerMusic = findViewById<LinearLayout>(R.id.containerMusic)
        val containerAlerts = findViewById<LinearLayout>(R.id.containerAlerts)

        toggleGroupModes.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                containerClock.visibility = if (checkedId == R.id.buttonTabClock) View.VISIBLE else View.GONE
                containerMusic.visibility = if (checkedId == R.id.buttonTabMusic) View.VISIBLE else View.GONE
                containerAlerts.visibility = if (checkedId == R.id.buttonTabAlerts) View.VISIBLE else View.GONE
            }
        }

        // ================== CLOCK SECTION ==================
        val cardClockGroup = findViewById<MaterialCardView>(R.id.cardClockGroup)
        val tileClockStyle = findViewById<LinearLayout>(R.id.tileClockStyle)
        textClockStyleValue = findViewById(R.id.textClockStyleValue)
        val tileFont = findViewById<LinearLayout>(R.id.tileFont)
        textFontValue = findViewById(R.id.textFontValue)

        textGifStatus = findViewById(R.id.textGifStatus)
        val buttonPickGif = findViewById<MaterialButton>(R.id.buttonPickGif)
        buttonClearGif = findViewById(R.id.buttonClearGif)
        switchWallpaperShuffle = findViewById(R.id.switchWallpaperShuffle)

        switch24h = findViewById(R.id.switch24h)
        switchMarquee = findViewById(R.id.switchMarquee)
        sliderTitleScale = findViewById(R.id.sliderTitleScale)

        val headerAdvancedLayout = findViewById<LinearLayout>(R.id.headerAdvancedLayout)
        val iconAdvancedChevron = findViewById<TextView>(R.id.iconAdvancedChevron)
        val containerAdvancedLayout = findViewById<LinearLayout>(R.id.containerAdvancedLayout)
        val tileDownsampling = findViewById<LinearLayout>(R.id.tileDownsampling)
        textDownsamplingValue = findViewById(R.id.textDownsamplingValue)

        sliderSubScale = findViewById(R.id.sliderSubScale)
        sliderSpacing = findViewById(R.id.sliderSpacing)
        sliderMainOffsetX = findViewById(R.id.sliderMainOffsetX)
        sliderMainOffsetY = findViewById(R.id.sliderMainOffsetY)
        sliderSubOffsetX = findViewById(R.id.sliderSubOffsetX)
        sliderSubOffsetY = findViewById(R.id.sliderSubOffsetY)
        val buttonReset = findViewById<MaterialButton>(R.id.buttonReset)

        attachCardFocusGlow(tileClockStyle, cardClockGroup)
        attachCardFocusGlow(tileFont, cardClockGroup)
        attachCardFocusGlow(buttonPickGif, cardClockGroup)
        attachCardFocusGlow(switchWallpaperShuffle, cardClockGroup)
        attachCardFocusGlow(switch24h, cardClockGroup)
        attachCardFocusGlow(switchMarquee, cardClockGroup)
        attachCardFocusGlow(sliderTitleScale, cardClockGroup)
        attachCardFocusGlow(headerAdvancedLayout, cardClockGroup)
        attachCardFocusGlow(tileDownsampling, cardClockGroup)
        attachCardFocusGlow(sliderSubScale, cardClockGroup)
        attachCardFocusGlow(sliderSpacing, cardClockGroup)
        attachCardFocusGlow(sliderMainOffsetX, cardClockGroup)
        attachCardFocusGlow(sliderMainOffsetY, cardClockGroup)
        attachCardFocusGlow(sliderSubOffsetX, cardClockGroup)
        attachCardFocusGlow(sliderSubOffsetY, cardClockGroup)

        // 1. Clock Style Dialog Picker
        val savedClockStyle = sharedPrefs.getString("clock_style", "digital") ?: "digital"
        Globals.clockStyle = savedClockStyle
        val clockIndex = clockStyleValues.indexOf(savedClockStyle).coerceAtLeast(0)
        textClockStyleValue.text = "${clockStyleLabels[clockIndex].substringBefore(" ")} >"

        tileClockStyle.setOnClickListener {
            val currentIndex = clockStyleValues.indexOf(Globals.clockStyle).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("Select Clock Style")
                .setSingleChoiceItems(clockStyleLabels, currentIndex) { dialog, which ->
                    val selected = clockStyleValues[which]
                    sharedPrefs.edit().putString("clock_style", selected).apply()
                    Globals.clockStyle = selected
                    textClockStyleValue.text = "${clockStyleLabels[which].substringBefore(" ")} >"
                    Globals.notifyStateChanged()
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // 2. Font Dialog Picker
        val savedFont = sharedPrefs.getString("font", "0") ?: "0"
        Globals.font = savedFont
        val fontIndex = fontValues.indexOf(savedFont).coerceAtLeast(0)
        textFontValue.text = "${fontLabels[fontIndex].substringBefore(" ")} >"

        tileFont.setOnClickListener {
            val currentIndex = fontValues.indexOf(Globals.font).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("Select Font")
                .setSingleChoiceItems(fontLabels, currentIndex) { dialog, which ->
                    val selected = fontValues[which]
                    sharedPrefs.edit().putString("font", selected).apply()
                    Globals.font = selected
                    textFontValue.text = "${fontLabels[which].substringBefore(" ")} >"
                    Globals.notifyStateChanged()
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // 3. Wallpaper load & shuffle
        val currentGif = sharedPrefs.getString("custom_gif_path", null)
        val wallpapersDir = File(filesDir, "wallpapers")
        val loadedCount = wallpapersDir.listFiles()?.size ?: 0
        if (currentGif != null && File(currentGif).exists()) {
            textGifStatus.text = if (loadedCount > 1) "$loadedCount Wallpapers" else "Custom Wallpaper"
            buttonClearGif.visibility = View.VISIBLE
        } else {
            textGifStatus.text = "Default Wallpaper"
            buttonClearGif.visibility = View.GONE
        }

        buttonPickGif.setOnClickListener {
            gifPickerLauncher.launch("image/*")
        }

        buttonClearGif.setOnClickListener {
            val file = File(filesDir, "custom_wallpaper.gif")
            if (file.exists()) file.delete()
            if (wallpapersDir.exists()) wallpapersDir.deleteRecursively()

            sharedPrefs.edit().remove("custom_gif_path").apply()
            Globals.customGifPath = ""
            Globals.notifyStateChanged()
            textGifStatus.text = "Default Wallpaper"
            buttonClearGif.visibility = View.GONE
            Toast.makeText(this, "Wallpaper Cleared", Toast.LENGTH_SHORT).show()
        }

        switchWallpaperShuffle.isChecked = sharedPrefs.getBoolean("wallpaper_shuffle_enabled", false)
        switchWallpaperShuffle.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("wallpaper_shuffle_enabled", isChecked).apply()
            Globals.wallpaperShuffleEnabled = isChecked
            Globals.notifyStateChanged()
        }

        // 4. 24-Hour Clock load
        switch24h.isChecked = sharedPrefs.getBoolean("is_24h", false)
        switch24h.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("is_24h", isChecked).apply()
            Globals.is24h = isChecked
            Globals.notifyStateChanged()
        }

        // 5. Auto Scroll load
        switchMarquee.isChecked = sharedPrefs.getBoolean("is_scrolling", true)
        switchMarquee.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("is_scrolling", isChecked).apply()
            Globals.marqueeInfinite = isChecked
            Globals.notifyStateChanged()
        }

        // 6. Master Text Size slider
        sliderTitleScale.value = sharedPrefs.getFloat("title_font_scale", 1.0f).coerceIn(0.5f, 2.5f)
        sliderTitleScale.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("title_font_scale", value).apply()
                Globals.titleFontScale = value
                Globals.notifyStateChanged()
            }
        }

        // 7. Advanced Layout Expand/Collapse
        headerAdvancedLayout.setOnClickListener {
            val isExpanded = containerAdvancedLayout.visibility == View.VISIBLE
            containerAdvancedLayout.visibility = if (isExpanded) View.GONE else View.VISIBLE
            iconAdvancedChevron.text = if (isExpanded) "▾" else "▴"
        }

        // 8. Downsampling / Quality Picker
        val savedDim = sharedPrefs.getInt("downsample_dim", 320)
        Globals.downsampleMaxDim = savedDim
        val dimIndex = downsampleValues.indexOf(savedDim).coerceAtLeast(1)
        textDownsamplingValue.text = "${downsampleLabels[dimIndex].substringBefore(" ")} >"

        tileDownsampling.setOnClickListener {
            val currentIndex = downsampleValues.indexOf(Globals.downsampleMaxDim).coerceAtLeast(1)
            MaterialAlertDialogBuilder(this)
                .setTitle("Image Quality")
                .setSingleChoiceItems(downsampleLabels, currentIndex) { dialog, which ->
                    val selectedDim = downsampleValues[which]
                    sharedPrefs.edit().putInt("downsample_dim", selectedDim).apply()
                    Globals.downsampleMaxDim = selectedDim
                    textDownsamplingValue.text = "${downsampleLabels[which].substringBefore(" ")} >"
                    Globals.notifyStateChanged()
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // 9. Advanced Sliders
        sliderSubScale.value = sharedPrefs.getFloat("sub_font_scale", 1.0f).coerceIn(0.5f, 2.5f)
        sliderSpacing.value = sharedPrefs.getFloat("line_spacing_scale", 4.0f).coerceIn(-10.0f, 20.0f)
        sliderMainOffsetX.value = sharedPrefs.getFloat("main_offset_x", 0.0f).coerceIn(-60.0f, 60.0f)
        sliderMainOffsetY.value = sharedPrefs.getFloat("main_offset_y", 0.0f).coerceIn(-60.0f, 60.0f)
        sliderSubOffsetX.value = sharedPrefs.getFloat("sub_offset_x", 0.0f).coerceIn(-60.0f, 60.0f)
        sliderSubOffsetY.value = sharedPrefs.getFloat("sub_offset_y", 0.0f).coerceIn(-60.0f, 60.0f)

        sliderSubScale.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("sub_font_scale", value).apply()
                Globals.subFontScale = value
                Globals.notifyStateChanged()
            }
        }
        sliderSpacing.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("line_spacing_scale", value).apply()
                Globals.lineSpacing = value
                Globals.notifyStateChanged()
            }
        }
        sliderMainOffsetX.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("main_offset_x", value).apply()
                Globals.mainOffsetX = value
                Globals.notifyStateChanged()
            }
        }
        sliderMainOffsetY.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("main_offset_y", value).apply()
                Globals.mainOffsetY = value
                Globals.notifyStateChanged()
            }
        }
        sliderSubOffsetX.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("sub_offset_x", value).apply()
                Globals.subOffsetX = value
                Globals.notifyStateChanged()
            }
        }
        sliderSubOffsetY.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                sharedPrefs.edit().putFloat("sub_offset_y", value).apply()
                Globals.subOffsetY = value
                Globals.notifyStateChanged()
            }
        }

        buttonReset.setOnClickListener {
            sliderTitleScale.value = 1.0f
            sliderSubScale.value = 1.0f
            sliderSpacing.value = 4.0f
            sliderMainOffsetX.value = 0.0f
            sliderMainOffsetY.value = 0.0f
            sliderSubOffsetX.value = 0.0f
            sliderSubOffsetY.value = 0.0f

            sharedPrefs.edit()
                .putFloat("title_font_scale", 1.0f)
                .putFloat("sub_font_scale", 1.0f)
                .putFloat("line_spacing_scale", 4.0f)
                .putFloat("main_offset_x", 0.0f)
                .putFloat("main_offset_y", 0.0f)
                .putFloat("sub_offset_x", 0.0f)
                .putFloat("sub_offset_y", 0.0f)
                .apply()

            Globals.titleFontScale = 1.0f
            Globals.subFontScale = 1.0f
            Globals.lineSpacing = 4.0f
            Globals.mainOffsetX = 0.0f
            Globals.mainOffsetY = 0.0f
            Globals.subOffsetX = 0.0f
            Globals.subOffsetY = 0.0f
            Globals.notifyStateChanged()
            Toast.makeText(this, "Clock layout reset", Toast.LENGTH_SHORT).show()
        }

        // ================== MUSIC SECTION ==================
        val cardMusicGroup = findViewById<MaterialCardView>(R.id.cardMusicGroup)
        switchMusicAlbumArt = findViewById(R.id.switchMusicAlbumArt)
        switchMusicPalette = findViewById(R.id.switchMusicPalette)
        switchMusicShowArtist = findViewById(R.id.switchMusicShowArtist)
        switchMusicMarquee = findViewById(R.id.switchMusicMarquee)
        val buttonMusicReset = findViewById<MaterialButton>(R.id.buttonMusicReset)

        attachCardFocusGlow(switchMusicAlbumArt, cardMusicGroup)
        attachCardFocusGlow(switchMusicPalette, cardMusicGroup)
        attachCardFocusGlow(switchMusicShowArtist, cardMusicGroup)
        attachCardFocusGlow(switchMusicMarquee, cardMusicGroup)

        switchMusicAlbumArt.isChecked = sharedPrefs.getBoolean("music_show_album_art", true)
        switchMusicPalette.isChecked = sharedPrefs.getBoolean("music_palette_colors", true)
        switchMusicShowArtist.isChecked = sharedPrefs.getBoolean("music_show_artist", true)
        switchMusicMarquee.isChecked = sharedPrefs.getBoolean("music_marquee_infinite", true)

        switchMusicAlbumArt.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("music_show_album_art", isChecked).apply()
            Globals.musicShowAlbumArt = isChecked
            Globals.notifyStateChanged()
        }
        switchMusicPalette.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("music_palette_colors", isChecked).apply()
            Globals.musicPaletteColors = isChecked
            Globals.notifyStateChanged()
        }
        switchMusicShowArtist.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("music_show_artist", isChecked).apply()
            Globals.musicShowArtist = isChecked
            Globals.notifyStateChanged()
        }
        switchMusicMarquee.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("music_marquee_infinite", isChecked).apply()
            Globals.musicMarqueeInfinite = isChecked
            Globals.notifyStateChanged()
        }

        buttonMusicReset.setOnClickListener {
            switchMusicAlbumArt.isChecked = true
            switchMusicPalette.isChecked = true
            switchMusicShowArtist.isChecked = true
            switchMusicMarquee.isChecked = true
            Toast.makeText(this, "Music settings reset", Toast.LENGTH_SHORT).show()
        }

        // ================== ALERTS SECTION ==================
        val cardAlertsGroup = findViewById<MaterialCardView>(R.id.cardAlertsGroup)
        switchAlertsEnabled = findViewById(R.id.switchAlertsEnabled)
        switchAlertsIgnoreOngoing = findViewById(R.id.switchAlertsIgnoreOngoing)
        sliderAlertTimeout = findViewById(R.id.sliderAlertTimeout)
        switchAlertsMarquee = findViewById(R.id.switchAlertsMarquee)
        val buttonManageApps = findViewById<MaterialButton>(R.id.buttonManageApps)
        val buttonAlertsReset = findViewById<MaterialButton>(R.id.buttonAlertsReset)

        attachCardFocusGlow(switchAlertsEnabled, cardAlertsGroup)
        attachCardFocusGlow(switchAlertsIgnoreOngoing, cardAlertsGroup)
        attachCardFocusGlow(sliderAlertTimeout, cardAlertsGroup)
        attachCardFocusGlow(switchAlertsMarquee, cardAlertsGroup)
        attachCardFocusGlow(buttonManageApps, cardAlertsGroup)

        switchAlertsEnabled.isChecked = sharedPrefs.getBoolean("show_notifications", true)
        switchAlertsIgnoreOngoing.isChecked = sharedPrefs.getBoolean("alert_ignore_ongoing", true)
        sliderAlertTimeout.value = sharedPrefs.getInt("alert_timeout_sec", 10).toFloat().coerceIn(5f, 60f)
        switchAlertsMarquee.isChecked = sharedPrefs.getBoolean("alert_marquee_infinite", true)

        switchAlertsEnabled.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("show_notifications", isChecked).apply()
            Globals.alertsEnabled = isChecked
        }
        switchAlertsIgnoreOngoing.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("alert_ignore_ongoing", isChecked).apply()
            Globals.alertIgnoreOngoing = isChecked
        }
        sliderAlertTimeout.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val sec = value.toInt()
                sharedPrefs.edit().putInt("alert_timeout_sec", sec).apply()
                Globals.alertTimeoutSec = sec
            }
        }
        switchAlertsMarquee.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("alert_marquee_infinite", isChecked).apply()
            Globals.alertMarqueeInfinite = isChecked
        }

        buttonManageApps.setOnClickListener {
            startActivity(Intent(this, AppFilterActivity::class.java))
        }

        buttonAlertsReset.setOnClickListener {
            switchAlertsEnabled.isChecked = true
            switchAlertsIgnoreOngoing.isChecked = true
            sliderAlertTimeout.value = 10f
            switchAlertsMarquee.isChecked = true
            sharedPrefs.edit()
                .putBoolean("show_notifications", true)
                .putBoolean("alert_ignore_ongoing", true)
                .putInt("alert_timeout_sec", 10)
                .putBoolean("alert_marquee_infinite", true)
                .apply()
            Globals.alertsEnabled = true
            Globals.alertIgnoreOngoing = true
            Globals.alertTimeoutSec = 10
            Globals.alertMarqueeInfinite = true
            Toast.makeText(this, "Alerts settings reset", Toast.LENGTH_SHORT).show()
        }
    }
}
