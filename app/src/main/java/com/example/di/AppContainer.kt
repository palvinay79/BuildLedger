package com.example.di

import android.content.Context
import com.example.data.auth.AuthRepository
import com.example.data.auth.UserProfileFirestoreRepository
import com.example.data.local.BuildLedgerDatabase
import com.example.data.repository.ConstructionRepository
import com.example.data.repository.CurrencyRepository
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.repository.SiteManagementRepository
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.domain.ai.ReceiptScannerService
import com.example.domain.pdf.ConstructionPdfGenerator

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: BuildLedgerDatabase by lazy {
        BuildLedgerDatabase.getInstance(appContext)
    }

    val cloudSyncEngine: CloudSyncEngine by lazy {
        FirestoreCloudSyncEngine(appContext, database)
    }

    val repository: ConstructionRepository by lazy {
        OfflineFirstConstructionRepository(database, cloudSyncEngine)
    }

    val siteManagementRepository: SiteManagementRepository by lazy {
        SiteManagementRepository(database, repository, cloudSyncEngine)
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
            firestoreProfiles = firestoreProfiles
        )
    }

    val pdfGenerator: ConstructionPdfGenerator by lazy {
        ConstructionPdfGenerator(appContext)
    }

    val receiptScannerService: ReceiptScannerService by lazy {
        ReceiptScannerService()
    }
}
