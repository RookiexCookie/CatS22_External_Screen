package com.android.s22present.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * Rock-solid single-line marquee TextView:
 * - Short text: rendered identically to standard centered TextView via super.onDraw(canvas).
 * - Long text: uses a dedicated TextPaint (never mutating TextView's internal paint) to
 *   pause at start (1.2s) -> smoothly scroll to end -> pause at end (1.5s) -> reset -> repeat.
 */
class SmoothMarqueeTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    var startPauseMs: Long = 1200L
    var endPauseMs: Long = 1500L
    var scrollSpeedDpPerSec: Float = 30f
    var autoScrollEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                resetAndSchedule()
            }
        }

    private val drawPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var offsetX: Float = 0f
    private var maxScrollPx: Float = 0f
    private var lastFrameMs: Long = 0L
    private var phase: Int = PHASE_START_PAUSE
    private var phaseStartMs: Long = 0L
    private var tickScheduled: Boolean = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            tickScheduled = false
            if (!isAttachedToWindow || visibility != VISIBLE || !autoScrollEnabled || maxScrollPx <= 0f) {
                offsetX = 0f
                invalidate()
                return
            }

            val now = System.currentTimeMillis()
            val nextDelay = when (phase) {
                PHASE_START_PAUSE -> {
                    offsetX = 0f
                    if (now - phaseStartMs >= startPauseMs) {
                        phase = PHASE_SCROLLING
                        lastFrameMs = now
                        33L
                    } else {
                        60L
                    }
                }
                PHASE_SCROLLING -> {
                    val dt = ((now - lastFrameMs).coerceIn(1L, 100L)) / 1000f
                    lastFrameMs = now
                    val speedPx = scrollSpeedDpPerSec * resources.displayMetrics.density
                    offsetX += speedPx * dt
                    if (offsetX >= maxScrollPx) {
                        offsetX = maxScrollPx
                        phase = PHASE_END_PAUSE
                        phaseStartMs = now
                        60L
                    } else {
                        33L
                    }
                }
                else -> {
                    offsetX = maxScrollPx
                    if (now - phaseStartMs >= endPauseMs) {
                        offsetX = 0f
                        phase = PHASE_START_PAUSE
                        phaseStartMs = now
                    }
                    60L
                }
            }

            invalidate()
            scheduleTick(nextDelay)
        }
    }

    init {
        isSingleLine = true
        ellipsize = null
        maxLines = 1
        setHorizontallyScrolling(true)
    }

    private fun syncDrawPaint() {
        drawPaint.set(paint)
        drawPaint.isAntiAlias = true
        drawPaint.style = Paint.Style.FILL
        drawPaint.textAlign = Paint.Align.LEFT
        drawPaint.color = currentTextColor or 0xFF000000.toInt()
        if (shadowRadius > 0f) {
            drawPaint.setShadowLayer(shadowRadius, shadowDx, shadowDy, shadowColor)
        } else {
            drawPaint.clearShadowLayer()
        }
    }

    override fun onTextChanged(text: CharSequence?, start: Int, lengthBefore: Int, lengthAfter: Int) {
        super.onTextChanged(text, start, lengthBefore, lengthAfter)
        updateMetricsAndRestart()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) {
            updateMetricsAndRestart()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if ((right - left) > 0 && !text.isNullOrEmpty()) {
            updateMetricsIfChanged()
        }
    }

    private fun updateMetricsIfChanged() {
        val content = text?.toString() ?: ""
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f || content.isEmpty()) return
        syncDrawPaint()
        val textW = drawPaint.measureText(content)
        val newMax = (textW - availW + 6f * resources.displayMetrics.density).coerceAtLeast(0f)
        if (kotlin.math.abs(newMax - maxScrollPx) > 1f) {
            maxScrollPx = newMax
            if (maxScrollPx > 0f && autoScrollEnabled && isAttachedToWindow && visibility == VISIBLE) {
                if (!tickScheduled) {
                    resetAndSchedule()
                }
            }
        }
    }

    private fun updateMetricsAndRestart() {
        val content = text?.toString() ?: ""
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f || content.isEmpty()) {
            maxScrollPx = 0f
            offsetX = 0f
            cancelTick()
            return
        }
        syncDrawPaint()
        val textW = drawPaint.measureText(content)
        maxScrollPx = if (textW > availW + 1f) {
            textW - availW + 6f * resources.displayMetrics.density
        } else {
            0f
        }
        resetAndSchedule()
    }

    private fun resetAndSchedule() {
        cancelTick()
        offsetX = 0f
        phase = PHASE_START_PAUSE
        phaseStartMs = System.currentTimeMillis()
        invalidate()
        if (autoScrollEnabled && maxScrollPx > 0f && isAttachedToWindow && visibility == VISIBLE) {
            scheduleTick(60L)
        }
    }

    private fun scheduleTick(delayMs: Long) {
        if (tickScheduled) return
        tickScheduled = true
        postDelayed(tickRunnable, delayMs)
    }

    private fun cancelTick() {
        tickScheduled = false
        removeCallbacks(tickRunnable)
    }

    override fun onDraw(canvas: Canvas) {
        val content = text?.toString() ?: ""
        if (content.isEmpty()) return
        val availW = (width - paddingLeft - paddingRight).toFloat()
        if (availW <= 0f) {
            super.onDraw(canvas)
            return
        }

        syncDrawPaint()
        val textW = drawPaint.measureText(content)
        if (textW <= availW + 1f || !autoScrollEnabled) {
            super.onDraw(canvas)
            return
        }

        // Guarantee scrolling loop is running even if text was assigned before layout
        val computedMax = textW - availW + 6f * resources.displayMetrics.density
        if (kotlin.math.abs(computedMax - maxScrollPx) > 1f) {
            maxScrollPx = computedMax
        }
        if (!tickScheduled && isAttachedToWindow && visibility == VISIBLE) {
            phase = PHASE_START_PAUSE
            phaseStartMs = System.currentTimeMillis()
            scheduleTick(60L)
        }

        val leftBound = scrollX + paddingLeft
        val rightBound = scrollX + width - paddingRight
        val fm = drawPaint.fontMetrics
        val baseline = (height * 0.5f) - (fm.ascent + fm.descent) * 0.5f

        canvas.save()
        canvas.clipRect(leftBound, scrollY, rightBound, scrollY + height)
        canvas.drawText(content, leftBound.toFloat() - offsetX, baseline, drawPaint)
        canvas.restore()
    }

    override fun setTextColor(color: Int) {
        super.setTextColor(color)
        drawPaint.color = if (Color.alpha(color) == 0) Color.WHITE else color
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateMetricsAndRestart()
    }

    override fun onDetachedFromWindow() {
        cancelTick()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) {
            updateMetricsAndRestart()
        } else {
            cancelTick()
        }
    }

    companion object {
        private const val PHASE_START_PAUSE = 0
        private const val PHASE_SCROLLING = 1
        private const val PHASE_END_PAUSE = 2
    }
}
