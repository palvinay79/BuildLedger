package com.example

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.ProjectEntity
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.repository.ThemePreferencesRepository
import com.example.domain.calculator.MeasurementUnit
import com.example.domain.i18n.AppLocaleManager
import com.example.domain.i18n.LanguageGroup
import com.example.domain.i18n.SupportedLanguages
import com.example.domain.util.Formatters
import com.example.ui.onboarding.InitialSetupDefaults
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalizationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AppLocaleManager.resetForTesting(Locale.US)
        context.getSharedPreferences("buildledger_locale_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        AppLocaleManager.resetForTesting(Locale.US)
    }

    @Test
    fun supportedLanguagesCatalogHasNoIndianGroupAndEnglishIsFirstAndDefault() {
        assertEquals(24, SupportedLanguages.all.size)
        val uniqueTags = SupportedLanguages.all.map { it.tag.lowercase(Locale.US) }.toSet()
        assertEquals(24, uniqueTags.size)

        // No Indian language group exists anymore
        assertFalse(LanguageGroup.entries.any { it.name.equals("INDIAN", ignoreCase = true) })
        assertTrue(SupportedLanguages.all.all { it.group == LanguageGroup.STANDARD })

        // English must be the very first and default language
        assertEquals("en", SupportedLanguages.all.first().tag)
        assertEquals("en", SupportedLanguages.defaultLanguage.tag)
        assertEquals("en", AppLocaleManager.getSavedTag(context))
        assertEquals("en", AppLocaleManager.selectedTagFlow.value)

        // Hindi and Urdu remain available in the unified list after English
        val english = SupportedLanguages.all.first { it.tag == "en" }
        val hindi = SupportedLanguages.all.first { it.tag == "hi" }
        val urdu = SupportedLanguages.all.first { it.tag == "ur" }
        assertTrue(SupportedLanguages.all.indexOf(hindi) > 0)
        assertTrue(SupportedLanguages.all.indexOf(urdu) > 0)
        assertEquals("🇬🇧", english.flag)
        assertEquals("🇮🇳", hindi.flag)
        assertEquals(listOf("hi"), SupportedLanguages.all.filter { it.flag == "🇮🇳" }.map { it.tag })
    }

    @Test
    fun all24LanguagesLoadValidTranslatedStrings() {
        val enCtx = AppLocaleManager.localizedContext(context, "en")
        val enProjects = enCtx.getString(R.string.nav_projects)
        val enAddExpense = enCtx.getString(R.string.action_add_expense)
        val enSettingsLang = enCtx.getString(R.string.settings_language)
        val enTagline = enCtx.getString(R.string.app_tagline)
        val enSetupWelcome = enCtx.getString(R.string.setup_welcome_title)

        assertEquals("Projects", enProjects)
        assertEquals("Add Expense", enAddExpense)
        assertEquals("App Language", enSettingsLang)
        assertTrue(enTagline.isNotBlank())
        assertTrue(enSetupWelcome.isNotBlank())

        for (lang in SupportedLanguages.all) {
            val localizedCtx = AppLocaleManager.localizedContext(context, lang.tag)
            val projects = localizedCtx.getString(R.string.nav_projects)
            val addExpense = localizedCtx.getString(R.string.action_add_expense)
            val settingsLang = localizedCtx.getString(R.string.settings_language)
            val tagline = localizedCtx.getString(R.string.app_tagline)
            val setupWelcome = localizedCtx.getString(R.string.setup_welcome_title)
            val stepText = localizedCtx.getString(R.string.setup_step_indicator, 1, 3)

            assertTrue("Empty nav_projects for ${lang.tag}", projects.isNotBlank())
            assertTrue("Empty action_add_expense for ${lang.tag}", addExpense.isNotBlank())
            assertTrue("Empty settings_language for ${lang.tag}", settingsLang.isNotBlank())
            assertTrue("Empty app_tagline for ${lang.tag}", tagline.isNotBlank())
            assertTrue("Empty setup_welcome_title for ${lang.tag}", setupWelcome.isNotBlank())
            assertTrue("Empty setup_step_indicator for ${lang.tag}", stepText.isNotBlank())

            if (lang.tag != "en") {
                assertNotEquals("nav_projects was not translated for ${lang.tag}", enProjects, projects)
                assertNotEquals("action_add_expense was not translated for ${lang.tag}", enAddExpense, addExpense)
                assertNotEquals("settings_language was not translated for ${lang.tag}", enSettingsLang, settingsLang)
                assertNotEquals("app_tagline was not translated for ${lang.tag}", enTagline, tagline)
            }
        }
    }

    @Test
    fun rtlDetectionMatchesArabicUrduPersianHebrewOnly() {
        val expectedRtl = setOf("ar", "ur", "fa", "iw")
        for (lang in SupportedLanguages.all) {
            val isRtl = AppLocaleManager.isRtl(AppLocaleManager.resolveLocale(lang.tag), lang.tag)
            if (lang.tag in expectedRtl) {
                assertTrue("Expected RTL for ${lang.tag}", isRtl)
            } else {
                assertFalse("Expected LTR for ${lang.tag}", isRtl)
            }
        }
        // BCP-47 alias for Hebrew ("he") and legacy Indonesian ("id")
        assertTrue(AppLocaleManager.isRtl(AppLocaleManager.resolveLocale("he"), "he"))
        assertFalse(AppLocaleManager.isRtl(AppLocaleManager.resolveLocale("id"), "id"))
    }

    @Test
    fun languageSelectionPersistsAcrossRestartAndSupportsSystemDefault() {
        AppLocaleManager.setLanguage(context, "hi")
        assertEquals("hi", AppLocaleManager.getSavedTag(context))
        assertEquals("hi", AppLocaleManager.selectedTagFlow.value)

        // Simulate cold start with fresh in-memory state
        AppLocaleManager.resetForTesting(Locale.US)
        AppLocaleManager.init(context)
        assertEquals("hi", AppLocaleManager.selectedTagFlow.value)
        val wrapped = AppLocaleManager.wrapBaseContext(context)
        assertEquals("hi", wrapped.resources.configuration.locales[0].language)

        // Switch back to System Default
        AppLocaleManager.setLanguage(context, SupportedLanguages.SYSTEM_DEFAULT_TAG)
        assertEquals(SupportedLanguages.SYSTEM_DEFAULT_TAG, AppLocaleManager.getSavedTag(context))
        assertEquals(Locale.US, AppLocaleManager.resolveLocale(SupportedLanguages.SYSTEM_DEFAULT_TAG))
    }

    @Test
    fun unknownLanguageSafelyFallsBackToEnglishWithoutCrashing() {
        AppLocaleManager.setLanguage(context, "xx-INVALID")
        assertEquals(SupportedLanguages.DEFAULT_LANGUAGE_TAG, AppLocaleManager.getSavedTag(context))

        val fallbackLocale = AppLocaleManager.resolveLocale("xx-INVALID")
        assertEquals(Locale.ENGLISH, fallbackLocale)

        val fallbackCtx = AppLocaleManager.localizedContext(context, "xx-INVALID")
        assertEquals("Projects", fallbackCtx.getString(R.string.nav_projects))
    }

    @Test
    fun localizedContextWrapperPreservesBaseContextChain() {
        val localized = AppLocaleManager.localizedContext(context, "ar")
        assertTrue(localized is ContextWrapper)
        assertEquals(context, (localized as ContextWrapper).baseContext)
        assertNotNull(localized.resources)
        assertNotEquals("Projects", localized.getString(R.string.nav_projects))
    }

    @Test
    fun formattersWorkCleanlyAcrossAll24Locales() {
        val sampleMillis = 1_735_689_600_000L // Jan 1, 2025
        val nowMillis = sampleMillis + 180_000L // +3 min
        for (lang in SupportedLanguages.all) {
            AppLocaleManager.setLanguage(context, lang.tag)
            val localizedCtx = AppLocaleManager.localizedContext(context, lang.tag)
            assertTrue(Formatters.formatDate(sampleMillis).isNotBlank())
            assertTrue(Formatters.formatDateTime(sampleMillis).isNotBlank())
            assertTrue(Formatters.formatTimeOfDay(10, 30).isNotBlank())
            assertTrue(Formatters.formatCurrency(12500.50, "USD").contains("$"))
            assertTrue(Formatters.formatRelativeTime(localizedCtx, sampleMillis, nowMillis).isNotBlank())
            assertTrue(Formatters.formatRelativeTime(localizedCtx, nowMillis - 10_000L, nowMillis).isNotBlank())
        }
    }

    @Test
    fun initialSetupDefaultsResolveToEnglishUsdInchesWhenSkippedOrUnselected() {
        // User taps Skip immediately (nothing selected)
        val skipped = InitialSetupDefaults.resolve(
            selectedLanguageTag = null,
            selectedCurrencyCode = null,
            selectedMeasurementUnit = null
        )
        assertEquals("en", skipped.languageTag)
        assertEquals("USD", skipped.currencyCode)
        assertEquals(MeasurementUnit.INCHES, skipped.measurementUnit)

        // User picks only language, skips rest
        val partial = InitialSetupDefaults.resolve(
            selectedLanguageTag = "hi",
            selectedCurrencyCode = "  ",
            selectedMeasurementUnit = null
        )
        assertEquals("hi", partial.languageTag)
        assertEquals("USD", partial.currencyCode)
        assertEquals(MeasurementUnit.INCHES, partial.measurementUnit)

        // User picks System Default, INR, and Feet explicitly
        val custom = InitialSetupDefaults.resolve(
            selectedLanguageTag = SupportedLanguages.SYSTEM_DEFAULT_TAG,
            selectedCurrencyCode = "inr",
            selectedMeasurementUnit = MeasurementUnit.FEET
        )
        assertEquals(SupportedLanguages.SYSTEM_DEFAULT_TAG, custom.languageTag)
        assertEquals("INR", custom.currencyCode)
        assertEquals(MeasurementUnit.FEET, custom.measurementUnit)
    }

    @Test
    fun initialSetupCompletionFlagIsScopedPerUser() = runBlocking {
        val prefsRepo = ThemePreferencesRepository(context)
        val userA = "user_setup_test_a"
        val userB = "user_setup_test_b"

        assertFalse(prefsRepo.isInitialSetupCompleted(userA).first())
        assertFalse(prefsRepo.isInitialSetupCompleted(userB).first())

        prefsRepo.markInitialSetupCompleted(userA)
        assertTrue(prefsRepo.isInitialSetupCompleted(userA).first())
        assertFalse(prefsRepo.isInitialSetupCompleted(userB).first())
    }

    @Test
    fun singleUnifiedCurrencyUpdatesAllProjectsNonDestructively() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = OfflineFirstConstructionRepository(db)
            val id1 = repo.saveProject(
                ProjectEntity(
                    syncId = "proj_curr_1",
                    name = "Villa North",
                    projectType = "Residential",
                    address = "Plot 1",
                    clientName = "Client A",
                    contactNumber = "111",
                    startDateMillis = 1_710_000_000_000L,
                    expectedCompletionDateMillis = 1_750_000_000_000L,
                    estimatedBudget = 100_000.0,
                    currencyCode = "USD"
                )
            )
            val id2 = repo.saveProject(
                ProjectEntity(
                    syncId = "proj_curr_2",
                    name = "Tower South",
                    projectType = "Commercial",
                    address = "Plot 2",
                    clientName = "Client B",
                    contactNumber = "222",
                    startDateMillis = 1_710_000_000_000L,
                    expectedCompletionDateMillis = 1_750_000_000_000L,
                    estimatedBudget = 250_000.0,
                    currencyCode = "EUR"
                )
            )

            repo.updateAllProjectsCurrency("INR")

            val allProjects = db.projectDao().getAllProjectsOnce()
            assertEquals(2, allProjects.size)
            assertEquals("INR", db.projectDao().getProjectById(id1)?.currencyCode)
            assertEquals("INR", db.projectDao().getProjectById(id2)?.currencyCode)
            assertEquals("proj_curr_1", db.projectDao().getProjectById(id1)?.syncId)
            assertEquals("proj_curr_2", db.projectDao().getProjectById(id2)?.syncId)
        } finally {
            db.close()
        }
    }
}
