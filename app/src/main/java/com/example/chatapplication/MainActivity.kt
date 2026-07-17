package com.example.chatapplication

import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.chatapplication.auth.AppNavigation
import com.example.chatapplication.ui.theme.ChatApplicationTheme
import java.util.Locale

class MainActivity : ComponentActivity() {

    private var themeSelection by mutableStateOf(0)
    private lateinit var prefs: SharedPreferences
    
    // Store listener as property to prevent garbage collection
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        if (key == "theme") {
            themeSelection = p.getInt("theme", 0)
        }
        if (key == "language") {
            recreate() // Recreate activity to apply new language
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        themeSelection = prefs.getInt("theme", 0)
        val language = prefs.getString("language", "English (US)") ?: "English (US)"

        applyLocale(language)

        prefs.registerOnSharedPreferenceChangeListener(listener)

        setContent {
            val isDark = when (themeSelection) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }

            ChatApplicationTheme(darkTheme = isDark) {
                AppNavigation()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private fun applyLocale(language: String) {
        val localeCode = when (language) {
            "Bangla" -> "bn"
            "Español" -> "es"
            "Français" -> "fr"
            "Deutsch" -> "de"
            "हिन्दी (Hindi)" -> "hi"
            "日本語" -> "ja"
            "Português" -> "pt"
            else -> "en"
        }
        
        val locale = Locale(localeCode)
        Locale.setDefault(locale)
        val config = Configuration()
        config.setLocale(locale)
        @Suppress("DEPRECATION")
        baseContext.resources.updateConfiguration(config, baseContext.resources.displayMetrics)
    }
}
