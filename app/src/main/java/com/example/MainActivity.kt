package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.di.AppContainer
import com.example.ui.navigation.BuildLedgerApp
import com.example.ui.theme.BuildLedgerTheme
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = AppContainer(applicationContext)

        setContent {
            val appContainer = remember { container }
            val themeMode by appContainer.themePreferences.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM
            )
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                appContainer.repository.ensureDefaultCategories()
            }

            BuildLedgerTheme(themeMode = themeMode) {
                BuildLedgerApp(
                    container = appContainer,
                    themeMode = themeMode,
                    onCycleThemeMode = {
                        val next = when (themeMode) {
                            ThemeMode.SYSTEM -> ThemeMode.LIGHT
                            ThemeMode.LIGHT -> ThemeMode.DARK
                            ThemeMode.DARK -> ThemeMode.SYSTEM
                        }
                        scope.launch {
                            appContainer.themePreferences.setThemeMode(next)
                        }
                    }
                )
            }
        }
    }
}
