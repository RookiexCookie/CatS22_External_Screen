package com.android.s22present

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.android.s22present.data.PresetStore
import com.android.s22present.mochi.QgifDecoder
import com.android.s22present.ui.CarouselCardAdapter
import com.android.s22present.ui.CarouselItem
import com.android.s22present.ui.CarouselSheets
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.math.abs

/**
 * Lightweight 3-row 2D Carousel:
 * - Y=0: Media (cached Images & GIFs + Add)
 * - Y=1: Mochi (8 real bundled .qgif animations)
 * - Y=2: More (Battery, Music, Notifications & Alerts, Settings)
 *
 * Pause-on-scroll keeps scrolling silky 60fps on Snapdragon 215.
 * Payload-only active/style updates prevent notifyDataSetChanged() & card offset glitches.
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        const val PAGE_MEDIA = 0
        const val PAGE_MOCHI = 1
        const val PAGE_SETTINGS = 2
    }

    private lateinit var verticalPager: ViewPager2
    private lateinit var textCategoryTitle: TextView
    private lateinit var dots: List<View>
    private lateinit var pills: List<TextView>

    private val rowPagers = arrayOfNulls<ViewPager2>(2)
    private val rowAdapters = arrayOfNulls<CarouselCardAdapter>(2)
    private val rowTitles = arrayOfNulls<TextView>(2)
    private val rowSubtitles = arrayOfNulls<TextView>(2)
    private val rowActionBtns = arrayOfNulls<MaterialButton>(2)
    private val rowDeleteBtns = arrayOfNulls<MaterialButton>(2)

    private val addPresetLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val preset = PresetStore.addPresetFromUri(this, uri)
            if (preset != null) {
                PresetStore.selectWallpaperPreset(this, preset)
                verticalPager.setCurrentItem(PAGE_MEDIA, true)
                reloadRow(PAGE_MEDIA, focusId = preset.id)
                rowAdapters[PAGE_MOCHI]?.updateActiveId(null)
                Toast.makeText(this, "Added ${preset.name}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Failed to import image/GIF", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val addLocalQgifLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = queryFileName(uri) ?: "custom.qgif"
            val imported = com.android.s22present.mochi.MochiLibraryStore.importFromUri(this, uri, name)
            if (imported != null) {
                PresetStore.selectMochiQgif(this, imported.fileName)
                verticalPager.setCurrentItem(PAGE_MOCHI, true)
                reloadRow(PAGE_MOCHI, focusId = imported.fileName)
                rowAdapters[PAGE_MEDIA]?.updateActiveId(null)
                Toast.makeText(this, "Imported ${imported.displayName}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Invalid .qgif file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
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

        // Defer PresetStore disk sync off onCreate frame so Customize opens fast
        val cachedInitialMode = intent.getStringExtra("initial_mode")
        if (Globals.activePresetId.isEmpty()) {
            PresetStore.syncToGlobals(this)
        }

        findViewById<MaterialButton>(R.id.buttonCarouselBack).setOnClickListener { finish() }
        verticalPager = findViewById(R.id.verticalCategoryPager)
        textCategoryTitle = findViewById(R.id.textCategoryTitle)
        dots = listOf(
            findViewById(R.id.dotCat0),
            findViewById(R.id.dotCat1),
            findViewById(R.id.dotCat2)
        )
        pills = listOf(
            findViewById(R.id.pillCategoryMedia),
            findViewById(R.id.pillCategoryMochi),
            findViewById(R.id.pillCategorySettings)
        )

        pills.forEachIndexed { index, pill ->
            pill.setOnClickListener {
                verticalPager.setCurrentItem(index, true)
            }
        }

        verticalPager.adapter = VerticalPagesAdapter()
        verticalPager.offscreenPageLimit = ViewPager2.OFFSCREEN_PAGE_LIMIT_DEFAULT
        verticalPager.setPageTransformer { page, position ->
            val a = abs(position).coerceAtMost(1f)
            page.alpha = 1f - (0.35f * a)
            val s = 1f - (0.04f * a)
            page.scaleX = s
            page.scaleY = s
        }
        verticalPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)
                val scrolling = state != ViewPager2.SCROLL_STATE_IDLE
                rowAdapters.forEachIndexed { idx, adapter ->
                    adapter?.setScrollingPaused(scrolling || idx != verticalPager.currentItem)
                }
            }

            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                updateCategoryChrome(position)
                rowAdapters.forEachIndexed { idx, adapter ->
                    adapter?.setScrollingPaused(idx != position)
                }
            }
        })

        val initialPage = when (cachedInitialMode) {
            "MOCHI" -> PAGE_MOCHI
            "SETTINGS", "MUSIC" -> PAGE_SETTINGS
            "WALLPAPER" -> PAGE_MEDIA
            else -> if (Globals.coverMode == PresetStore.MODE_MOCHI) PAGE_MOCHI else PAGE_MEDIA
        }
        verticalPager.setCurrentItem(initialPage, false)
        updateCategoryChrome(initialPage)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val y = verticalPager.currentItem
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (y > 0 && y < PAGE_SETTINGS) {
                        verticalPager.setCurrentItem(y - 1, true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (y < PAGE_SETTINGS) {
                        verticalPager.setCurrentItem(y + 1, true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val hp = rowPagers.getOrNull(y)
                    if (hp != null && hp.currentItem > 0) {
                        hp.setCurrentItem(hp.currentItem - 1, true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val hp = rowPagers.getOrNull(y)
                    val ad = rowAdapters.getOrNull(y)
                    if (hp != null && ad != null && hp.currentItem < ad.itemCount - 1) {
                        hp.setCurrentItem(hp.currentItem + 1, true)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val hp = rowPagers.getOrNull(y)
                    val ad = rowAdapters.getOrNull(y)
                    val del = rowDeleteBtns.getOrNull(y)
                    if (y < PAGE_SETTINGS && hp != null && ad != null && del?.hasFocus() != true) {
                        ad.getItemAt(hp.currentItem)?.let { onItemActivated(it) }
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun updateCategoryChrome(page: Int) {
        textCategoryTitle.text = when (page) {
            PAGE_MEDIA -> "Images & GIFs"
            PAGE_MOCHI -> "Dasai Mochi"
            else -> "Music & Alerts"
        }

        val whiteTint = ColorStateList.valueOf(Color.WHITE)
        val dimTint = ColorStateList.valueOf(Color.parseColor("#3A3A4A"))
        val density = resources.displayMetrics.density

        dots.forEachIndexed { idx, dot ->
            val active = idx == page
            dot.backgroundTintList = if (active) whiteTint else dimTint
            dot.layoutParams = dot.layoutParams.apply {
                height = ((if (active) 14 else 5) * density).toInt()
            }
        }
        pills.forEachIndexed { idx, pill ->
            val active = idx == page
            if (active) {
                pill.setBackgroundResource(R.drawable.bg_pill_selected)
                pill.setTextColor(Color.WHITE)
            } else {
                pill.setBackgroundColor(Color.TRANSPARENT)
                pill.setTextColor(Color.parseColor("#8E8E9E"))
            }
        }
    }

    private fun buildItemsForRow(rowIndex: Int): List<CarouselItem> {
        return when (rowIndex) {
            PAGE_MEDIA -> {
                val presets = PresetStore.loadPresets(this)
                val isWallpaper = Globals.coverMode == PresetStore.MODE_WALLPAPER
                val list = presets.map {
                    CarouselItem.Wallpaper(it, isWallpaper && Globals.activePresetId == it.id)
                }.toMutableList<CarouselItem>()
                list.add(CarouselItem.AddWallpaper)
                list
            }
            else -> {
                val isMochi = Globals.coverMode == PresetStore.MODE_MOCHI
                val list = mutableListOf<CarouselItem>()
                val bundled = QgifDecoder.listBundledQgifs(this)
                bundled.forEach { name ->
                    list.add(
                        CarouselItem.Mochi(
                            fileName = name,
                            displayName = QgifDecoder.displayNameFor(name),
                            isActive = isMochi && Globals.activeQgifName.equals(name, ignoreCase = true),
                            isImported = false
                        )
                    )
                }
                val imported = com.android.s22present.mochi.MochiLibraryStore.listImported(this)
                imported.forEach { imp ->
                    if (bundled.none { it.equals(imp.fileName, ignoreCase = true) }) {
                        list.add(
                            CarouselItem.Mochi(
                                fileName = imp.fileName,
                                displayName = imp.displayName,
                                isActive = isMochi && Globals.activeQgifName.equals(imp.fileName, ignoreCase = true),
                                isImported = true
                            )
                        )
                    }
                }
                list.add(CarouselItem.AddMochi)
                list
            }
        }
    }

    private fun reloadRow(rowIndex: Int, focusActive: Boolean = false, focusId: String? = null) {
        val adapter = rowAdapters.getOrNull(rowIndex) ?: return
        val pager = rowPagers.getOrNull(rowIndex) ?: return
        val items = buildItemsForRow(rowIndex)
        val targetPos = when {
            focusId != null -> items.indexOfFirst {
                (it is CarouselItem.Wallpaper && it.preset.id == focusId) ||
                    (it is CarouselItem.Mochi && it.fileName == focusId)
            }.coerceAtLeast(0)
            focusActive -> items.indexOfFirst {
                (it is CarouselItem.Wallpaper && it.isActive) ||
                    (it is CarouselItem.Mochi && it.isActive)
            }.coerceAtLeast(0)
            else -> pager.currentItem.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        }
        adapter.submitList(items, targetPos)
        pager.setCurrentItem(targetPos, false)
        // Re-apply PageTransformer immediately so the centered card is never offset!
        pager.post { pager.requestTransform() }
        updateRowBar(rowIndex, items.getOrNull(targetPos))
    }

    private fun updateRowBar(rowIndex: Int, item: CarouselItem?) {
        val title = rowTitles.getOrNull(rowIndex) ?: return
        val sub = rowSubtitles.getOrNull(rowIndex) ?: return
        val btnAction = rowActionBtns.getOrNull(rowIndex) ?: return
        val btnDel = rowDeleteBtns.getOrNull(rowIndex) ?: return

        when (item) {
            is CarouselItem.Wallpaper -> {
                title.text = item.preset.name
                sub.text = if (item.isActive) "Active on cover" else "Cached preset"
                btnAction.text = "Customize"
                btnDel.visibility = if (!item.preset.isDefault) View.VISIBLE else View.GONE
            }
            is CarouselItem.AddWallpaper -> {
                title.text = "Add Image / GIF"
                sub.text = "Import from storage"
                btnAction.text = "Pick File"
                btnDel.visibility = View.GONE
            }
            is CarouselItem.Mochi -> {
                title.text = item.displayName
                sub.text = when {
                    item.isActive -> "Active on cover · .qgif"
                    item.isImported -> "Imported .qgif · Saved locally"
                    else -> "Dasai Mochi .qgif"
                }
                btnAction.text = "Customize"
                btnDel.visibility = if (item.isImported) View.VISIBLE else View.GONE
            }
            is CarouselItem.AddMochi -> {
                title.text = "Mochi Library"
                sub.text = "Download from GitHub or import .qgif"
                btnAction.text = "Browse"
                btnDel.visibility = View.GONE
            }
            null -> {
                title.text = ""
                sub.text = ""
                btnDel.visibility = View.GONE
            }
        }
    }

    private fun onItemActivated(item: CarouselItem) {
        when (item) {
            is CarouselItem.AddWallpaper -> addPresetLauncher.launch("image/*")
            is CarouselItem.Wallpaper -> {
                CarouselSheets.showWallpaperSheet(
                    context = this,
                    preset = item.preset,
                    onApply = {
                        rowAdapters[PAGE_MEDIA]?.updateActiveId(item.preset.id)
                        rowAdapters[PAGE_MOCHI]?.updateActiveId(null)
                        updateRowBar(PAGE_MEDIA, item)
                        rowPagers[PAGE_MEDIA]?.let { p -> p.post { p.requestTransform() } }
                    },
                    onStyleChanged = {
                        rowAdapters[PAGE_MEDIA]?.refreshStylesInPlace()
                        rowAdapters[PAGE_MOCHI]?.refreshStylesInPlace()
                    },
                    onDelete = if (!item.preset.isDefault) { { confirmDeletePreset(item) } } else null
                )
            }
            is CarouselItem.AddMochi -> {
                CarouselSheets.showMochiLibrarySheet(
                    context = this,
                    onImported = { fileName ->
                        PresetStore.selectMochiQgif(this, fileName)
                        reloadRow(PAGE_MOCHI, focusId = fileName)
                        rowAdapters[PAGE_MEDIA]?.updateActiveId(null)
                    },
                    onRemoved = {
                        reloadRow(PAGE_MOCHI, focusActive = true)
                    },
                    onPickLocalQgif = {
                        addLocalQgifLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
            is CarouselItem.Mochi -> {
                CarouselSheets.showMochiSheet(
                    context = this,
                    qgifFileName = item.fileName,
                    displayName = item.displayName,
                    isImported = item.isImported,
                    onApply = {
                        rowAdapters[PAGE_MOCHI]?.updateActiveId(item.fileName)
                        rowAdapters[PAGE_MEDIA]?.updateActiveId(null)
                        updateRowBar(PAGE_MOCHI, item)
                        rowPagers[PAGE_MOCHI]?.let { p -> p.post { p.requestTransform() } }
                    },
                    onStyleChanged = {
                        rowAdapters[PAGE_MOCHI]?.refreshStylesInPlace()
                        rowAdapters[PAGE_MEDIA]?.refreshStylesInPlace()
                    },
                    onDelete = if (item.isImported) {
                        {
                            com.android.s22present.mochi.MochiLibraryStore.removeImported(this, item.fileName)
                            Toast.makeText(this, "Removed ${item.displayName}", Toast.LENGTH_SHORT).show()
                            reloadRow(PAGE_MOCHI, focusActive = true)
                        }
                    } else null
                )
            }
        }
    }

    private fun confirmDeletePreset(item: CarouselItem.Wallpaper) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete ${item.preset.name}?")
            .setMessage("This removes the cached preset from Flip Face.")
            .setPositiveButton("Delete") { _, _ ->
                if (PresetStore.deletePreset(this, item.preset.id)) {
                    Toast.makeText(this, "Deleted ${item.preset.name}", Toast.LENGTH_SHORT).show()
                    reloadRow(PAGE_MEDIA, focusActive = true)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    inner class VerticalPagesAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        override fun getItemCount(): Int = 3

        override fun getItemViewType(position: Int): Int = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == PAGE_SETTINGS) {
                SettingsHubHolder(inflater.inflate(R.layout.page_settings_hub, parent, false))
            } else {
                RowHolder(inflater.inflate(R.layout.page_carousel_row, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is RowHolder) {
                bindCarouselRow(holder, position)
            } else if (holder is SettingsHubHolder) {
                bindSettingsHub(holder)
            }
        }
    }

    class RowHolder(view: View) : RecyclerView.ViewHolder(view) {
        val pager: ViewPager2 = view.findViewById(R.id.horizontalPager)
        val title: TextView = view.findViewById(R.id.textRowItemTitle)
        val subtitle: TextView = view.findViewById(R.id.textRowItemSubtitle)
        val btnAction: MaterialButton = view.findViewById(R.id.buttonRowAction)
        val btnDelete: MaterialButton = view.findViewById(R.id.buttonRowDelete)
    }

    class SettingsHubHolder(view: View) : RecyclerView.ViewHolder(view) {
        val switchBattery: MaterialSwitch = view.findViewById(R.id.hubSwitchBattery)
        val switchMusicArt: MaterialSwitch = view.findViewById(R.id.hubSwitchMusicArt)
        val switchMusicPalette: MaterialSwitch = view.findViewById(R.id.hubSwitchMusicPalette)
        val customMusicColorsContainer: LinearLayout = view.findViewById(R.id.hubCustomMusicColorsContainer)
        val titleColorRow: LinearLayout = view.findViewById(R.id.hubTitleColorRow)
        val artistColorRow: LinearLayout = view.findViewById(R.id.hubArtistColorRow)
        val switchMusicArtist: MaterialSwitch = view.findViewById(R.id.hubSwitchMusicArtist)
        val switchMusicScroll: MaterialSwitch = view.findViewById(R.id.hubSwitchMusicScroll)
        val sliderTitleOffset: Slider = view.findViewById(R.id.hubSliderTitleOffset)
        val sliderArtistOffset: Slider = view.findViewById(R.id.hubSliderArtistOffset)
        val textShadowStrength: TextView = view.findViewById(R.id.hubTextShadowStrength)
        val sliderShadowStrength: Slider = view.findViewById(R.id.hubSliderShadowStrength)
        val switchAlerts: MaterialSwitch = view.findViewById(R.id.hubSwitchAlerts)
        val switchHideOngoing: MaterialSwitch = view.findViewById(R.id.hubSwitchHideOngoing)
        val switchAlertsScroll: MaterialSwitch = view.findViewById(R.id.hubSwitchAlertsScroll)
        val textAlertTimeout: TextView = view.findViewById(R.id.hubTextAlertTimeout)
        val sliderTimeout: Slider = view.findViewById(R.id.hubSliderTimeout)
        val btnAppRules: MaterialButton = view.findViewById(R.id.hubBtnAppRules)
        val btnNotifAccess: MaterialButton = view.findViewById(R.id.hubBtnNotifAccess)
    }

    private fun bindCarouselRow(holder: RowHolder, rowIndex: Int) {
        val pager = holder.pager
        val adapter = CarouselCardAdapter { pos, item ->
            if (pos != pager.currentItem) {
                pager.setCurrentItem(pos, true)
            } else {
                onItemActivated(item)
            }
        }
        rowPagers[rowIndex] = pager
        rowAdapters[rowIndex] = adapter
        rowTitles[rowIndex] = holder.title
        rowSubtitles[rowIndex] = holder.subtitle
        rowActionBtns[rowIndex] = holder.btnAction
        rowDeleteBtns[rowIndex] = holder.btnDelete

        pager.adapter = adapter
        pager.offscreenPageLimit = 1
        pager.clipToPadding = false
        pager.clipChildren = false
        (pager.getChildAt(0) as? RecyclerView)?.apply {
            clipToPadding = false
            clipChildren = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        val density = resources.displayMetrics.density
        pager.setPageTransformer { page, position ->
            val absPos = abs(position).coerceAtMost(1.5f)
            val scale = 1f - (0.24f * absPos.coerceAtMost(1f))
            page.scaleX = scale
            page.scaleY = scale
            page.alpha = 1f - (0.48f * absPos.coerceAtMost(1f))
            page.translationX = -position * (26f * density)
            page.translationZ = if (absPos < 0.5f) 10f else 0f
        }

        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)
                val scrolling = state != ViewPager2.SCROLL_STATE_IDLE
                adapter.setScrollingPaused(scrolling || rowIndex != verticalPager.currentItem)
            }

            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                adapter.setCenteredPosition(position)
                updateRowBar(rowIndex, adapter.getItemAt(position))
            }
        })

        holder.btnAction.setOnClickListener {
            adapter.getItemAt(pager.currentItem)?.let { onItemActivated(it) }
        }
        holder.btnDelete.setOnClickListener {
            val item = adapter.getItemAt(pager.currentItem)
            if (item is CarouselItem.Wallpaper && !item.preset.isDefault) {
                confirmDeletePreset(item)
            } else if (item is CarouselItem.Mochi && item.isImported) {
                com.android.s22present.mochi.MochiLibraryStore.removeImported(this, item.fileName)
                Toast.makeText(this, "Removed ${item.displayName}", Toast.LENGTH_SHORT).show()
                reloadRow(PAGE_MOCHI, focusActive = true)
            }
        }

        reloadRow(rowIndex, focusActive = true)
        adapter.setScrollingPaused(rowIndex != verticalPager.currentItem)
    }

    private fun bindSettingsHub(holder: SettingsHubHolder) {
        val prefs = getSharedPreferences(PresetStore.PREFS_NAME, MODE_PRIVATE)

        holder.switchBattery.isChecked = Globals.showBattery
        holder.switchBattery.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(PresetStore.KEY_SHOW_BATTERY, checked).apply()
            Globals.showBattery = checked
            Globals.notifyStateChanged()
            rowAdapters[PAGE_MEDIA]?.refreshStylesInPlace()
            rowAdapters[PAGE_MOCHI]?.refreshStylesInPlace()
        }

        holder.switchMusicArt.isChecked = Globals.musicShowAlbumArt
        holder.switchMusicArt.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("music_show_album_art", checked).apply()
            Globals.musicShowAlbumArt = checked
            Globals.notifyStateChanged()
        }

        holder.switchMusicPalette.isChecked = Globals.musicPaletteColors
        holder.customMusicColorsContainer.visibility = if (Globals.musicPaletteColors) View.GONE else View.VISIBLE
        holder.switchMusicPalette.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("music_palette_colors", checked).apply()
            Globals.musicPaletteColors = checked
            holder.customMusicColorsContainer.visibility = if (checked) View.GONE else View.VISIBLE
            Globals.notifyStateChanged()
        }

        populateSwatches(holder.titleColorRow, PresetStore.MUSIC_COLOR_SWATCHES, Globals.musicCustomTitleColor) { color ->
            prefs.edit().putInt(PresetStore.KEY_MUSIC_CUSTOM_TITLE_COLOR, color)
                .putBoolean("music_palette_colors", false).apply()
            Globals.musicPaletteColors = false
            Globals.musicCustomTitleColor = color
            holder.switchMusicPalette.isChecked = false
            Globals.notifyStateChanged()
        }

        populateSwatches(holder.artistColorRow, PresetStore.MUSIC_COLOR_SWATCHES, Globals.musicCustomArtistColor) { color ->
            prefs.edit().putInt(PresetStore.KEY_MUSIC_CUSTOM_ARTIST_COLOR, color)
                .putBoolean("music_palette_colors", false).apply()
            Globals.musicPaletteColors = false
            Globals.musicCustomArtistColor = color
            holder.switchMusicPalette.isChecked = false
            Globals.notifyStateChanged()
        }

        holder.switchMusicArtist.isChecked = Globals.musicShowArtist
        holder.switchMusicArtist.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("music_show_artist", checked).apply()
            Globals.musicShowArtist = checked
            Globals.notifyStateChanged()
        }

        holder.switchMusicScroll.isChecked = Globals.musicMarqueeInfinite
        holder.switchMusicScroll.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("music_marquee_infinite", checked).apply()
            Globals.musicMarqueeInfinite = checked
            Globals.notifyStateChanged()
        }

        holder.sliderTitleOffset.value = CarouselSheets.snapToStep(Globals.musicTitleOffsetDp, -24f, 24f, 2f)
        holder.sliderTitleOffset.addOnChangeListener { _, v, fromUser ->
            if (fromUser) {
                prefs.edit().putFloat(PresetStore.KEY_MUSIC_TITLE_OFFSET, v).apply()
                Globals.musicTitleOffsetDp = v
                Globals.notifyStateChanged()
            }
        }

        holder.sliderArtistOffset.value = CarouselSheets.snapToStep(Globals.musicArtistOffsetDp, -24f, 24f, 2f)
        holder.sliderArtistOffset.addOnChangeListener { _, v, fromUser ->
            if (fromUser) {
                prefs.edit().putFloat(PresetStore.KEY_MUSIC_ARTIST_OFFSET, v).apply()
                Globals.musicArtistOffsetDp = v
                Globals.notifyStateChanged()
            }
        }

        val shadowVal = CarouselSheets.snapToStep(Globals.overlayShadowAlpha, 0f, 100f, 5f)
        holder.sliderShadowStrength.value = shadowVal
        holder.textShadowStrength.text = "Shadow / Vignette: ${shadowVal.toInt()}%"
        holder.sliderShadowStrength.addOnChangeListener { _, v, fromUser ->
            if (fromUser) {
                holder.textShadowStrength.text = "Shadow / Vignette: ${v.toInt()}%"
                prefs.edit().putFloat(PresetStore.KEY_OVERLAY_SHADOW_ALPHA, v).apply()
                Globals.overlayShadowAlpha = v
                Globals.notifyStateChanged()
            }
        }

        holder.switchAlerts.isChecked = Globals.showNotifications
        holder.switchAlerts.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("show_notifications", checked).apply()
            Globals.showNotifications = checked
            Globals.alertsEnabled = checked
            Globals.notifyStateChanged()
        }

        holder.switchHideOngoing.isChecked = Globals.alertIgnoreOngoing
        holder.switchHideOngoing.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("alert_ignore_ongoing", checked).apply()
            Globals.alertIgnoreOngoing = checked
        }

        holder.switchAlertsScroll.isChecked = Globals.alertMarqueeInfinite
        holder.switchAlertsScroll.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("alert_marquee_infinite", checked).apply()
            Globals.alertMarqueeInfinite = checked
            Globals.notifyStateChanged()
        }

        val timeout = CarouselSheets.snapToStep(Globals.alertTimeoutSec.toFloat(), 5f, 60f, 5f)
        holder.sliderTimeout.value = timeout
        holder.textAlertTimeout.text = "Display Time: ${timeout.toInt()}s"
        holder.sliderTimeout.addOnChangeListener { _, v, fromUser ->
            if (fromUser) {
                val sec = v.toInt()
                holder.textAlertTimeout.text = "Display Time: ${sec}s"
                prefs.edit().putInt("alert_timeout_sec", sec).apply()
                Globals.alertTimeoutSec = sec
            }
        }

        holder.btnAppRules.setOnClickListener {
            startActivity(Intent(this, AppFilterActivity::class.java))
        }
        holder.btnNotifAccess.setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
    }

    private fun populateSwatches(container: LinearLayout, colors: IntArray, selected: Int, onPick: (Int) -> Unit) {
        container.removeAllViews()
        val d = resources.displayMetrics.density
        val size = (32 * d).toInt()
        val margin = (8 * d).toInt()
        colors.forEach { color ->
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = margin }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(
                        if (color == selected) (3 * d).toInt() else (1 * d).toInt(),
                        if (color == selected) Color.WHITE else Color.parseColor("#323242")
                    )
                }
                setOnClickListener {
                    onPick(color)
                    populateSwatches(container, colors, color, onPick)
                }
            }
            container.addView(dot)
        }
    }
}
