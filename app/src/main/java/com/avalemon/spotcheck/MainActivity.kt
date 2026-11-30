package com.avalemon.spotcheck

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.avalemon.spotcheck.data.ThemeMode
import com.avalemon.spotcheck.ui.nav.AppNavHost
import com.avalemon.spotcheck.ui.theme.SpotCheckTheme

private val lightScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val darkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by (application as SpotCheckApp).container.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = null)
            // Draw nothing until the saved theme is read (a few ms), so there is no light-to-dark flash.
            val theme = settings?.theme ?: return@setContent
            val darkTheme = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status/nav bar icons follow the chosen theme, not just the system setting.
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(lightScrim, darkScrim) { darkTheme },
                )
                onDispose {}
            }
            SpotCheckTheme(darkTheme = darkTheme) {
                AppNavHost()
            }
        }
    }
}
