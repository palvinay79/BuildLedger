package com.example.data.auth

import android.content.Context
import android.os.Build
import android.telephony.TelephonyManager
import java.util.Locale

data class CountryCodeOption(
    val iso: String,
    val name: String,
    val dialCode: String,
    val flag: String
)

object CountryCodeCatalog {
    val all: List<CountryCodeOption> = listOf(
        CountryCodeOption("IN", "India", "+91", "\uD83C\uDDEE\uD83C\uDDF3"),
        CountryCodeOption("US", "United States", "+1", "\uD83C\uDDFA\uD83C\uDDF8"),
        CountryCodeOption("GB", "United Kingdom", "+44", "\uD83C\uDDEC\uD83C\uDDE7"),
        CountryCodeOption("AE", "United Arab Emirates", "+971", "\uD83C\uDDE6\uD83C\uDDEA"),
        CountryCodeOption("SA", "Saudi Arabia", "+966", "\uD83C\uDDF8\uD83C\uDDE6"),
        CountryCodeOption("CA", "Canada", "+1", "\uD83C\uDDE8\uD83C\uDDE6"),
        CountryCodeOption("AU", "Australia", "+61", "\uD83C\uDDE6\uD83C\uDDFA"),
        CountryCodeOption("DE", "Germany", "+49", "\uD83C\uDDE9\uD83C\uDDEA"),
        CountryCodeOption("FR", "France", "+33", "\uD83C\uDDEB\uD83C\uDDF7"),
        CountryCodeOption("SG", "Singapore", "+65", "\uD83C\uDDF8\uD83C\uDDEC"),
        CountryCodeOption("MY", "Malaysia", "+60", "\uD83C\uDDF2\uD83C\uDDFE"),
        CountryCodeOption("QA", "Qatar", "+974", "\uD83C\uDDF6\uD83C\uDDE6"),
        CountryCodeOption("OM", "Oman", "+968", "\uD83C\uDDF4\uD83C\uDDF2"),
        CountryCodeOption("KW", "Kuwait", "+965", "\uD83C\uDDF0\uD83C\uDDFC"),
        CountryCodeOption("BH", "Bahrain", "+973", "\uD83C\uDDE7\uD83C\uDDED"),
        CountryCodeOption("PK", "Pakistan", "+92", "\uD83C\uDDF5\uD83C\uDDF0"),
        CountryCodeOption("BD", "Bangladesh", "+880", "\uD83C\uDDE7\uD83C\uDDE9"),
        CountryCodeOption("NP", "Nepal", "+977", "\uD83C\uDDF3\uD83C\uDDF5"),
        CountryCodeOption("LK", "Sri Lanka", "+94", "\uD83C\uDDF1\uD83C\uDDF0"),
        CountryCodeOption("PH", "Philippines", "+63", "\uD83C\uDDF5\uD83C\uDDED"),
        CountryCodeOption("ID", "Indonesia", "+62", "\uD83C\uDDEE\uD83C\uDDE9"),
        CountryCodeOption("VN", "Vietnam", "+84", "\uD83C\uDDFB\uD83C\uDDF3"),
        CountryCodeOption("TH", "Thailand", "+66", "\uD83C\uDDF9\uD83C\uDDED"),
        CountryCodeOption("JP", "Japan", "+81", "\uD83C\uDDEF\uD83C\uDDF5"),
        CountryCodeOption("KR", "South Korea", "+82", "\uD83C\uDDF0\uD83C\uDDF7"),
        CountryCodeOption("CN", "China", "+86", "\uD83C\uDDE8\uD83C\uDDF3"),
        CountryCodeOption("HK", "Hong Kong", "+852", "\uD83C\uDDED\uD83C\uDDF0"),
        CountryCodeOption("TW", "Taiwan", "+886", "\uD83C\uDDF9\uD83C\uDDFC"),
        CountryCodeOption("ZA", "South Africa", "+27", "\uD83C\uDDFF\uD83C\uDDE6"),
        CountryCodeOption("NG", "Nigeria", "+234", "\uD83C\uDDF3\uD83C\uDDEC"),
        CountryCodeOption("KE", "Kenya", "+254", "\uD83C\uDDF0\uD83C\uDDEA"),
        CountryCodeOption("EG", "Egypt", "+20", "\uD83C\uDDEA\uD83C\uDDEC"),
        CountryCodeOption("GH", "Ghana", "+233", "\uD83C\uDDEC\uD83C\uDDED"),
        CountryCodeOption("MA", "Morocco", "+212", "\uD83C\uDDF2\uD83C\uDDE6"),
        CountryCodeOption("BR", "Brazil", "+55", "\uD83C\uDDE7\uD83C\uDDF7"),
        CountryCodeOption("MX", "Mexico", "+52", "\uD83C\uDDF2\uD83C\uDDFD"),
        CountryCodeOption("AR", "Argentina", "+54", "\uD83C\uDDE6\uD83C\uDDF7"),
        CountryCodeOption("CO", "Colombia", "+57", "\uD83C\uDDE8\uD83C\uDDF4"),
        CountryCodeOption("CL", "Chile", "+56", "\uD83C\uDDE8\uD83C\uDDF1"),
        CountryCodeOption("PE", "Peru", "+51", "\uD83C\uDDF5\uD83C\uDDEA"),
        CountryCodeOption("ES", "Spain", "+34", "\uD83C\uDDEA\uD83C\uDDF8"),
        CountryCodeOption("IT", "Italy", "+39", "\uD83C\uDDEE\uD83C\uDDF9"),
        CountryCodeOption("PT", "Portugal", "+351", "\uD83C\uDDF5\uD83C\uDDF9"),
        CountryCodeOption("NL", "Netherlands", "+31", "\uD83C\uDDF3\uD83C\uDDF1"),
        CountryCodeOption("BE", "Belgium", "+32", "\uD83C\uDDE7\uD83C\uDDEA"),
        CountryCodeOption("CH", "Switzerland", "+41", "\uD83C\uDDE8\uD83C\uDDED"),
        CountryCodeOption("AT", "Austria", "+43", "\uD83C\uDDE6\uD83C\uDDF9"),
        CountryCodeOption("SE", "Sweden", "+46", "\uD83C\uDDF8\uD83C\uDDEA"),
        CountryCodeOption("NO", "Norway", "+47", "\uD83C\uDDF3\uD83C\uDDF4"),
        CountryCodeOption("DK", "Denmark", "+45", "\uD83C\uDDE9\uD83C\uDDF0"),
        CountryCodeOption("FI", "Finland", "+358", "\uD83C\uDDEB\uD83C\uDDEE"),
        CountryCodeOption("IE", "Ireland", "+353", "\uD83C\uDDEE\uD83C\uDDEA"),
        CountryCodeOption("NZ", "New Zealand", "+64", "\uD83C\uDDF3\uD83C\uDDFF"),
        CountryCodeOption("TR", "Turkey", "+90", "\uD83C\uDDF9\uD83C\uDDF7"),
        CountryCodeOption("PL", "Poland", "+48", "\uD83C\uDDF5\uD83C\uDDF1"),
        CountryCodeOption("CZ", "Czechia", "+420", "\uD83C\uDDE8\uD83C\uDDFF"),
        CountryCodeOption("RO", "Romania", "+40", "\uD83C\uDDF7\uD83C\uDDF4"),
        CountryCodeOption("GR", "Greece", "+30", "\uD83C\uDDEC\uD83C\uDDF7"),
        CountryCodeOption("UA", "Ukraine", "+380", "\uD83C\uDDFA\uD83C\uDDE6"),
        CountryCodeOption("IL", "Israel", "+972", "\uD83C\uDDEE\uD83C\uDDF1")
    )

    val defaultCountry: CountryCodeOption = all.first()

    fun findByIsoOrNull(iso: String?): CountryCodeOption? {
        val cleaned = iso?.trim()?.uppercase(Locale.US).orEmpty()
        if (cleaned.length != 2) return null
        return all.firstOrNull { it.iso.equals(cleaned, ignoreCase = true) }
    }

    fun findByIso(iso: String): CountryCodeOption {
        return findByIsoOrNull(iso) ?: defaultCountry
    }

    /**
     * Resolves the first recognized ISO-3166-1 alpha-2 country code from ordered candidates,
     * falling back to [defaultCountry] if none match.
     */
    fun resolveCountryFromCandidates(vararg isoCandidates: String?): CountryCodeOption {
        for (candidate in isoCandidates) {
            val match = findByIsoOrNull(candidate)
            if (match != null) return match
        }
        return defaultCountry
    }

    /**
     * Detects the user's likely country without requesting location or phone permissions:
     * 1. Cellular network country ([TelephonyManager.getNetworkCountryIso]) - reflects current country.
     * 2. SIM card country ([TelephonyManager.getSimCountryIso]) - accurate even indoors/offline.
     * 3. Device region locale ([Configuration.getLocales] / [Locale.getDefault]) - works on Wi-Fi-only devices.
     * 4. Safe fallback to [defaultCountry].
     */
    fun detectDefaultCountry(context: Context): CountryCodeOption {
        val telephonyManager = runCatching {
            context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()

        val networkIso = runCatching {
            if (telephonyManager != null && telephonyManager.phoneType != TelephonyManager.PHONE_TYPE_CDMA) {
                telephonyManager.networkCountryIso
            } else {
                null
            }
        }.getOrNull()

        val simIso = runCatching { telephonyManager?.simCountryIso }.getOrNull()

        val configLocaleIso = runCatching {
            val config = context.applicationContext.resources.configuration
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                if (!config.locales.isEmpty) config.locales[0]?.country else null
            } else {
                @Suppress("DEPRECATION")
                config.locale?.country
            }
        }.getOrNull()

        val defaultLocaleIso = runCatching { Locale.getDefault().country }.getOrNull()

        return resolveCountryFromCandidates(
            networkIso,
            simIso,
            configLocaleIso,
            defaultLocaleIso
        )
    }
}
