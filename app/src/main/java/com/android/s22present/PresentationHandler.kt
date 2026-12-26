package com.android.s22present

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.palette.graphics.Palette
import com.android.s22present.data.PresetStore
import com.android.s22present.mochi.QgifDrawableView
import com.android.s22present.ui.FontHelper
import com.android.s22present.ui.SmoothMarqueeTextView
import java.io.File

class PresentationHandler(context: Context, display: Display?) : Presentation(context, display) {

    private lateinit var textClock: TextClock
    private lateinit var textBattery: TextView
    private lateinit var textCenter: SmoothMarqueeTextView
    private lateinit var textSub: SmoothMarqueeTextView
    private lateinit var textNotifBanner: SmoothMarqueeTextView
    private lateinit var imageViewBackground: ImageView
    private lateinit var qgifViewBackground: QgifDrawableView
    private lateinit var overlayView: View

    private var gifDrawable: AnimatedImageDrawable? = null
    private var lastLoadedGifPath: String = "__init__"

    private val stateListener: () -> Unit = {
        val root = findViewById<View>(android.R.id.content)
        root?.post { updateUI() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.presentation)

        textClock = findViewById(R.id.textClock)
        textBattery = findViewById(R.id.textBattery)
        textCenter = findViewById(R.id.textCenter)
        textSub = findViewById(R.id.textSub)
        textNotifBanner = findViewById(R.id.textNotifBanner)
        imageViewBackground = findViewById(R.id.imageViewBackground)
        qgifViewBackground = findViewById(R.id.qgifViewBackground)
        overlayView = findViewById(R.id.overlay)

        PresetStore.syncToGlobals(context)
        updateUI()
        Log.i("S22PresHandlerInit", "Presentation displayed")
    }

    override fun onStart() {
        super.onStart()
        Globals.addListener(stateListener)
        PresetStore.syncToGlobals(context)
        updateUI()
        gifDrawable?.start()
        if (qgifViewBackground.visibility == View.VISIBLE) {
            qgifViewBackground.start()
        }
    }

    override fun onStop() {
        Globals.removeListener(stateListener)
        gifDrawable?.stop()
        qgifViewBackground.pause()
        super.onStop()
    }

    override fun onDetachedFromWindow() {
        Globals.removeListener(stateListener)
        gifDrawable?.stop()
        qgifViewBackground.pause()
        super.onDetachedFromWindow()
    }

    private fun updateUI() {
        applyTypographyAndOffsets()

        // 1. Incoming / Active Call Mode
        if (Globals.isCallActive) {
            showWallpaperLayer()
            textClock.visibility = View.GONE
            textBattery.visibility = View.GONE
            textNotifBanner.visibility = View.GONE
            textNotifBanner.isSelected = false
            textCenter.visibility = View.VISIBLE
            textSub.visibility = View.VISIBLE

            val callTypeTitle = when {
                Globals.callSubtitle.contains("WhatsApp", ignoreCase = true) -> {
                    if (Globals.callSubtitle.contains("Video", ignoreCase = true)) "WhatsApp Video" else "WhatsApp"
                }
                Globals.callSubtitle.contains("Missed", ignoreCase = true) -> "Missed Call"
                else -> "Incoming"
            }

            textCenter.text = callTypeTitle
            textSub.text = Globals.callerName.ifEmpty { "Unknown" }

            val titleColor = when {
                callTypeTitle.contains("WhatsApp", ignoreCase = true) -> Color.parseColor("#69F0AE")
                callTypeTitle.contains("Missed", ignoreCase = true) -> Color.parseColor("#FF8A80")
                else -> Color.parseColor("#80D8FF")
            }
            textCenter.setTextColor(titleColor)
            textSub.setTextColor(Color.WHITE)
            textCenter.translationY = 0f
            textSub.translationY = 0f
            textCenter.autoScrollEnabled = true
            textSub.autoScrollEnabled = true
            return
        }

        // 2. Music Walkman Mode
        if (Globals.musicPlaying) {
            val coverPx = 128f * context.resources.displayMetrics.density
            qgifViewBackground.pause()
            qgifViewBackground.visibility = View.GONE
            imageViewBackground.visibility = View.VISIBLE
            overlayView.visibility = View.VISIBLE
            overlayView.alpha = (Globals.overlayShadowAlpha / 100f).coerceIn(0f, 1f)
            textClock.visibility = View.GONE
            textBattery.visibility = View.GONE
            textNotifBanner.visibility = View.GONE
            textNotifBanner.autoScrollEnabled = false
            textCenter.visibility = View.VISIBLE

            val newTitle = Globals.musicTitle.ifEmpty { "Playing Music" }
            if (textCenter.text.toString() != newTitle) {
                textCenter.text = newTitle
            }
            if (textSub.text.toString() != Globals.musicArtist) {
                textSub.text = Globals.musicArtist
            }
            textSub.visibility = if (Globals.musicShowArtist && Globals.musicArtist.isNotEmpty()) View.VISIBLE else View.GONE

            textCenter.translationY = coverPx * (Globals.musicTitleOffsetDp / 128f)
            textSub.translationY = coverPx * (Globals.musicArtistOffsetDp / 128f)
            textCenter.autoScrollEnabled = Globals.musicMarqueeInfinite
            textSub.autoScrollEnabled = Globals.musicMarqueeInfinite

            // Always apply immediate fallback text colors so title is visible before Palette finishes
            textCenter.setTextColor(Globals.musicCustomTitleColor)
            textSub.setTextColor(Globals.musicCustomArtistColor)

            if (Globals.musicShowAlbumArt && Globals.musicArtwork != null) {
                imageViewBackground.setImageBitmap(Globals.musicArtwork)
                gifDrawable?.stop()
                lastLoadedGifPath = "__artwork__"
            } else {
                loadDefaultBackground()
            }

            if (Globals.musicPaletteColors && Globals.musicArtwork != null) {
                Palette.from(Globals.musicArtwork!!).generate { palette ->
                    if (palette != null && Globals.musicPlaying) {
                        textCenter.setTextColor(palette.getLightVibrantColor(Globals.musicCustomTitleColor))
                        textSub.setTextColor(palette.getLightMutedColor(Globals.musicCustomArtistColor))
                    }
                }
            }
            return
        }

        textCenter.visibility = View.GONE
        textCenter.isSelected = false
        textSub.visibility = View.GONE
        textSub.isSelected = false

        // Battery badge
        if (Globals.showBattery) {
            val pct = Globals.batteryLevel.coerceIn(0, 100)
            textBattery.text = if (Globals.isCharging) "⚡$pct%" else "$pct%"
            textBattery.visibility = View.VISIBLE
            textBattery.setTextColor(
                if (Globals.coverMode == PresetStore.MODE_MOCHI) Globals.mochiTintColor else Color.parseColor("#E6FFFFFF")
            )
        } else {
            textBattery.visibility = View.GONE
        }

        val density = context.resources.displayMetrics.density

        // 3. Dasai Mochi .qgif Mode
        if (Globals.coverMode == PresetStore.MODE_MOCHI) {
            gifDrawable?.stop()
            imageViewBackground.visibility = View.GONE
            overlayView.visibility = View.GONE

            qgifViewBackground.visibility = View.VISIBLE
            qgifViewBackground.setTintColor(Globals.mochiTintColor)
            qgifViewBackground.setSpeedMultiplier(Globals.mochiSpeed)

            if (Globals.mochiShowClock) {
                val clockAtTop = Globals.mochiClockPosition == "top"
                val hasNotif = Globals.showNotifications && Globals.currentNotification.isNotEmpty()
                qgifViewBackground.setVerticalAlign(
                    if (clockAtTop) QgifDrawableView.VerticalAlign.BOTTOM else QgifDrawableView.VerticalAlign.TOP
                )
                textClock.visibility = View.VISIBLE
                textClock.setTextColor(Globals.mochiTintColor)
                textClock.textSize = 14f * Globals.titleFontScale.coerceIn(0.7f, 1.4f)
                val lp = textClock.layoutParams as FrameLayout.LayoutParams
                lp.gravity = (if (clockAtTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                val coverPx = 128f * density
                val restingMarginPx = (coverPx * 0.22f).toInt()
                val notifMarginPx = (coverPx * 0.16f).toInt()
                lp.topMargin = if (clockAtTop) restingMarginPx else 0
                lp.bottomMargin = if (clockAtTop) 0 else if (hasNotif) notifMarginPx else restingMarginPx
                textClock.layoutParams = lp
                val fineOffsetPx = coverPx * (Globals.mochiClockOffsetDp / 128f)
                val notifShiftPx = if (!clockAtTop && hasNotif) (coverPx * 0.04f) else 0f
                textClock.animate().translationY(fineOffsetPx + notifShiftPx).setDuration(180).start()
            } else {
                qgifViewBackground.setVerticalAlign(QgifDrawableView.VerticalAlign.CENTER)
                textClock.visibility = View.GONE
            }

            qgifViewBackground.setQgifAsset(Globals.activeQgifName, autoPlay = true)
            updateNotificationBanner(Globals.mochiTintColor)
            return
        }

        // 4. Image / GIF Wallpaper + Native Classic TextClock (Top / Center / Bottom)
        showWallpaperLayer()
        textClock.animate().cancel()
        textClock.translationY = (128f * density) * (Globals.mediaClockOffsetDp / 128f)
        textClock.visibility = View.VISIBLE
        textClock.setTextColor(Globals.clockColor)
        textClock.textSize = 18f * Globals.titleFontScale.coerceIn(0.6f, 1.8f)
        val lp = textClock.layoutParams as FrameLayout.LayoutParams
        val vGrav = when (Globals.clockPosition) {
            "top" -> Gravity.TOP
            "bottom" -> Gravity.BOTTOM
            else -> Gravity.CENTER_VERTICAL
        }
        lp.gravity = vGrav or Gravity.CENTER_HORIZONTAL
        lp.topMargin = if (Globals.clockPosition == "top") (14 * density).toInt() else 0
        lp.bottomMargin = if (Globals.clockPosition == "bottom") (12 * density).toInt() else 0
        textClock.layoutParams = lp

        updateNotificationBanner(Color.parseColor("#F2F2F7"))
    }

    private fun updateNotificationBanner(textColor: Int) {
        if (Globals.showNotifications && Globals.currentNotification.isNotEmpty()) {
            if (textNotifBanner.text.toString() != Globals.currentNotification) {
                textNotifBanner.text = Globals.currentNotification
            }
            textNotifBanner.setTextColor(textColor)
            textNotifBanner.visibility = View.VISIBLE
            textNotifBanner.autoScrollEnabled = Globals.alertMarqueeInfinite
        } else {
            textNotifBanner.visibility = View.GONE
            textNotifBanner.autoScrollEnabled = false
        }
    }

    private fun showWallpaperLayer() {
        qgifViewBackground.pause()
        qgifViewBackground.visibility = View.GONE
        imageViewBackground.visibility = View.VISIBLE
        overlayView.visibility = View.VISIBLE
        overlayView.alpha = (Globals.overlayShadowAlpha / 100f).coerceIn(0f, 1f)
        loadDefaultBackground()
    }

    private fun loadDefaultBackground() {
        val targetPath = Globals.customGifPath
        if (targetPath == lastLoadedGifPath) {
            gifDrawable?.start()
            return
        }
        lastLoadedGifPath = targetPath

        if (targetPath.isNotEmpty()) {
            val gifFile = File(targetPath)
            if (gifFile.exists()) {
                try {
                    val source = ImageDecoder.createSource(gifFile)
                    val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val maxDim = Globals.downsampleMaxDim
                        val size = info.size
                        if (maxDim > 0 && (size.width > maxDim || size.height > maxDim)) {
                            val scale = Math.min(maxDim.toFloat() / size.width, maxDim.toFloat() / size.height)
                            decoder.setTargetSize((size.width * scale).toInt(), (size.height * scale).toInt())
                        }
                    }
                    imageViewBackground.setImageDrawable(drawable)
                    if (drawable is AnimatedImageDrawable) {
                        gifDrawable = drawable
                        drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                        drawable.start()
                    } else {
                        gifDrawable?.stop()
                        gifDrawable = null
                    }
                    return
                } catch (e: Exception) {
                    Log.e("S22PresHandler", "Error loading custom GIF", e)
                }
            }
        }
        imageViewBackground.setImageResource(R.drawable.moto_razr_v3_wallpaper_by_willcomb_d12rdmr_fullview)
        gifDrawable?.stop()
        gifDrawable = null
    }

    private fun applyTypographyAndOffsets() {
        val selectedFont = FontHelper.resolveFont(context, Globals.font)
        textClock.typeface = selectedFont
        textCenter.typeface = selectedFont
        textSub.typeface = selectedFont
        textNotifBanner.typeface = selectedFont

        val fmt = if (Globals.is24h) "HH:mm" else "h:mm a"
        if (textClock.format12Hour != fmt) textClock.format12Hour = fmt
        if (textClock.format24Hour != fmt) textClock.format24Hour = fmt

        val density = context.resources.displayMetrics.density
        val spacingPx = (Globals.lineSpacing * density).toInt()
        val lp = textSub.layoutParams as LinearLayout.LayoutParams
        if (lp.topMargin != spacingPx) {
            lp.topMargin = spacingPx
            textSub.layoutParams = lp
        }

        textCenter.textSize = 16f * Globals.titleFontScale
        textSub.textSize = 10f * Globals.subFontScale
    }
}
