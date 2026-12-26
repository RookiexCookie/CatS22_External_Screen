package com.android.s22present.mochi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.View
import java.util.concurrent.Executors

/**
 * Lightweight hardware-friendly View that plays real QBIT / Dasai Mochi .qgif animations
 * with async background decoding and zero per-frame bitmap allocations.
 */
class QgifDrawableView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private val decodeExecutor = Executors.newFixedThreadPool(2)
    }

    enum class VerticalAlign { CENTER, TOP, BOTTOM }

    private var animation: QgifAnimation? = null
    @Volatile private var currentAssetName: String? = null
    private var frameBitmap: Bitmap? = null
    private var pixelBuffer: IntArray = IntArray(0)
    private var currentFrameIndex = 0
    private var isPlaying = false
    private var shouldPlay = true
    private var tintColor: Int = Color.WHITE
    private var bgColor: Int = Color.BLACK
    private var speedMultiplier: Float = 1.0f
    private var verticalAlign: VerticalAlign = VerticalAlign.CENTER

    private val srcRect = Rect()
    private val dstRect = RectF()
    private val bitmapPaint = Paint().apply {
        isFilterBitmap = false
    }

    private val handler = Handler(Looper.getMainLooper())
    private val frameRunnable = object : Runnable {
        override fun run() {
            val anim = animation ?: return
            if (!isPlaying || !isAttachedToWindow || visibility != VISIBLE) {
                isPlaying = false
                return
            }
            currentFrameIndex = (currentFrameIndex + 1) % anim.frameCount
            renderCurrentFrame()
            invalidate()

            val delayMs = (anim.getDelayMs(currentFrameIndex) / speedMultiplier.coerceIn(0.5f, 2.0f))
                .toLong()
                .coerceAtLeast(33L)
            handler.postDelayed(this, delayMs)
        }
    }

    fun setVerticalAlign(align: VerticalAlign) {
        if (verticalAlign != align) {
            verticalAlign = align
            invalidate()
        }
    }

    fun setQgifAsset(fileName: String, autoPlay: Boolean = true) {
        shouldPlay = autoPlay
        if (currentAssetName == fileName && animation != null) {
            if (autoPlay) start() else {
                pause()
                renderCurrentFrame()
                invalidate()
            }
            return
        }

        currentAssetName = fileName
        val appCtx = context.applicationContext
        decodeExecutor.execute {
            val loaded = QgifDecoder.loadFromAsset(appCtx, fileName)
            if (loaded == null) {
                Log.e("S22QgifView", "Failed to load .qgif asset: $fileName")
            }
            handler.post {
                if (currentAssetName == fileName) {
                    setAnimation(loaded, shouldPlay)
                }
            }
        }
    }

    fun setAnimation(anim: QgifAnimation?, autoPlay: Boolean = true) {
        pause()
        animation = anim
        shouldPlay = autoPlay
        currentFrameIndex = 0

        if (anim == null) {
            frameBitmap?.recycle()
            frameBitmap = null
            pixelBuffer = IntArray(0)
            invalidate()
            return
        }

        val existing = frameBitmap
        if (existing == null || existing.width != anim.width || existing.height != anim.height) {
            existing?.recycle()
            frameBitmap = Bitmap.createBitmap(anim.width, anim.height, Bitmap.Config.ARGB_8888)
            pixelBuffer = IntArray(anim.width * anim.height)
        }
        srcRect.set(0, 0, anim.width, anim.height)
        renderCurrentFrame()
        invalidate()

        if (autoPlay && anim.frameCount > 1 && isAttachedToWindow && visibility == VISIBLE) {
            start()
        }
    }

    fun setTintColor(color: Int) {
        if (tintColor != color) {
            tintColor = color
            renderCurrentFrame()
            invalidate()
        }
    }

    fun setAnimationBackground(color: Int) {
        if (bgColor != color) {
            bgColor = color
            renderCurrentFrame()
            invalidate()
        }
    }

    fun setSpeedMultiplier(speed: Float) {
        speedMultiplier = speed.coerceIn(0.5f, 2.0f)
    }

    fun start() {
        val anim = animation ?: return
        if (anim.frameCount <= 1 || !shouldPlay) return
        if (isPlaying) return
        if (!isAttachedToWindow || visibility != VISIBLE) return
        isPlaying = true
        val delayMs = (anim.getDelayMs(currentFrameIndex) / speedMultiplier.coerceIn(0.5f, 2.0f))
            .toLong()
            .coerceAtLeast(33L)
        handler.removeCallbacks(frameRunnable)
        handler.postDelayed(frameRunnable, delayMs)
    }

    fun pause() {
        isPlaying = false
        handler.removeCallbacks(frameRunnable)
    }

    private fun renderCurrentFrame() {
        val anim = animation ?: return
        val bmp = frameBitmap ?: return
        anim.renderFrame(currentFrameIndex, bmp, pixelBuffer, tintColor, bgColor)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(bgColor)
        val bmp = frameBitmap ?: return
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val scale = Math.min(viewW / bmp.width.toFloat(), viewH / bmp.height.toFloat())
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (viewW - drawW) * 0.5f
        val top = when (verticalAlign) {
            VerticalAlign.CENTER -> (viewH - drawH) * 0.5f
            VerticalAlign.TOP -> (viewH * 0.14f).coerceAtMost(viewH - drawH)
            VerticalAlign.BOTTOM -> (viewH - drawH - viewH * 0.14f).coerceAtLeast(0f)
        }
        dstRect.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bmp, srcRect, dstRect, bitmapPaint)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && shouldPlay && visibility == VISIBLE && isAttachedToWindow) {
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (shouldPlay && visibility == VISIBLE) {
            start()
        }
    }

    override fun onDetachedFromWindow() {
        pause()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && shouldPlay && isAttachedToWindow) {
            invalidate()
            start()
        } else {
            pause()
        }
    }
}
