package com.android.s22present

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider

class AppSettingsActivity : AppCompatActivity() {

    private fun getPreviewSizeLabel(size: Int): String {
        return when {
            size <= 220 -> "Small"
            size <= 250 -> "Medium"
            size <= 280 -> "Large"
            else -> "Maximum"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_app_settings)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainAppSettings)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val toolbar = findViewById<Toolbar>(R.id.toolbarAppSettings)
        toolbar.setNavigationOnClickListener {
            finish()
        }

        val sharedPrefs = getSharedPreferences("s22present_prefs", Context.MODE_PRIVATE)
        val density = resources.displayMetrics.density

        // Helper to dynamically highlight card strokes on D-Pad focus
        fun attachCardFocusGlow(control: android.view.View, card: MaterialCardView) {
            control.setOnFocusChangeListener { _, hasFocus ->
                card.strokeWidth = if (hasFocus) (2f * density).toInt() else (1f * density).toInt()
            }
        }

        val cardSettingsGroup = findViewById<MaterialCardView>(R.id.cardSettingsGroup)
        val cardAbout = findViewById<MaterialCardView>(R.id.cardAbout)

        // 1. Preview Size Slider (Small / Medium / Large / Maximum)
        val textPreviewSize = findViewById<TextView>(R.id.textPreviewSize)
        val sliderPreviewSize = findViewById<Slider>(R.id.sliderPreviewSize)
        val savedSize = sharedPrefs.getInt("preview_size_dp", 240).coerceIn(200, 300)
        
        sliderPreviewSize.value = savedSize.toFloat()
        textPreviewSize.text = "Preview Size: ${getPreviewSizeLabel(savedSize)}"
        attachCardFocusGlow(sliderPreviewSize, cardSettingsGroup)

        sliderPreviewSize.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val sizeInt = value.toInt()
                textPreviewSize.text = "Preview Size: ${getPreviewSizeLabel(sizeInt)}"
                sharedPrefs.edit().putInt("preview_size_dp", sizeInt).apply()
            }
        }

        // 2. Dark / Light Theme Toggle
        val switchDarkMode = findViewById<MaterialSwitch>(R.id.switchDarkMode)
        val isDark = sharedPrefs.getBoolean("dark_mode", true)
        switchDarkMode.isChecked = isDark
        attachCardFocusGlow(switchDarkMode, cardSettingsGroup)

        switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            sharedPrefs.edit().putBoolean("dark_mode", isChecked).apply()
            if (isChecked) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            } else {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
        }

        // 3. Notification Access Button
        val buttonNotificationAccess = findViewById<MaterialButton>(R.id.buttonNotificationAccess)
        attachCardFocusGlow(buttonNotificationAccess, cardSettingsGroup)
        buttonNotificationAccess.setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

        // 4. About Rookie - GitHub Link
        val buttonGithub = findViewById<MaterialButton>(R.id.buttonGithub)
        attachCardFocusGlow(buttonGithub, cardAbout)
        buttonGithub.setOnClickListener {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RookiexCookie"))
            startActivity(browserIntent)
        }
    }
}
