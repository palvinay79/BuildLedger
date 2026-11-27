package com.example.data.repository

import com.example.data.local.CustomCurrencyDao
import com.example.data.local.CustomCurrencyEntity
import com.example.data.sync.CloudSyncEngine
import com.example.data.sync.OfflineOnlySyncEngine
import com.example.domain.util.CurrencyOption
import com.example.domain.util.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.util.Locale

class CurrencyRepository(
    private val customCurrencyDao: CustomCurrencyDao,
    private val preferences: ThemePreferencesRepository,
    private val syncEngine: CloudSyncEngine = OfflineOnlySyncEngine()
) {
    val activeCurrencyCode: Flow<String> = preferences.preferredCurrency

    val allCurrencies: Flow<List<CurrencyOption>> = customCurrencyDao.observeAll()
        .map { customList ->
            val customOptions = customList.map { entity ->
                CurrencyOption(
                    code = entity.code.uppercase(Locale.US),
                    symbol = entity.symbol,
                    label = "${entity.code.uppercase(Locale.US)} (${entity.symbol.trim()}) - ${entity.name}",
                    isCustom = true
                )
            }
            Formatters.updateCustomCurrencies(customOptions)
            Formatters.allCurrencies()
        }
        .onEach { /* Keeps Formatters registry hydrated whenever observed */ }

    suspend fun setActiveCurrency(code: String) {
        preferences.setPreferredCurrency(code)
    }

    suspend fun addCustomCurrency(code: String, symbol: String, name: String): Result<CurrencyOption> {
        val cleanCode = code.trim().uppercase(Locale.US).filter { it.isLetter() }
        val cleanSymbol = symbol.trim()
        val cleanName = name.trim()

        if (cleanCode.length !in 2..6) {
            return Result.failure(IllegalArgumentException("Currency code must be 2–6 letters (e.g. QAR, KWD)."))
        }
        if (cleanSymbol.isEmpty() || cleanSymbol.length > 8) {
            return Result.failure(IllegalArgumentException("Enter a currency symbol (1–8 characters)."))
        }
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Enter a descriptive currency name."))
        }

        val normalizedSymbol = if (cleanSymbol.length > 1 && !cleanSymbol.endsWith(" ")) {
            "$cleanSymbol "
        } else {
            cleanSymbol
        }
        val entity = CustomCurrencyEntity(
            code = cleanCode,
            symbol = normalizedSymbol,
            name = cleanName.take(48)
        )
        customCurrencyDao.upsert(entity)
        syncEngine.scheduleCustomCurrencyUpsert(cleanCode)
        val option = CurrencyOption(
            code = cleanCode,
            symbol = normalizedSymbol,
            label = "$cleanCode (${cleanSymbol}) - $cleanName",
            isCustom = true
        )
        preferences.setPreferredCurrency(cleanCode)
        return Result.success(option)
    }

    suspend fun deleteCustomCurrency(code: String) {
        val clean = code.trim().uppercase(Locale.US)
        customCurrencyDao.deleteByCode(clean)
        syncEngine.scheduleCustomCurrencyDelete(clean)
    }
}
