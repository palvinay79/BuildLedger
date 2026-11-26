package com.example.di

import android.content.Context
import com.example.data.local.BuildLedgerDatabase
import com.example.data.repository.ConstructionRepository
import com.example.data.repository.OfflineFirstConstructionRepository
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

    val themePreferences: ThemePreferencesRepository by lazy {
        ThemePreferencesRepository(appContext)
    }

    val pdfGenerator: ConstructionPdfGenerator by lazy {
        ConstructionPdfGenerator(appContext)
    }
}
