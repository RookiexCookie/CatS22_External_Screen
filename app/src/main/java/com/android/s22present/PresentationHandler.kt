package com.android.s22present

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.palette.graphics.Palette
import java.io.File
import kotlin.random.Random

class PresentationHandler(context: Context, display: Display?) : Presentation(context, display) {

    private lateinit var textClock: TextClock
    private lateinit var textCenter: TextView
    private lateinit var textSub: TextView
    private lateinit var imageViewBackground: ImageView

    private var gifDrawable: AnimatedImageDrawable? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopGifRunnable = Runnable { gifDrawable?.stop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.presentation)

        textClock = findViewById(R.id.textClock)
        textCenter = findViewById(R.id.textCenter)
        textSub = findViewById(R.id.textSub)
        imageViewBackground = findViewById(R.id.imageViewBackground)

        applySelectedFont()

        Globals.onStateChanged = {
            findViewById<View>(android.R.id.content).post {
                updateUI()
            }
        }

        updateUI()
        Log.i("S22PresHandlerInit", "Presentation displayed")
    }

    override fun onStart() {
        super.onStart()
        // Rotate random wallpaper on wake if shuffle is enabled
        if (Globals.wallpaperShuffleEnabled) {
            rotateShuffleWallpaper()
        }
        gifDrawable?.start()
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(stopGifRunnable)
        gifDrawable?.stop()
        if (Globals.onStateChanged != null) {
            Globals.onStateChanged = null
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(stopGifRunnable)
        gifDrawable?.stop()
        if (Globals.onStateChanged != null) {
            Globals.onStateChanged = null
        }
    }

    private fun rotateShuffleWallpaper() {
        try {
            val wallpapersDir = File(context.filesDir, "wallpapers")
            if (wallpapersDir.exists() && wallpapersDir.isDirectory) {
                val files = wallpapersDir.listFiles { f ->
                    val ext = f.extension.lowercase()
                    ext == "gif" || ext == "png" || ext == "jpg" || ext == "jpeg" || ext == "webp"
                }
                if (!files.isNullOrEmpty()) {
                    val randomFile = files[Random.nextInt(files.size)]
                    Globals.customGifPath = randomFile.absolutePath
                    val sharedPrefs = context.getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
                    sharedPrefs.edit().putString("custom_gif_path", randomFile.absolutePath).apply()
                }
            }
        } catch (e: Exception) {
            Log.e("S22PresHandler", "Error rotating wallpaper", e)
        }
    }

    private fun updateUI() {
        applySelectedFont()
        if (Globals.musicPlaying) {
            // Walkman Mode
            textClock.visibility = View.GONE
            textCenter.visibility = View.VISIBLE
            
            val repeatLimit = if (Globals.musicMarqueeInfinite) -1 else 1
            textCenter.marqueeRepeatLimit = repeatLimit
            textSub.marqueeRepeatLimit = repeatLimit
            
            textCenter.isSelected = true
            textSub.isSelected = true
            
            textCenter.text = Globals.musicTitle.ifEmpty { "Playing Music" }
            textSub.text = Globals.musicArtist
            textSub.visibility = if (Globals.musicShowArtist && Globals.musicArtist.isNotEmpty()) View.VISIBLE else View.GONE

            if (Globals.musicShowAlbumArt && Globals.musicArtwork != null) {
                imageViewBackground.setImageBitmap(Globals.musicArtwork)
                gifDrawable?.stop()
            } else {
                loadDefaultBackground()
            }

            if (Globals.musicPaletteColors && Globals.musicArtwork != null) {
                Palette.from(Globals.musicArtwork!!).generate { palette ->
                    if (palette != null) {
                        val primaryTextColor = palette.getLightVibrantColor(Color.WHITE)
                        val secondaryTextColor = palette.getLightMutedColor(Color.LTGRAY)

                        textCenter.setTextColor(primaryTextColor)
                        textSub.setTextColor(secondaryTextColor)
                    }
                }
            } else {
                textCenter.setTextColor(Color.WHITE)
                textSub.setTextColor(Color.LTGRAY)
            }
        } else {
            // Normal Clock Mode
            textClock.visibility = View.VISIBLE
            textCenter.visibility = View.GONE
            
            textCenter.isSelected = false
            textSub.isSelected = false
            
            if (Globals.showNotifications && Globals.currentNotification.isNotEmpty()) {
                textSub.text = Globals.currentNotification
                textSub.visibility = View.VISIBLE
                
                val repeatLimit = if (Globals.alertMarqueeInfinite) -1 else 1
                textSub.marqueeRepeatLimit = repeatLimit
                textSub.isSelected = true
            } else {
                textSub.visibility = View.GONE
                textSub.isSelected = false
            }

            loadDefaultBackground()
            textClock.setTextColor(Color.WHITE)
            textSub.setTextColor(Color.LTGRAY)
        }
    }

    private fun loadDefaultBackground() {
        if (Globals.customGifPath.isNotEmpty()) {
            val gifFile = File(Globals.customGifPath)
            if (gifFile.exists()) {
                try {
                    val source = ImageDecoder.createSource(gifFile)
                    val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val maxDim = Globals.downsampleMaxDim
                        val size = info.size
                        if (maxDim > 0 && (size.width > maxDim || size.height > maxDim)) {
                            val scale = java.lang.Math.min(maxDim.toFloat() / size.width, maxDim.toFloat() / size.height)
                            val newWidth = (size.width * scale).toInt()
                            val newHeight = (size.height * scale).toInt()
                            decoder.setTargetSize(newWidth, newHeight)
                        }
                    }
                    imageViewBackground.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        gifDrawable = drawable
                        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        drawable.start()
                    }
                    return
                } catch (e: Exception) {
                    Log.e("S22PresHandler", "Error loading custom GIF", e)
                }
            }
        }
        // Fallback
        imageViewBackground.setImageResource(R.drawable.moto_razr_v3_wallpaper_by_willcomb_d12rdmr_fullview)
        gifDrawable?.stop()
        gifDrawable = null
    }

    private fun applySelectedFont() {
        val selectedFont = when (Globals.font) {
            "1" -> try { context.resources.getFont(R.font.vt323) } catch (e: Exception) { Typeface.DEFAULT }
            "2" -> try { context.resources.getFont(R.font.press_start_2p) } catch (e: Exception) { Typeface.DEFAULT }
            "3" -> try { context.resources.getFont(R.font.silkscreen) } catch (e: Exception) { Typeface.DEFAULT }
            "4" -> try { context.resources.getFont(R.font.pixelify_sans) } catch (e: Exception) { Typeface.DEFAULT }
            "5" -> try { context.resources.getFont(R.font.dseg7) } catch (e: Exception) { Typeface.DEFAULT }
            "6" -> try { context.resources.getFont(R.font.dotgothic16) } catch (e: Exception) { Typeface.DEFAULT }
            "7" -> try { context.resources.getFont(R.font.sharetechmono) } catch (e: Exception) { Typeface.DEFAULT }
            else -> Typeface.DEFAULT
        }

        val sharedPrefs = context.getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        val is24h = sharedPrefs.getBoolean("is_24h", false)
        textClock.format12Hour = if (is24h) "HH:mm" else "h:mm a"
        textClock.format24Hour = if (is24h) "HH:mm" else "h:mm a"

        textClock.typeface = selectedFont
        textCenter.typeface = selectedFont
        textSub.typeface = selectedFont
        
        val displayMetrics = context.resources.displayMetrics
        val density = displayMetrics.density
        val spacingPx = (Globals.lineSpacing * density).toInt()
        
        val layoutParams = textSub.layoutParams as LinearLayout.LayoutParams
        layoutParams.setMargins(layoutParams.leftMargin, spacingPx, layoutParams.rightMargin, layoutParams.bottomMargin)
        textSub.layoutParams = layoutParams

        textClock.textSize = 22f * Globals.titleFontScale
        textCenter.textSize = 22f * Globals.titleFontScale
        textSub.textSize = 14f * Globals.subFontScale

        textClock.translationX = Globals.mainOffsetX * density
        textClock.translationY = Globals.mainOffsetY * density

        textCenter.translationX = Globals.mainOffsetX * density
        textCenter.translationY = Globals.mainOffsetY * density

        textSub.translationX = Globals.subOffsetX * density
        textSub.translationY = Globals.subOffsetY * density
    }
}
