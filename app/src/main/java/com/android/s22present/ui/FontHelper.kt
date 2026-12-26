package com.android.s22present.ui

import android.content.Context
import android.graphics.Typeface
import com.android.s22present.R
import java.util.concurrent.ConcurrentHashMap

object FontHelper {

    data class FontOption(val key: String, val label: String, val resId: Int?)

    val OPTIONS: List<FontOption> = listOf(
        FontOption("0", "System Default", null),
        FontOption("1", "Retro (VT323 Pixel)", R.font.vt323),
        FontOption("2", "Press Start 2P (8-Bit)", R.font.press_start_2p),
        FontOption("3", "Silkscreen (Bitmap)", R.font.silkscreen),
        FontOption("4", "Pixelify Sans (Handheld)", R.font.pixelify_sans),
        FontOption("5", "Seven Segment (Alarm)", R.font.dseg7),
        FontOption("6", "Silkscreen Mono", R.font.silkscreen),
        FontOption("7", "Share Tech Mono (Casio)", R.font.sharetechmono),
        FontOption("8", "Submariner (Classic Dive)", R.font.submariner),
        FontOption("9", "Space Mono (Geometric)", R.font.space_mono_bold),
        FontOption("10", "Bebas Neue (Tall Watch)", R.font.bebas_neue),
        FontOption("11", "Jersey 10 (Crisp Pixel)", R.font.jersey_10),
        FontOption("12", "Orbitron (Sci-Fi)", R.font.orbitron_bold)
    )

    val LABELS: Array<String> = OPTIONS.map { it.label }.toTypedArray()
    val VALUES: Array<String> = OPTIONS.map { it.key }.toTypedArray()

    private val cache = ConcurrentHashMap<String, Typeface>()

    fun resolveFont(context: Context, key: String): Typeface {
        cache[key]?.let { return it }
        val opt = OPTIONS.firstOrNull { it.key == key }
        val tf = if (opt?.resId != null) {
            try {
                context.resources.getFont(opt.resId)
            } catch (_: Exception) {
                Typeface.DEFAULT
            }
        } else {
            Typeface.DEFAULT
        }
        cache[key] = tf
        return tf
    }

    fun shortLabel(key: String): String {
        val label = OPTIONS.firstOrNull { it.key == key }?.label ?: "System Default"
        return label.substringBefore(" (")
    }
}
