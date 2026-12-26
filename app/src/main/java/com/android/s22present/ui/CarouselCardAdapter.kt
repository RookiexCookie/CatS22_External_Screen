package com.android.s22present.ui

import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.android.s22present.Globals
import com.android.s22present.R
import com.android.s22present.data.WallpaperPreset
import com.android.s22present.mochi.QgifDrawableView
import com.google.android.material.card.MaterialCardView
import java.io.File
import java.util.concurrent.Executors

sealed class CarouselItem {
    data class Wallpaper(val preset: WallpaperPreset, var isActive: Boolean) : CarouselItem()
    object AddWallpaper : CarouselItem()
    data class Mochi(val fileName: String, val displayName: String, var isActive: Boolean, val isImported: Boolean = false) : CarouselItem()
    object AddMochi : CarouselItem()
}

class CarouselCardAdapter(
    private val onItemClick: (position: Int, item: CarouselItem) -> Unit
) : RecyclerView.Adapter<CarouselCardAdapter.CardViewHolder>() {

    companion object {
        const val PAYLOAD_ACTIVE_ONLY = "active"
        const val PAYLOAD_STYLE_ONLY = "style"
        const val PAYLOAD_PLAYBACK_ONLY = "playback"

        private val wallpaperExecutor = Executors.newFixedThreadPool(2)
        private val mainHandler = Handler(Looper.getMainLooper())
        private val wallpaperCache = LruCache<String, Drawable>(8)
    }

    private var items: List<CarouselItem> = emptyList()
    private var centeredPosition: Int = 0
    private var playbackPaused: Boolean = false
    private var attachedRecyclerView: RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        attachedRecyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun submitList(newItems: List<CarouselItem>, activeCenter: Int = 0) {
        items = newItems
        centeredPosition = activeCenter
        notifyDataSetChanged()
    }

    fun setCenteredPosition(pos: Int) {
        if (centeredPosition == pos) return
        val prev = centeredPosition
        centeredPosition = pos
        safeNotifyChanged(prev, PAYLOAD_PLAYBACK_ONLY)
        safeNotifyChanged(pos, PAYLOAD_PLAYBACK_ONLY)
    }

    fun setScrollingPaused(paused: Boolean) {
        if (playbackPaused == paused) return
        playbackPaused = paused
        safeNotifyChanged(centeredPosition, PAYLOAD_PLAYBACK_ONLY)
    }

    /**
     * Updates active border/badge in-place with ZERO notifyDataSetChanged() or ViewPager2 offset glitches!
     */
    fun updateActiveId(activeId: String?) {
        items.forEachIndexed { idx, item ->
            val shouldBeActive = when (item) {
                is CarouselItem.Wallpaper -> activeId != null && item.preset.id == activeId
                is CarouselItem.Mochi -> activeId != null && item.fileName.equals(activeId, ignoreCase = true)
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> false
            }
            val changed = when (item) {
                is CarouselItem.Wallpaper -> {
                    val c = item.isActive != shouldBeActive
                    item.isActive = shouldBeActive
                    c
                }
                is CarouselItem.Mochi -> {
                    val c = item.isActive != shouldBeActive
                    item.isActive = shouldBeActive
                    c
                }
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> false
            }
            if (changed) {
                safeNotifyChanged(idx, PAYLOAD_ACTIVE_ONLY)
            }
        }
    }

    fun refreshStylesInPlace() {
        for (i in items.indices) {
            safeNotifyChanged(i, PAYLOAD_STYLE_ONLY)
        }
    }

    private fun safeNotifyChanged(position: Int, payload: Any) {
        if (position !in items.indices) return
        val rv = attachedRecyclerView
        if (rv == null || rv.isComputingLayout) {
            rv?.post {
                if (position in items.indices) notifyItemChanged(position, payload)
            }
        } else {
            notifyItemChanged(position, payload)
        }
    }

    fun getItemAt(pos: Int): CarouselItem? = items.getOrNull(pos)

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_carousel_card, parent, false)
        return CardViewHolder(view)
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int) {
        val item = items[position]
        val shouldAnimate = (position == centeredPosition) && !playbackPaused
        holder.bindFull(item, position == centeredPosition, shouldAnimate) {
            onItemClick(position, item)
        }
    }

    override fun onBindViewHolder(holder: CardViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        val item = items[position]
        val isCentered = position == centeredPosition
        val shouldAnimate = isCentered && !playbackPaused
        for (p in payloads) {
            when (p) {
                PAYLOAD_ACTIVE_ONLY -> holder.updateActiveBorder(item, isCentered)
                PAYLOAD_STYLE_ONLY -> holder.updateStyles(item)
                PAYLOAD_PLAYBACK_ONLY -> {
                    holder.updateActiveBorder(item, isCentered)
                    holder.updatePlayback(item, shouldAnimate)
                }
            }
        }
    }

    override fun onViewRecycled(holder: CardViewHolder) {
        super.onViewRecycled(holder)
        holder.cleanup()
    }

    class CardViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val card: MaterialCardView = itemView.findViewById(R.id.cardCarouselItem)
        private val imgBg: ImageView = itemView.findViewById(R.id.imgCardBg)
        private val qgifView: QgifDrawableView = itemView.findViewById(R.id.qgifCardView)
        private val overlay: View = itemView.findViewById(R.id.viewCardOverlay)
        private val textBattery: TextView = itemView.findViewById(R.id.textCardBattery)
        private val clockPreview: TextClock = itemView.findViewById(R.id.clockCardPreview)
        private val layoutAdd: LinearLayout = itemView.findViewById(R.id.layoutAddCard)
        private val badgeActive: TextView = itemView.findViewById(R.id.badgeActive)

        private var gifDrawable: AnimatedImageDrawable? = null
        private var boundPathTag: String = ""

        fun bindFull(item: CarouselItem, isCentered: Boolean, animate: Boolean, onClick: () -> Unit) {
            cleanup()
            card.setOnClickListener { onClick() }

            when (item) {
                is CarouselItem.Wallpaper -> {
                    layoutAdd.visibility = View.GONE
                    qgifView.visibility = View.GONE
                    imgBg.visibility = View.VISIBLE
                    overlay.visibility = View.VISIBLE
                    loadWallpaperAsync(item.preset.filePath, animate)
                }
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> {
                    qgifView.visibility = View.GONE
                    imgBg.visibility = View.GONE
                    overlay.visibility = View.GONE
                    clockPreview.visibility = View.GONE
                    textBattery.visibility = View.GONE
                    badgeActive.visibility = View.GONE
                    layoutAdd.visibility = View.VISIBLE
                    val labelView = layoutAdd.getChildAt(1) as? TextView
                    labelView?.text = if (item is CarouselItem.AddMochi) "Mochi Library" else "Add Image / GIF"
                }
                is CarouselItem.Mochi -> {
                    layoutAdd.visibility = View.GONE
                    imgBg.visibility = View.GONE
                    overlay.visibility = View.GONE
                    qgifView.visibility = View.VISIBLE
                    qgifView.setQgifAsset(item.fileName, autoPlay = animate)
                    if (!animate) qgifView.pause()
                }
            }
            updateStyles(item)
            updateActiveBorder(item, isCentered)
        }

        fun updateStyles(item: CarouselItem) {
            val ctx = itemView.context
            val density = ctx.resources.displayMetrics.density
            val selectedFont = FontHelper.resolveFont(ctx, Globals.font)
            val fmt = if (Globals.is24h) "HH:mm" else "h:mm a"

            when (item) {
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> return
                is CarouselItem.Wallpaper -> {
                    clockPreview.visibility = View.VISIBLE
                    clockPreview.typeface = selectedFont
                    clockPreview.format12Hour = fmt
                    clockPreview.format24Hour = fmt
                    clockPreview.setTextColor(Globals.clockColor)
                    val px = (210f * density) * (18f / 128f) * Globals.titleFontScale.coerceIn(0.6f, 1.8f)
                    clockPreview.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                    val lp = clockPreview.layoutParams as FrameLayout.LayoutParams
                    val vGrav = when (Globals.clockPosition) {
                        "top" -> Gravity.TOP
                        "bottom" -> Gravity.BOTTOM
                        else -> Gravity.CENTER_VERTICAL
                    }
                    lp.gravity = vGrav or Gravity.CENTER_HORIZONTAL
                    lp.topMargin = if (Globals.clockPosition == "top") (24 * density).toInt() else 0
                    lp.bottomMargin = if (Globals.clockPosition == "bottom") (18 * density).toInt() else 0
                    clockPreview.layoutParams = lp
                    clockPreview.translationY = (210f * density) * (Globals.mediaClockOffsetDp / 128f)

                    if (Globals.showBattery) {
                        val pct = Globals.batteryLevel.coerceIn(0, 100)
                        textBattery.text = if (Globals.isCharging) "⚡$pct%" else "$pct%"
                        textBattery.setTextColor(Color.parseColor("#E6FFFFFF"))
                        textBattery.visibility = View.VISIBLE
                    } else {
                        textBattery.visibility = View.GONE
                    }
                }
                is CarouselItem.Mochi -> {
                    qgifView.setTintColor(Globals.mochiTintColor)
                    qgifView.setSpeedMultiplier(Globals.mochiSpeed)
                    if (Globals.mochiShowClock) {
                        val clockAtTop = Globals.mochiClockPosition == "top"
                        qgifView.setVerticalAlign(
                            if (clockAtTop) QgifDrawableView.VerticalAlign.BOTTOM else QgifDrawableView.VerticalAlign.TOP
                        )
                        clockPreview.visibility = View.VISIBLE
                        clockPreview.typeface = selectedFont
                        clockPreview.format12Hour = fmt
                        clockPreview.format24Hour = fmt
                        clockPreview.setTextColor(Globals.mochiTintColor)
                        val px = (210f * density) * (14f / 128f) * Globals.titleFontScale.coerceIn(0.7f, 1.4f)
                        clockPreview.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                        val lp = clockPreview.layoutParams as FrameLayout.LayoutParams
                        lp.gravity = (if (clockAtTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                        val tightMarginPx = (210f * density * 0.22f).toInt()
                        lp.topMargin = if (clockAtTop) tightMarginPx else 0
                        lp.bottomMargin = if (clockAtTop) 0 else tightMarginPx
                        clockPreview.layoutParams = lp
                        clockPreview.translationY = (210f * density) * (Globals.mochiClockOffsetDp / 128f)
                    } else {
                        qgifView.setVerticalAlign(QgifDrawableView.VerticalAlign.CENTER)
                        clockPreview.visibility = View.GONE
                    }

                    if (Globals.showBattery) {
                        val pct = Globals.batteryLevel.coerceIn(0, 100)
                        textBattery.text = if (Globals.isCharging) "⚡$pct%" else "$pct%"
                        textBattery.setTextColor(Globals.mochiTintColor)
                        textBattery.visibility = View.VISIBLE
                    } else {
                        textBattery.visibility = View.GONE
                    }
                }
            }
        }

        fun updateActiveBorder(item: CarouselItem, isCentered: Boolean) {
            val density = itemView.context.resources.displayMetrics.density
            val isActive = when (item) {
                is CarouselItem.Wallpaper -> item.isActive
                is CarouselItem.Mochi -> item.isActive
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> false
            }
            badgeActive.visibility = if (isActive) View.VISIBLE else View.GONE
            when {
                isActive -> {
                    card.strokeColor = Color.parseColor("#FFFFFF")
                    card.strokeWidth = (2.5f * density).toInt()
                }
                isCentered -> {
                    card.strokeColor = Color.parseColor("#5C5C70")
                    card.strokeWidth = (1.5f * density).toInt()
                }
                else -> {
                    card.strokeColor = Color.parseColor("#242430")
                    card.strokeWidth = (1f * density).toInt()
                }
            }
        }

        fun updatePlayback(item: CarouselItem, animate: Boolean) {
            when (item) {
                is CarouselItem.Mochi -> {
                    qgifView.setQgifAsset(item.fileName, autoPlay = animate)
                    if (animate) qgifView.start() else qgifView.pause()
                }
                is CarouselItem.Wallpaper -> {
                    if (animate) gifDrawable?.start() else gifDrawable?.stop()
                }
                is CarouselItem.AddWallpaper, is CarouselItem.AddMochi -> {}
            }
        }

        private fun loadWallpaperAsync(path: String, animate: Boolean) {
            boundPathTag = path
            if (path.isEmpty()) {
                imgBg.setImageResource(R.drawable.moto_razr_v3_wallpaper_by_willcomb_d12rdmr_fullview)
                return
            }

            wallpaperCache.get(path)?.let { cached ->
                applyLoadedDrawable(cached, animate)
                return
            }

            imgBg.setImageResource(R.drawable.moto_razr_v3_wallpaper_by_willcomb_d12rdmr_fullview)
            wallpaperExecutor.execute {
                val file = File(path)
                if (!file.exists()) return@execute
                val decoded = try {
                    val source = ImageDecoder.createSource(file)
                    ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                        val maxDim = 256
                        val size = info.size
                        if (size.width > maxDim || size.height > maxDim) {
                            val scale = Math.min(maxDim.toFloat() / size.width, maxDim.toFloat() / size.height)
                            decoder.setTargetSize((size.width * scale).toInt(), (size.height * scale).toInt())
                        }
                    }
                } catch (_: Exception) {
                    null
                } ?: return@execute

                wallpaperCache.put(path, decoded)
                mainHandler.post {
                    if (boundPathTag == path) {
                        applyLoadedDrawable(decoded, animate)
                    }
                }
            }
        }

        private fun applyLoadedDrawable(drawable: Drawable, animate: Boolean) {
            imgBg.setImageDrawable(drawable)
            if (drawable is AnimatedImageDrawable) {
                gifDrawable = drawable
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                if (animate) drawable.start() else drawable.stop()
            } else {
                gifDrawable?.stop()
                gifDrawable = null
            }
        }

        fun cleanup() {
            boundPathTag = "__recycled__"
            gifDrawable?.stop()
            gifDrawable = null
            qgifView.pause()
        }
    }
}
