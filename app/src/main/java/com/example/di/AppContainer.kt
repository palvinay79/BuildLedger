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
import com.example.domain.pdf.ConstructionPdfGenerator

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: BuildLedgerDatabase by lazy {
        BuildLedgerDatabase.getInstance(appContext)
    }

    val repository: ConstructionRepository by lazy {
        OfflineFirstConstructionRepository(database)
    }

    val siteManagementRepository: SiteManagementRepository by lazy {
        SiteManagementRepository(database, repository)
    }

    val themePreferences: ThemePreferencesRepository by lazy {
        ThemePreferencesRepository(appContext)
    }

    val currencyRepository: CurrencyRepository by lazy {
        CurrencyRepository(
            customCurrencyDao = database.customCurrencyDao(),
            preferences = themePreferences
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
}
