package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.di.AppContainer
import com.example.di.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.AuthViewModel
import com.example.ui.navigation.BuildLedgerApp
import com.example.ui.theme.BuildLedgerTheme
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        val container = AppContainer(applicationContext)

        setContent {
            val appContainer = remember { container }
            val themeMode by appContainer.themePreferences.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM
            )
            val session by appContainer.authRepository.session.collectAsStateWithLifecycle()
            val isCheckingSession by appContainer.authRepository.isCheckingSession.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                appContainer.repository.ensureDefaultCategories()
                appContainer.authRepository.restoreSession()
            }

            BuildLedgerTheme(themeMode = themeMode) {
                when {
                    isCheckingSession -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    session == null -> {
                        val authViewModel: AuthViewModel = viewModel(
                            factory = AuthViewModel.factory(appContainer.authRepository)
                        )
                        AuthScreen(viewModel = authViewModel)
                    }

                    else -> {
                        val activeSession = session!!
                        key(activeSession.uid) {
                            BuildLedgerApp(
                                container = appContainer,
                                session = activeSession,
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
                                },
                                onSelectThemeMode = { mode ->
                                    scope.launch {
                                        appContainer.themePreferences.setThemeMode(mode)
                                    }
                                },
                                onSignOut = {
                                    // Session state flow clears automatically inside AuthRepository.signOut
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
