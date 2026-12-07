package com.example.di

import android.content.Context
import com.example.ads.AdsConsentManager
import com.example.ads.InterstitialAdManager
import com.example.data.auth.AuthRepository
import com.example.data.auth.UserProfileFirestoreRepository
import com.example.data.local.BuildLedgerDatabase
import com.example.data.repository.ConstructionRepository
import com.example.data.repository.CurrencyRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.NotificationSettingsRepository
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.repository.SiteManagementRepository
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.domain.ai.ReceiptScannerService
import com.example.domain.notifications.LocalNotificationPublisher
import com.example.domain.notifications.NotificationAlertEngine
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.pdf.ConstructionPdfGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: BuildLedgerDatabase by lazy {
        BuildLedgerDatabase.getInstance(appContext)
    }

    val notificationSettingsRepository: NotificationSettingsRepository by lazy {
        NotificationSettingsRepository(appContext)
    }

    val notificationPublisher: LocalNotificationPublisher by lazy {
        LocalNotificationPublisher(appContext)
    }

    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(appContext)
    }

    val cloudSyncEngine: CloudSyncEngine by lazy {
        FirestoreCloudSyncEngine(appContext, database, notificationSettingsRepository).apply {
            setOnSyncCompletedListener { uid ->
                notificationRepository.rescheduleActiveRemindersForUser(uid)
                notificationRepository.evaluateAlertsNow(uid, postSystemNotifications = true)
            }
        }
    }

    val notificationAlertEngine: NotificationAlertEngine by lazy {
        NotificationAlertEngine(
            database = database,
            publisher = notificationPublisher,
            syncEngine = cloudSyncEngine
        )
    }

    val notificationRepository: NotificationRepository by lazy {
        NotificationRepository(
            appContext = appContext,
            database = database,
            settingsRepository = notificationSettingsRepository,
            scheduler = reminderScheduler,
            publisher = notificationPublisher,
            alertEngine = notificationAlertEngine,
            syncEngine = cloudSyncEngine
        )
    }

    private fun triggerBackgroundAlertEvaluation() {
        backgroundScope.launch {
            val uid = authRepository.session.value?.uid
                ?: notificationSettingsRepository.getActiveNotificationUserId()
                ?: return@launch
            runCatching {
                notificationRepository.evaluateAlertsNow(uid, postSystemNotifications = true)
            }
        }
    }

    val repository: ConstructionRepository by lazy {
        OfflineFirstConstructionRepository(
            database = database,
            syncEngine = cloudSyncEngine,
            onDataMutated = ::triggerBackgroundAlertEvaluation
        )
    }

    val siteManagementRepository: SiteManagementRepository by lazy {
        SiteManagementRepository(
            database = database,
            constructionRepository = repository,
            syncEngine = cloudSyncEngine,
            onDataMutated = ::triggerBackgroundAlertEvaluation
        )
    }

    val themePreferences: ThemePreferencesRepository by lazy {
        ThemePreferencesRepository(appContext)
    }

    val currencyRepository: CurrencyRepository by lazy {
        CurrencyRepository(
            customCurrencyDao = database.customCurrencyDao(),
            preferences = themePreferences,
            syncEngine = cloudSyncEngine
        )
    }

    val firestoreProfiles: UserProfileFirestoreRepository by lazy {
        UserProfileFirestoreRepository(appContext)
    }

    val authRepository: AuthRepository by lazy {
        AuthRepository(
            appContext = appContext,
            localUserDao = database.localUserDao(),
            preferences = themePreferences,
            firestoreProfiles = firestoreProfiles,
            syncEngine = cloudSyncEngine
        )
    }

    val pdfGenerator: ConstructionPdfGenerator by lazy {
        ConstructionPdfGenerator(appContext)
    }

    val receiptScannerService: ReceiptScannerService by lazy {
        ReceiptScannerService()
    }

    val adsConsentManager: AdsConsentManager by lazy {
        AdsConsentManager(appContext)
    }

    val interstitialAdManager: InterstitialAdManager by lazy {
        InterstitialAdManager(appContext)
    }
}
