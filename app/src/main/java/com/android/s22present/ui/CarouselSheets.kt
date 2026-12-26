package com.android.s22present.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.android.s22present.Globals
import com.android.s22present.data.PresetStore
import com.android.s22present.data.WallpaperPreset
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

object CarouselSheets {

    private val BG_SHEET by lazy { Color.parseColor("#121219") }
    private val BTN_PRIMARY_BG by lazy { Color.parseColor("#F2F2F7") }
    private val BTN_PRIMARY_TEXT by lazy { Color.parseColor("#0B0B10") }
    private val BTN_OUTLINED_BG by lazy { Color.parseColor("#1C1C26") }
    private val BTN_OUTLINED_STROKE by lazy { Color.parseColor("#323242") }
    private val TEXT_PRIMARY by lazy { Color.parseColor("#F2F2F7") }
    private val TEXT_SECONDARY by lazy { Color.parseColor("#8E8E9E") }

    /**
     * Prevents Material BaseSlider IllegalStateException when legacy saved floats
     * (e.g. 0.8181818f) are not exact multiples of stepSize from valueFrom.
     */
    fun snapToStep(value: Float, from: Float, to: Float, step: Float): Float {
        if (step <= 0f) return value.coerceIn(from, to)
        val clamped = value.coerceIn(from, to)
        val steps = ((clamped - from) / step).roundToInt()
        val snapped = from + steps * step
        return snapped.coerceIn(from, to)
    }

    fun showWallpaperSheet(
        context: Context,
        preset: WallpaperPreset,
        onApply: () -> Unit,
        onStyleChanged: () -> Unit,
        onDelete: (() -> Unit)?
    ) {
        val prefs = context.getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
        val dialog = BottomSheetDialog(context)
        val root = createSheetRoot(context)

        root.addView(createTitle(context, preset.name))

        root.addView(createPrimaryButton(context, "Apply to Cover") {
            PresetStore.selectWallpaperPreset(context, preset)
            onApply()
            Toast.makeText(context, "Applied ${preset.name}", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        })

        // Clean Top / Middle / Bottom selector
        root.addView(createSectionLabel(context, "Clock Position"))
        val posOptions = arrayOf("top", "center", "bottom")
        val posLabels = arrayOf("Top", "Middle", "Bottom")
        val posRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 40)
            ).apply { bottomMargin = dp(context, 8) }
        }
        fun renderPosButtons() {
            posRow.removeAllViews()
            posOptions.forEachIndexed { idx, key ->
                val selected = Globals.clockPosition == key
                val btn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = posLabels[idx]
                    textSize = 12f
                    setTextColor(if (selected) BTN_PRIMARY_TEXT else TEXT_PRIMARY)
                    backgroundTintList = ColorStateList.valueOf(if (selected) BTN_PRIMARY_BG else BTN_OUTLINED_BG)
                    strokeColor = ColorStateList.valueOf(if (selected) BTN_PRIMARY_BG else BTN_OUTLINED_STROKE)
                    cornerRadius = dp(context, 12)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (idx < posOptions.lastIndex) marginEnd = dp(context, 6)
                    }
                    setOnClickListener {
                        PresetStore.selectClockPosition(context, key)
                        renderPosButtons()
                        onStyleChanged()
                    }
                }
                posRow.addView(btn)
            }
        }
        renderPosButtons()
        root.addView(posRow)

        root.addView(createOutlinedButton(context, "Font: ${FontHelper.shortLabel(Globals.font)}") { btn ->
            val currentIdx = FontHelper.VALUES.indexOf(Globals.font).coerceAtLeast(0)
            MaterialAlertDialogBuilder(context)
                .setTitle("Clock Font")
                .setSingleChoiceItems(FontHelper.LABELS, currentIdx) { d, which ->
                    val v = FontHelper.VALUES[which]
                    prefs.edit().putString("font", v).apply()
                    Globals.font = v
                    (btn as MaterialButton).text = "Font: ${FontHelper.shortLabel(v)}"
                    Globals.notifyStateChanged()
                    onStyleChanged()
                    d.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })

        root.addView(createSwitchRow(context, "24-Hour Clock", Globals.is24h) { checked ->
            prefs.edit().putBoolean("is_24h", checked).apply()
            Globals.is24h = checked
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSwitchRow(context, "Show Battery %", Globals.showBattery) { checked ->
            prefs.edit().putBoolean(PresetStore.KEY_SHOW_BATTERY, checked).apply()
            Globals.showBattery = checked
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSliderRow(context, "Clock Size", 0.6f, 1.8f, 0.1f, Globals.titleFontScale) { value ->
            prefs.edit().putFloat("title_font_scale", value).apply()
            Globals.titleFontScale = value
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSliderRow(context, "Fine Clock Adjust (Up / Down)", -24f, 24f, 2f, Globals.mediaClockOffsetDp) { value ->
            prefs.edit().putFloat(PresetStore.KEY_MEDIA_CLOCK_OFFSET, value).apply()
            Globals.mediaClockOffsetDp = value
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        if (!preset.isDefault && onDelete != null) {
            val deleteBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Delete Preset"
                setTextColor(Color.parseColor("#FF8A80"))
                backgroundTintList = ColorStateList.valueOf(BTN_OUTLINED_BG)
                strokeColor = ColorStateList.valueOf(Color.parseColor("#44FF8A80"))
                cornerRadius = dp(context, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 46)
                ).apply { topMargin = dp(context, 12) }
                setOnClickListener {
                    dialog.dismiss()
                    onDelete()
                }
            }
            root.addView(deleteBtn)
        }

        dialog.setContentView(wrapInScroll(context, root))
        dialog.show()
    }

    fun showMochiSheet(
        context: Context,
        qgifFileName: String,
        displayName: String,
        isImported: Boolean = false,
        onApply: () -> Unit,
        onStyleChanged: () -> Unit,
        onDelete: (() -> Unit)? = null
    ) {
        val prefs = context.getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)
        val dialog = BottomSheetDialog(context)
        val root = createSheetRoot(context)

        root.addView(createTitle(context, displayName))
        root.addView(createSubtitle(context, "Dasai Mochi .qgif animation"))

        root.addView(createPrimaryButton(context, "Apply to Cover") {
            PresetStore.selectMochiQgif(context, qgifFileName)
            onApply()
            Toast.makeText(context, "Applied $displayName", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        })

        root.addView(createSectionLabel(context, "Pixel Tint"))
        root.addView(createColorSwatchRow(context, PresetStore.MOCHI_TINT_SWATCHES, Globals.mochiTintColor) { color ->
            prefs.edit().putInt(PresetStore.KEY_MOCHI_TINT, color).apply()
            Globals.mochiTintColor = color
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSwitchRow(context, "Show Clock with Mochi", Globals.mochiShowClock) { checked ->
            prefs.edit().putBoolean(PresetStore.KEY_MOCHI_SHOW_CLOCK, checked).apply()
            Globals.mochiShowClock = checked
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSwitchRow(context, "Show Battery %", Globals.showBattery) { checked ->
            prefs.edit().putBoolean(PresetStore.KEY_SHOW_BATTERY, checked).apply()
            Globals.showBattery = checked
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        val posLabel = if (Globals.mochiClockPosition == "top") "Clock Position: Top" else "Clock Position: Bottom"
        root.addView(createOutlinedButton(context, posLabel) { btn ->
            val next = if (Globals.mochiClockPosition == "top") "bottom" else "top"
            prefs.edit().putString(PresetStore.KEY_MOCHI_CLOCK_POSITION, next).apply()
            Globals.mochiClockPosition = next
            (btn as MaterialButton).text = if (next == "top") "Clock Position: Top" else "Clock Position: Bottom"
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createOutlinedButton(context, "Font: ${FontHelper.shortLabel(Globals.font)}") { btn ->
            val currentIdx = FontHelper.VALUES.indexOf(Globals.font).coerceAtLeast(0)
            MaterialAlertDialogBuilder(context)
                .setTitle("Clock Font")
                .setSingleChoiceItems(FontHelper.LABELS, currentIdx) { d, which ->
                    val v = FontHelper.VALUES[which]
                    prefs.edit().putString("font", v).apply()
                    Globals.font = v
                    (btn as MaterialButton).text = "Font: ${FontHelper.shortLabel(v)}"
                    Globals.notifyStateChanged()
                    onStyleChanged()
                    d.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        })

        root.addView(createSliderRow(context, "Fine Clock Adjust (Up / Down)", -24f, 24f, 2f, Globals.mochiClockOffsetDp) { value ->
            prefs.edit().putFloat(PresetStore.KEY_MOCHI_CLOCK_OFFSET, value).apply()
            Globals.mochiClockOffsetDp = value
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        root.addView(createSliderRow(context, "Animation Speed", 0.5f, 2.0f, 0.25f, Globals.mochiSpeed) { value ->
            prefs.edit().putFloat(PresetStore.KEY_MOCHI_SPEED, value).apply()
            Globals.mochiSpeed = value
            Globals.notifyStateChanged()
            onStyleChanged()
        })

        if (isImported && onDelete != null) {
            val removeBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Remove Imported .qgif"
                setTextColor(Color.parseColor("#FF8A80"))
                backgroundTintList = ColorStateList.valueOf(BTN_OUTLINED_BG)
                strokeColor = ColorStateList.valueOf(Color.parseColor("#44FF8A80"))
                cornerRadius = dp(context, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(context, 46)
                ).apply { topMargin = dp(context, 12) }
                setOnClickListener {
                    dialog.dismiss()
                    onDelete()
                }
            }
            root.addView(removeBtn)
        }

        dialog.setContentView(wrapInScroll(context, root))
        dialog.show()
    }

    fun showMochiLibrarySheet(
        context: Context,
        onImported: (fileName: String) -> Unit,
        onRemoved: () -> Unit,
        onPickLocalQgif: () -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val root = createSheetRoot(context)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())

        root.addView(createTitle(context, "Mochi Library"))
        root.addView(createSubtitle(context, "GitHub pack · Credits: Sean Chang (QBIT) & community"))

        root.addView(createOutlinedButton(context, "Import Local .qgif from Phone") {
            dialog.dismiss()
            onPickLocalQgif()
        })

        val statusView = TextView(context).apply {
            text = "Loading library from GitHub..."
            textSize = 13f
            setTextColor(TEXT_SECONDARY)
            setPadding(0, dp(context, 10), 0, dp(context, 10))
        }
        root.addView(statusView)

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(listContainer)

        Thread {
            val items = com.android.s22present.mochi.MochiLibraryStore.fetchManifest(context)
            handler.post {
                if (items.isEmpty()) {
                    statusView.text = "Could not load online pack. Check internet or import a local .qgif."
                    return@post
                }
                statusView.visibility = View.GONE
                items.forEach { remote ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(context, 8), 0, dp(context, 8))
                    }
                    val info = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    info.addView(TextView(context).apply {
                        text = remote.name
                        textSize = 15f
                        setTextColor(TEXT_PRIMARY)
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })
                    val kb = (remote.sizeBytes / 1024).coerceAtLeast(1)
                    info.addView(TextView(context).apply {
                        text = "${remote.author} · ${remote.frames}f · ${kb} KB"
                        textSize = 11f
                        setTextColor(TEXT_SECONDARY)
                    })
                    row.addView(info)

                    val alreadyImported = com.android.s22present.mochi.MochiLibraryStore.isImported(context, remote.file)
                    val isBundled = try {
                        context.assets.list(com.android.s22present.mochi.QgifDecoder.ASSETS_DIR)
                            ?.any { it.equals(remote.file, ignoreCase = true) } == true
                    } catch (_: Exception) { false }

                    val actionBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                        text = when {
                            alreadyImported -> "Remove"
                            isBundled -> "Included"
                            else -> "Import"
                        }
                        isEnabled = !isBundled
                        textSize = 11f
                        setTextColor(if (alreadyImported) Color.parseColor("#FF8A80") else TEXT_PRIMARY)
                        backgroundTintList = ColorStateList.valueOf(BTN_OUTLINED_BG)
                        strokeColor = ColorStateList.valueOf(
                            if (alreadyImported) Color.parseColor("#44FF8A80") else BTN_OUTLINED_STROKE
                        )
                        cornerRadius = dp(context, 12)
                        minimumWidth = dp(context, 84)
                        setOnClickListener {
                            if (alreadyImported) {
                                com.android.s22present.mochi.MochiLibraryStore.removeImported(context, remote.file)
                                onRemoved()
                                Toast.makeText(context, "Removed ${remote.name}", Toast.LENGTH_SHORT).show()
                                dialog.dismiss()
                            } else {
                                isEnabled = false
                                text = "..."
                                Thread {
                                    val ok = com.android.s22present.mochi.MochiLibraryStore.downloadAndImport(context, remote)
                                    handler.post {
                                        if (ok) {
                                            text = "Added ✓"
                                            Toast.makeText(context, "Imported ${remote.name}", Toast.LENGTH_SHORT).show()
                                            onImported(remote.file)
                                            dialog.dismiss()
                                        } else {
                                            isEnabled = true
                                            text = "Retry"
                                            Toast.makeText(context, "Failed to download ${remote.name}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }.start()
                            }
                        }
                    }
                    row.addView(actionBtn)
                    listContainer.addView(row)
                }
            }
        }.start()

        dialog.setContentView(wrapInScroll(context, root))
        dialog.show()
    }

    private fun wrapInScroll(context: Context, inner: View): ScrollView {
        return ScrollView(context).apply {
            setBackgroundColor(BG_SHEET)
            addView(inner)
        }
    }

    private fun createSheetRoot(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG_SHEET)
            val p = dp(context, 18)
            setPadding(p, dp(context, 16), p, dp(context, 24))
        }
    }

    private fun createTitle(context: Context, text: String): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = 20f
            setTextColor(TEXT_PRIMARY)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(context, 4))
        }
    }

    private fun createSubtitle(context: Context, text: String): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = 12f
            setTextColor(TEXT_SECONDARY)
            setPadding(0, 0, 0, dp(context, 10))
        }
    }

    private fun createSectionLabel(context: Context, text: String): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.parseColor("#B8C4FF"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(context, 10), 0, dp(context, 6))
        }
    }

    private fun createPrimaryButton(context: Context, text: String, onClick: () -> Unit): MaterialButton {
        return MaterialButton(context).apply {
            this.text = text
            setTextColor(BTN_PRIMARY_TEXT)
            backgroundTintList = ColorStateList.valueOf(BTN_PRIMARY_BG)
            cornerRadius = dp(context, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 48)
            ).apply {
                topMargin = dp(context, 8)
                bottomMargin = dp(context, 6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createOutlinedButton(context: Context, text: String, onClick: (View) -> Unit): MaterialButton {
        return MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            this.text = text
            setTextColor(TEXT_PRIMARY)
            backgroundTintList = ColorStateList.valueOf(BTN_OUTLINED_BG)
            strokeColor = ColorStateList.valueOf(BTN_OUTLINED_STROKE)
            cornerRadius = dp(context, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(context, 46)
            ).apply {
                topMargin = dp(context, 5)
                bottomMargin = dp(context, 5)
            }
            setOnClickListener { onClick(it) }
        }
    }

    private fun createSwitchRow(
        context: Context,
        label: String,
        initial: Boolean,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 5), 0, dp(context, 5))

            addView(TextView(context).apply {
                text = label
                textSize = 15f
                setTextColor(TEXT_PRIMARY)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            addView(MaterialSwitch(context).apply {
                isChecked = initial
                setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
            })
        }
    }

    private fun createSliderRow(
        context: Context,
        label: String,
        from: Float,
        to: Float,
        step: Float,
        initial: Float,
        onChange: (Float) -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(context, 8), 0, dp(context, 2))

            addView(TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(TEXT_SECONDARY)
            })

            addView(Slider(context).apply {
                valueFrom = from
                valueTo = to
                stepSize = step
                value = snapToStep(initial, from, to, step)
                addOnChangeListener { _, v, fromUser ->
                    if (fromUser) onChange(v)
                }
            })
        }
    }

    private fun createColorSwatchRow(
        context: Context,
        colors: IntArray,
        selectedColor: Int,
        onPick: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START
            setPadding(0, dp(context, 4), 0, dp(context, 8))
        }
        val size = dp(context, 34)
        val margin = dp(context, 8)
        for (color in colors) {
            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = margin
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(
                        if (color == selectedColor) dp(context, 3) else dp(context, 1),
                        if (color == selectedColor) Color.WHITE else Color.parseColor("#323242")
                    )
                }
                setOnClickListener {
                    onPick(color)
                    for (i in 0 until row.childCount) {
                        val child = row.getChildAt(i)
                        val c = colors[i]
                        (child.background as? GradientDrawable)?.setStroke(
                            if (c == color) dp(context, 3) else dp(context, 1),
                            if (c == color) Color.WHITE else Color.parseColor("#323242")
                        )
                    }
                }
            }
            row.addView(dot)
        }
        return row
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }
}
