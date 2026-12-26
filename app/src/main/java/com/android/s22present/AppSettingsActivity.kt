package com.android.s22present

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.android.s22present.data.PresetStore
import com.android.s22present.ui.CarouselSheets
import com.google.android.material.button.MaterialButton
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
        toolbar.setNavigationOnClickListener { finish() }

        val sharedPrefs = getSharedPreferences(PresetStore.PREFS_NAME, Context.MODE_PRIVATE)

        // Home Preview Size slider
        val textPreviewSize = findViewById<TextView>(R.id.textPreviewSize)
        val sliderPreviewSize = findViewById<Slider>(R.id.sliderPreviewSize)
        val savedSize = CarouselSheets.snapToStep(
            sharedPrefs.getInt("preview_size_dp", 240).toFloat(),
            200f,
            300f,
            10f
        )

        sliderPreviewSize.value = savedSize
        textPreviewSize.text = "Size: ${getPreviewSizeLabel(savedSize.toInt())}"

        sliderPreviewSize.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val sizeInt = value.toInt()
                textPreviewSize.text = "Size: ${getPreviewSizeLabel(sizeInt)}"
                sharedPrefs.edit().putInt("preview_size_dp", sizeInt).apply()
            }
        }

        findViewById<MaterialButton>(R.id.buttonGithub).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/RookiexCookie")))
        }

        findViewById<MaterialButton>(R.id.buttonMochiRepo).setOnClickListener {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/RookiexCookie/flipface-mochi-pack")
                )
            )
        }
    }
}
