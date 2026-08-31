package com.android.s22present

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppInfoItem(
    val name: String,
    val packageName: String,
    val icon: Drawable
)

class AppFilterActivity : AppCompatActivity() {

    private lateinit var recyclerApps: RecyclerView
    private lateinit var progressLoading: ProgressBar
    private lateinit var adapter: AppAdapter

    private var appList: List<AppInfoItem> = emptyList()
    private val priorityPackages = mutableSetOf<String>()
    private val blacklistedPackages = mutableSetOf<String>()

    private var currentModeIsPriority = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_app_filter)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainAppFilter)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val toolbar = findViewById<Toolbar>(R.id.toolbarAppFilter)
        toolbar.setNavigationOnClickListener { finish() }

        recyclerApps = findViewById(R.id.recyclerApps)
        progressLoading = findViewById(R.id.progressLoading)
        recyclerApps.layoutManager = LinearLayoutManager(this)

        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        priorityPackages.addAll(sharedPrefs.getStringSet("alert_priority_packages", emptySet()) ?: emptySet())
        blacklistedPackages.addAll(sharedPrefs.getStringSet("alert_blacklisted_packages", emptySet()) ?: emptySet())

        val toggleGroup = findViewById<MaterialButtonToggleGroup>(R.id.toggleGroupFilterMode)
        toggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                currentModeIsPriority = (checkedId == R.id.buttonTabPriority)
                adapter.notifyDataSetChanged()
            }
        }

        adapter = AppAdapter()
        recyclerApps.adapter = adapter

        loadApps()
    }

    private fun loadApps() {
        progressLoading.visibility = View.VISIBLE
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = packageManager

                // 1. Query all launcher apps (WhatsApp, YouTube, Chrome, Phone, Messages, etc.)
                val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
                val appsFromLauncher = resolveInfos.map { ri ->
                    AppInfoItem(
                        name = ri.loadLabel(pm).toString(),
                        packageName = ri.activityInfo.packageName,
                        icon = ri.loadIcon(pm)
                    )
                }

                // 2. Query all installed non-system apps
                val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                val appsFromInstalled = installed.filter { app ->
                    app.packageName != packageName && (app.flags and ApplicationInfo.FLAG_SYSTEM == 0)
                }.map { app ->
                    AppInfoItem(
                        name = app.loadLabel(pm).toString(),
                        packageName = app.packageName,
                        icon = app.loadIcon(pm)
                    )
                }

                // Merge, filter self, deduplicate by package name, and sort alphabetically
                (appsFromLauncher + appsFromInstalled)
                    .filter { it.packageName != packageName }
                    .distinctBy { it.packageName }
                    .sortedBy { it.name.lowercase() }
            }
            appList = apps
            progressLoading.visibility = View.GONE
            adapter.notifyDataSetChanged()
        }
    }

    override fun onPause() {
        super.onPause()
        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        sharedPrefs.edit()
            .putStringSet("alert_priority_packages", priorityPackages)
            .putStringSet("alert_blacklisted_packages", blacklistedPackages)
            .apply()

        Globals.priorityPackages = priorityPackages
        Globals.blacklistedPackages = blacklistedPackages
    }

    inner class AppAdapter : RecyclerView.Adapter<AppAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val card: MaterialCardView = view.findViewById(R.id.cardAppItem)
            val icon: ImageView = view.findViewById(R.id.imageAppIcon)
            val name: TextView = view.findViewById(R.id.textAppName)
            val pkg: TextView = view.findViewById(R.id.textAppPackage)
            val switchStatus: MaterialSwitch = view.findViewById(R.id.switchAppStatus)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_filter, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount(): Int = appList.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = appList[position]
            holder.name.text = item.name
            holder.pkg.text = item.packageName
            holder.icon.setImageDrawable(item.icon)

            val isChecked = if (currentModeIsPriority) {
                priorityPackages.contains(item.packageName)
            } else {
                blacklistedPackages.contains(item.packageName)
            }
            holder.switchStatus.isChecked = isChecked

            val density = holder.itemView.resources.displayMetrics.density
            holder.card.setOnFocusChangeListener { _, hasFocus ->
                holder.card.strokeWidth = if (hasFocus) (2.5f * density).toInt() else (1.5f * density).toInt()
            }

            holder.card.setOnClickListener {
                if (currentModeIsPriority) {
                    if (priorityPackages.contains(item.packageName)) {
                        priorityPackages.remove(item.packageName)
                        holder.switchStatus.isChecked = false
                    } else {
                        priorityPackages.add(item.packageName)
                        blacklistedPackages.remove(item.packageName) // Cannot be both
                        holder.switchStatus.isChecked = true
                    }
                } else {
                    if (blacklistedPackages.contains(item.packageName)) {
                        blacklistedPackages.remove(item.packageName)
                        holder.switchStatus.isChecked = false
                    } else {
                        blacklistedPackages.add(item.packageName)
                        priorityPackages.remove(item.packageName) // Cannot be both
                        holder.switchStatus.isChecked = true
                    }
                }
            }
        }
    }
}
