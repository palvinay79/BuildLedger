package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Abstraction around Google Mobile Ads [InterstitialAd] so loading, cooldowns, and navigation
 * continuation logic can be thoroughly verified in JVM unit tests without live ad requests.
 */
interface InterstitialAdHandle {
    fun show(
        activity: Activity,
        onDismissed: () -> Unit,
        onFailedToShow: (String) -> Unit
    )
}

interface InterstitialAdGateway {
    fun load(
        context: Context,
        adUnitId: String,
        onLoaded: (InterstitialAdHandle) -> Unit,
        onFailed: (String) -> Unit
    )
}

class GoogleInterstitialAdGateway : InterstitialAdGateway {
    override fun load(
        context: Context,
        adUnitId: String,
        onLoaded: (InterstitialAdHandle) -> Unit,
        onFailed: (String) -> Unit
    ) {
        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            context.applicationContext,
            adUnitId,
            request,
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(interstitialAd: InterstitialAd) {
                    onLoaded(GoogleInterstitialAdHandle(interstitialAd))
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    onFailed("${loadAdError.code}: ${loadAdError.message}")
                }
            }
        )
    }
}

private class GoogleInterstitialAdHandle(
    private val ad: InterstitialAd
) : InterstitialAdHandle {
    override fun show(
        activity: Activity,
        onDismissed: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        val completed = AtomicBoolean(false)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ad.fullScreenContentCallback = null
                if (completed.compareAndSet(false, true)) {
                    onDismissed()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                ad.fullScreenContentCallback = null
                if (completed.compareAndSet(false, true)) {
                    onFailedToShow("${adError.code}: ${adError.message}")
                }
            }
        }
        runCatching {
            ad.show(activity)
        }.onFailure { err ->
            ad.fullScreenContentCallback = null
            if (completed.compareAndSet(false, true)) {
                onFailedToShow(err.localizedMessage ?: "Unable to show interstitial ad")
            }
        }
    }
}

/**
 * Policy-compliant Google AdMob Interstitial Ad controller for BuildLedger.
 *
 * - Strictly respects UMP consent (`canRequestAds`).
 * - Preloads in the background and never blocks navigation when no ad is ready.
 * - Enforces a minimum cooldown ([minIntervalMillis], default 2 minutes) and natural transition
 *   pacing ([minTransitionsBetweenAds], default 3 top-level transitions) so ads stay unobtrusive.
 * - Automatically preloads the next interstitial after dismissal or display failure.
 */
class InterstitialAdManager(
    appContext: Context,
    private val gateway: InterstitialAdGateway = GoogleInterstitialAdGateway(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val minIntervalMillis: Long = DEFAULT_MIN_INTERVAL_MS,
    private val minTransitionsBetweenAds: Int = DEFAULT_MIN_TRANSITIONS_BETWEEN_ADS
) {
    private val context = appContext.applicationContext

    @Volatile
    private var loadedAd: InterstitialAdHandle? = null

    @Volatile
    private var isLoading: Boolean = false

    @Volatile
    private var isShowing: Boolean = false

    @Volatile
    private var lastShownAtMillis: Long = NEVER_SHOWN

    @Volatile
    private var transitionsSinceLastAd: Int = 0

    val isAdReady: Boolean
        get() = loadedAd != null

    /**
     * Immediately discards any cached interstitial ad (for example, if the user withdraws
     * consent via UMP Privacy Options).
     */
    fun clearPreloadedAd() {
        loadedAd = null
        isLoading = false
    }

    fun preload(
        canRequestAds: Boolean,
        adUnitId: String = AdConfig.current().interstitialAdUnitId
    ) {
        if (!canRequestAds) return
        if (!AdConfig.isValidAdUnitId(adUnitId)) return
        if (loadedAd != null || isLoading) return

        isLoading = true
        runCatching {
            gateway.load(
                context = context,
                adUnitId = adUnitId,
                onLoaded = { handle ->
                    isLoading = false
                    loadedAd = handle
                },
                onFailed = { reason ->
                    isLoading = false
                    loadedAd = null
                    Log.d(TAG, "Interstitial failed to load (gracefully skipped): $reason")
                }
            )
        }.onFailure { err ->
            isLoading = false
            loadedAd = null
            Log.d(TAG, "Interstitial load threw exception (gracefully skipped): ${err.message}")
        }
    }

    /**
     * Attempts to show a preloaded interstitial at a natural transition point.
     *
     * [onContinue] is guaranteed to be invoked **strictly once** — either immediately if an ad is
     * unavailable/throttled/unconsented, or as soon as the full-screen ad is dismissed or fails to show.
     */
    fun showIfReady(
        activity: Activity?,
        canRequestAds: Boolean,
        bypassTransitionCount: Boolean = false,
        adUnitId: String = AdConfig.current().interstitialAdUnitId,
        onContinue: () -> Unit
    ) {
        if (!canRequestAds || activity == null || activity.isFinishing || activity.isDestroyed || isShowing) {
            onContinue()
            return
        }

        if (!bypassTransitionCount) {
            transitionsSinceLastAd += 1
        }

        val now = clockMillis()
        val withinCooldown = lastShownAtMillis != NEVER_SHOWN &&
            (now - lastShownAtMillis) < minIntervalMillis
        val reachedTransitionThreshold =
            bypassTransitionCount || transitionsSinceLastAd >= minTransitionsBetweenAds

        val adToShow = loadedAd
        if (withinCooldown || !reachedTransitionThreshold || adToShow == null) {
            if (adToShow == null) {
                preload(canRequestAds = true, adUnitId = adUnitId)
            }
            onContinue()
            return
        }

        loadedAd = null
        isShowing = true
        val continued = AtomicBoolean(false)
        val finish: () -> Unit = {
            isShowing = false
            preload(canRequestAds = true, adUnitId = adUnitId)
            if (continued.compareAndSet(false, true)) {
                onContinue()
            }
        }

        adToShow.show(
            activity = activity,
            onDismissed = {
                lastShownAtMillis = clockMillis()
                transitionsSinceLastAd = 0
                finish()
            },
            onFailedToShow = { reason ->
                Log.d(TAG, "Interstitial failed to show: $reason")
                finish()
            }
        )
    }

    companion object {
        private const val TAG = "InterstitialAdManager"
        private const val NEVER_SHOWN = Long.MIN_VALUE
        const val DEFAULT_MIN_INTERVAL_MS = 120_000L // 2 minutes
        const val DEFAULT_MIN_TRANSITIONS_BETWEEN_ADS = 3
    }
}
