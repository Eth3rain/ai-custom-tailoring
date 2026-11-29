package com.eth3rain.customtailoring.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.TailoringApp
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.data.local.ThemeMode
import com.eth3rain.customtailoring.ui.navigation.MainScreen
import com.eth3rain.customtailoring.ui.theme.TailoringTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as TailoringApp).container
        setContent {
            val settings by container.settings.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            TailoringTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
                MainScreen()
            }
        }
    }
}
