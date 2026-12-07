package com.example.ads

import com.example.BuildConfig

data class ResolvedAdConfig(
    val appId: String,
    val bannerAdUnitId: String,
    val nativeAdUnitId: String,
    val interstitialAdUnitId: String,
    val usingTestIds: Boolean
)

/**
 * Centralized Google AdMob configuration helper.
 *
 * - Debug builds ALWAYS use Google's official test ad unit IDs to prevent accidental real-ad
 *   impressions or invalid clicks during development and QA.
 * - Release builds use production IDs injected via Gradle (.env / AI Studio Secrets panel) and
 *   fall back safely to official Google test IDs if unconfigured or malformed.
 */
object AdConfig {
    const val GOOGLE_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val GOOGLE_TEST_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
    const val GOOGLE_TEST_NATIVE_AD_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"
    const val GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    private val appIdPattern = Regex("^ca-app-pub-\\d{16}~\\d{10}$")
    private val adUnitIdPattern = Regex("^ca-app-pub-\\d{16}/\\d{10}$")

    fun isValidAppId(value: String?): Boolean =
        !value.isNullOrBlank() && appIdPattern.matches(value.trim())

    fun isValidAdUnitId(value: String?): Boolean =
        !value.isNullOrBlank() && adUnitIdPattern.matches(value.trim())

    fun resolveAdConfig(
        isDebug: Boolean,
        configuredAppId: String?,
        configuredBannerId: String?,
        configuredNativeId: String?,
        configuredInterstitialId: String? = null
    ): ResolvedAdConfig {
        val resolvedAppId = configuredAppId?.trim()?.takeIf { isValidAppId(it) } ?: GOOGLE_TEST_APP_ID

        if (isDebug) {
            return ResolvedAdConfig(
                appId = resolvedAppId,
                bannerAdUnitId = GOOGLE_TEST_BANNER_AD_UNIT_ID,
                nativeAdUnitId = GOOGLE_TEST_NATIVE_AD_UNIT_ID,
                interstitialAdUnitId = GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID,
                usingTestIds = true
            )
        }

        val resolvedBannerId = configuredBannerId?.trim()?.takeIf { isValidAdUnitId(it) }
            ?: GOOGLE_TEST_BANNER_AD_UNIT_ID
        val resolvedNativeId = configuredNativeId?.trim()?.takeIf { isValidAdUnitId(it) }
            ?: GOOGLE_TEST_NATIVE_AD_UNIT_ID
        val resolvedInterstitialId = configuredInterstitialId?.trim()?.takeIf { isValidAdUnitId(it) }
            ?: GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID

        val usingTestIds =
            resolvedAppId == GOOGLE_TEST_APP_ID ||
                resolvedBannerId == GOOGLE_TEST_BANNER_AD_UNIT_ID ||
                resolvedNativeId == GOOGLE_TEST_NATIVE_AD_UNIT_ID ||
                resolvedInterstitialId == GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID

        return ResolvedAdConfig(
            appId = resolvedAppId,
            bannerAdUnitId = resolvedBannerId,
            nativeAdUnitId = resolvedNativeId,
            interstitialAdUnitId = resolvedInterstitialId,
            usingTestIds = usingTestIds
        )
    }

    fun current(): ResolvedAdConfig = resolveAdConfig(
        isDebug = BuildConfig.DEBUG,
        configuredAppId = BuildConfig.ADMOB_APP_ID,
        configuredBannerId = BuildConfig.ADMOB_BANNER_AD_UNIT_ID,
        configuredNativeId = BuildConfig.ADMOB_NATIVE_AD_UNIT_ID,
        configuredInterstitialId = BuildConfig.ADMOB_INTERSTITIAL_AD_UNIT_ID
    )
}
