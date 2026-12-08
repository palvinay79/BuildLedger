package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.auth.CountryCodeCatalog
import com.example.di.AppContainer
import com.example.di.configureAppCheck
import com.example.domain.i18n.AppLocaleManager
import com.example.domain.notifications.NotificationNavTarget
import com.example.domain.util.Formatters
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.AuthViewModel
import com.example.ui.navigation.BuildLedgerApp
import com.example.ui.onboarding.InitialSetupScreen
import com.example.ui.theme.BuildLedgerTheme
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val pendingNavTarget = MutableStateFlow<NotificationNavTarget?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapBaseContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        AppLocaleManager.init(applicationContext)
        enableEdgeToEdge()
        captureNotificationIntent(intent)

        val container = AppContainer(applicationContext)

        setContent {
            val appContainer = remember { container }
            val selectedLanguageTag by AppLocaleManager.selectedTagFlow.collectAsStateWithLifecycle()
            val effectiveLocale = remember(selectedLanguageTag) {
                val loc = AppLocaleManager.resolveLocale(selectedLanguageTag)
                Locale.setDefault(loc)
                loc
            }
            val localizedConfig = remember(selectedLanguageTag) {
                AppLocaleManager.createLocalizedConfiguration(this@MainActivity, selectedLanguageTag)
            }
            val localizedContext = remember(selectedLanguageTag) {
                AppLocaleManager.localizedContext(this@MainActivity, selectedLanguageTag)
            }
            val layoutDirection = remember(selectedLanguageTag, effectiveLocale) {
                if (AppLocaleManager.isRtl(effectiveLocale, selectedLanguageTag)) {
                    LayoutDirection.Rtl
                } else {
                    LayoutDirection.Ltr
                }
            }

            val themeMode by appContainer.themePreferences.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM
            )
            val availableCurrencies by appContainer.currencyRepository.allCurrencies.collectAsStateWithLifecycle(
                initialValue = Formatters.builtInCurrencies
            )
            val session by appContainer.authRepository.session.collectAsStateWithLifecycle()
            val isCheckingSession by appContainer.authRepository.isCheckingSession.collectAsStateWithLifecycle()
            val navTarget by pendingNavTarget.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                appContainer.adsConsentManager.gatherConsentAndInitialize(this@MainActivity)
            }

            LaunchedEffect(Unit) {
                appContainer.repository.ensureDefaultCategories()
                appContainer.authRepository.restoreSession()
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection
            ) {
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
                            val detectedCountry = remember {
                                CountryCodeCatalog.detectDefaultCountry(applicationContext)
                            }
                            val authViewModel: AuthViewModel = viewModel(
                                factory = AuthViewModel.factory(
                                    authRepository = appContainer.authRepository,
                                    initialCountry = detectedCountry
                                )
                            )
                            AuthScreen(viewModel = authViewModel)
                        }

                        else -> {
                            val activeSession = session!!
                            key(activeSession.uid) {
                                val setupCompleted by remember(activeSession.uid) {
                                    appContainer.themePreferences.isInitialSetupCompleted(activeSession.uid)
                                }.collectAsStateWithLifecycle(initialValue = null)

                                when (setupCompleted) {
                                    null -> {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(MaterialTheme.colorScheme.background),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator()
                                        }
                                    }

                                    false -> {
                                        InitialSetupScreen(
                                            availableCurrencies = availableCurrencies,
                                            onComplete = { resolved ->
                                                scope.launch {
                                                    AppLocaleManager.setLanguage(applicationContext, resolved.languageTag)
                                                    appContainer.authRepository.syncPreferredCurrency(resolved.currencyCode)
                                                    appContainer.repository.updateAllProjectsCurrency(resolved.currencyCode)
                                                    appContainer.authRepository.syncPreferredMeasurementUnit(resolved.measurementUnit)
                                                    appContainer.themePreferences.markInitialSetupCompleted(activeSession.uid)
                                                }
                                            }
                                        )
                                    }

                                    true -> {
                                        BuildLedgerApp(
                                            container = appContainer,
                                            session = activeSession,
                                            themeMode = themeMode,
                                            pendingNavTarget = navTarget,
                                            onConsumeNavTarget = { pendingNavTarget.value = null },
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
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationIntent(intent)
    }

    private fun captureNotificationIntent(intent: Intent?) {
        val target = NotificationNavTarget.fromIntent(intent) ?: return
        pendingNavTarget.value = target
        NotificationNavTarget.clearExtras(intent)
    }
}
