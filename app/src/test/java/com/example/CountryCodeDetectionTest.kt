package com.example

import android.content.Context
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.auth.CountryCodeCatalog
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CountryCodeDetectionTest {

    @Test
    fun resolvesCandidatesInPriorityOrderWithSafeFallback() {
        // Network country wins over SIM and locale
        val fromNetwork = CountryCodeCatalog.resolveCountryFromCandidates("ae", "in", "US")
        assertEquals("AE", fromNetwork.iso)
        assertEquals("+971", fromNetwork.dialCode)

        // SIM country wins when network is blank
        val fromSim = CountryCodeCatalog.resolveCountryFromCandidates("", "gb", "US")
        assertEquals("GB", fromSim.iso)
        assertEquals("+44", fromSim.dialCode)

        // Locale wins when telephony values are blank or unknown
        val fromLocale = CountryCodeCatalog.resolveCountryFromCandidates(null, "ZZ", "de")
        assertEquals("DE", fromLocale.iso)
        assertEquals("+49", fromLocale.dialCode)

        // Falls back cleanly to defaultCountry when all candidates are empty/unrecognized
        val fallback = CountryCodeCatalog.resolveCountryFromCandidates(null, "", "XX")
        assertEquals(CountryCodeCatalog.defaultCountry, fallback)
    }

    @Test
    fun detectDefaultCountryReadsNetworkSimAndLocaleWithoutPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val shadowTelephony = Shadows.shadowOf(telephonyManager)
        val originalLocale = Locale.getDefault()

        try {
            // 1. Network country ISO (e.g., user in United Kingdom)
            shadowTelephony.setPhoneType(TelephonyManager.PHONE_TYPE_GSM)
            shadowTelephony.setNetworkCountryIso("gb")
            shadowTelephony.setSimCountryIso("in")
            assertEquals("GB", CountryCodeCatalog.detectDefaultCountry(context).iso)
            assertEquals("+44", CountryCodeCatalog.detectDefaultCountry(context).dialCode)

            // 2. SIM country ISO fallback when network is unavailable
            shadowTelephony.setNetworkCountryIso("")
            shadowTelephony.setSimCountryIso("ca")
            assertEquals("CA", CountryCodeCatalog.detectDefaultCountry(context).iso)
            assertEquals("+1", CountryCodeCatalog.detectDefaultCountry(context).dialCode)

            // 3. Device locale fallback when neither network nor SIM is present
            shadowTelephony.setNetworkCountryIso("")
            shadowTelephony.setSimCountryIso("")
            Locale.setDefault(Locale.US)
            val config = context.resources.configuration
            config.setLocale(Locale.US)
            assertEquals("US", CountryCodeCatalog.detectDefaultCountry(context).iso)
            assertEquals("+1", CountryCodeCatalog.detectDefaultCountry(context).dialCode)
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
