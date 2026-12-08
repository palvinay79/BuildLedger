package com.example

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.RectF
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdConfig
import com.example.ads.AdsConsentGateway
import com.example.ads.AdsConsentManager
import com.example.ads.ConsentCheckResult
import com.example.ads.InterstitialAdGateway
import com.example.ads.InterstitialAdHandle
import com.example.ads.InterstitialAdManager
import com.example.ads.TouchClippedAdContainer
import com.google.android.gms.ads.nativead.NativeAdView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdMobIntegrationTest {

    private class FakeConsentGateway(
        var initialCanRequest: Boolean = false,
        var initialPrivacyRequired: Boolean = false,
        var gatherResult: ConsentCheckResult = ConsentCheckResult(
            canRequestAds = true,
            isPrivacyOptionsRequired = false
        ),
        var privacyOptionsResult: ConsentCheckResult = ConsentCheckResult(
            canRequestAds = true,
            isPrivacyOptionsRequired = true
        )
    ) : AdsConsentGateway {
        var gatherCalls = 0
        var privacyFormCalls = 0
        var initCalls = 0

        override fun currentCanRequestAds(): Boolean = initialCanRequest
        override fun currentPrivacyOptionsRequired(): Boolean = initialPrivacyRequired

        override fun gatherConsent(activity: Activity, onComplete: (ConsentCheckResult) -> Unit) {
            gatherCalls++
            onComplete(gatherResult)
        }

        override fun showPrivacyOptionsForm(
            activity: Activity,
            onDismissed: (ConsentCheckResult) -> Unit
        ) {
            privacyFormCalls++
            onDismissed(privacyOptionsResult)
        }

        override fun initializeMobileAds(onInitialized: () -> Unit) {
            initCalls++
            onInitialized()
        }
    }

    @Test
    fun debugBuildAlwaysEnforcesOfficialGoogleTestIds() {
        val buildLedgerAppId = "ca-app-pub-1969263485267183~2301503238"
        val resolved = AdConfig.resolveAdConfig(
            isDebug = true,
            configuredAppId = buildLedgerAppId,
            configuredBannerId = "ca-app-pub-1969263485267183/2253788819",
            configuredNativeId = "ca-app-pub-1969263485267183/6120881639",
            configuredInterstitialId = "ca-app-pub-1969263485267183/2246421089"
        )

        assertEquals(buildLedgerAppId, resolved.appId)
        assertEquals(AdConfig.GOOGLE_TEST_BANNER_AD_UNIT_ID, resolved.bannerAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_NATIVE_AD_UNIT_ID, resolved.nativeAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID, resolved.interstitialAdUnitId)
        assertTrue(resolved.usingTestIds)

        // Verify current debug BuildConfig binds BuildLedger's AdMob App ID while strictly serving
        // Google's official test ad unit IDs
        val current = AdConfig.current()
        assertTrue(BuildConfig.ADMOB_USING_TEST_IDS)
        assertEquals(buildLedgerAppId, current.appId)
        assertEquals(AdConfig.GOOGLE_TEST_BANNER_AD_UNIT_ID, current.bannerAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_NATIVE_AD_UNIT_ID, current.nativeAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID, current.interstitialAdUnitId)
    }

    @Test
    fun releaseBuildUsesValidProductionIdsAndFallsBackSafelyWhenInvalid() {
        val validProd = AdConfig.resolveAdConfig(
            isDebug = false,
            configuredAppId = "ca-app-pub-1969263485267183~2301503238",
            configuredBannerId = "ca-app-pub-1969263485267183/2253788819",
            configuredNativeId = "ca-app-pub-1969263485267183/6120881639",
            configuredInterstitialId = "ca-app-pub-1969263485267183/2246421089"
        )
        assertEquals("ca-app-pub-1969263485267183~2301503238", validProd.appId)
        assertEquals("ca-app-pub-1969263485267183/2253788819", validProd.bannerAdUnitId)
        assertEquals("ca-app-pub-1969263485267183/6120881639", validProd.nativeAdUnitId)
        assertEquals("ca-app-pub-1969263485267183/2246421089", validProd.interstitialAdUnitId)
        assertFalse(validProd.usingTestIds)

        val fallback = AdConfig.resolveAdConfig(
            isDebug = false,
            configuredAppId = "not-a-valid-app-id",
            configuredBannerId = "",
            configuredNativeId = null,
            configuredInterstitialId = "bad-id"
        )
        assertEquals(AdConfig.GOOGLE_TEST_APP_ID, fallback.appId)
        assertEquals(AdConfig.GOOGLE_TEST_BANNER_AD_UNIT_ID, fallback.bannerAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_NATIVE_AD_UNIT_ID, fallback.nativeAdUnitId)
        assertEquals(AdConfig.GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID, fallback.interstitialAdUnitId)
        assertTrue(fallback.usingTestIds)
    }

    @Test
    fun consentManagerInitializesMobileAdsOnceWhenConsentGranted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gateway = FakeConsentGateway(
            initialCanRequest = false,
            gatherResult = ConsentCheckResult(
                canRequestAds = true,
                isPrivacyOptionsRequired = true
            )
        )
        val manager = AdsConsentManager(
            appContext = context,
            gateway = gateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        manager.gatherConsentAndInitialize(activity)
        manager.gatherConsentAndInitialize(activity) // Duplicate startup call must be idempotent

        val state = manager.state.value
        assertTrue(state.canRequestAds)
        assertTrue(state.isPrivacyOptionsRequired)
        assertTrue(state.isConsentCheckCompleted)
        assertTrue(state.isSdkInitialized)
        assertEquals(1, gateway.gatherCalls)
        assertEquals(1, gateway.initCalls)
    }

    @Test
    fun consentManagerKeepsAdsDisabledWhenConsentNotPermittedOrFails() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gateway = FakeConsentGateway(
            initialCanRequest = false,
            gatherResult = ConsentCheckResult(
                canRequestAds = false,
                isPrivacyOptionsRequired = true,
                errorMessage = "Offline"
            )
        )
        val manager = AdsConsentManager(
            appContext = context,
            gateway = gateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        manager.gatherConsentAndInitialize(activity)

        val state = manager.state.value
        assertFalse(state.canRequestAds)
        assertTrue(state.isPrivacyOptionsRequired)
        assertTrue(state.isConsentCheckCompleted)
        assertFalse(state.isSdkInitialized)
        assertEquals("Offline", state.lastError)
        assertEquals(0, gateway.initCalls)
    }

    @Test
    fun privacyOptionsFormUpdatesConsentAndInitializesAdsWhenAllowed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gateway = FakeConsentGateway(
            initialCanRequest = false,
            initialPrivacyRequired = true,
            privacyOptionsResult = ConsentCheckResult(
                canRequestAds = true,
                isPrivacyOptionsRequired = true,
                errorMessage = null
            )
        )
        val manager = AdsConsentManager(
            appContext = context,
            gateway = gateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        var callbackError: String? = "unset"
        manager.showPrivacyOptionsForm(activity) { err -> callbackError = err }

        val state = manager.state.value
        assertEquals(null, callbackError)
        assertEquals(1, gateway.privacyFormCalls)
        assertTrue(state.canRequestAds)
        assertTrue(state.isSdkInitialized)
        assertEquals(1, gateway.initCalls)
    }

    @Test
    fun manifestDeclaresAdMobApplicationIdOptimizationFlagsAndAdIdPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val meta = appInfo.metaData

        assertNotNull("Application meta-data missing", meta)
        assertEquals(
            "ca-app-pub-1969263485267183~2301503238",
            meta.getString("com.google.android.gms.ads.APPLICATION_ID")
        )
        assertTrue(meta.getBoolean("com.google.android.gms.ads.flag.OPTIMIZE_INITIALIZATION", false))
        assertTrue(meta.getBoolean("com.google.android.gms.ads.flag.OPTIMIZE_AD_LOADING", false))

        val pkgInfo = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "AD_ID permission should be declared",
            permissions.contains("com.google.android.gms.permission.AD_ID")
        )
    }

    @Test
    fun nativeAdLayoutInflatesWithPolicyRequiredViews() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = LayoutInflater.from(context).inflate(
            R.layout.ad_native_buildledger_card,
            null,
            false
        )
        assertTrue("Root view must be Google NativeAdView", root is NativeAdView)

        val badge = root.findViewById<TextView>(R.id.ad_badge)
        val headline = root.findViewById<TextView>(R.id.ad_headline)
        val body = root.findViewById<TextView>(R.id.ad_body)
        val advertiser = root.findViewById<TextView>(R.id.ad_advertiser)
        val icon = root.findViewById<ImageView>(R.id.ad_app_icon)
        val cta = root.findViewById<Button>(R.id.ad_call_to_action)

        assertNotNull(badge)
        assertEquals("Ad", badge.text.toString())
        assertNotNull(headline)
        assertNotNull(body)
        assertNotNull(advertiser)
        assertNotNull(icon)
        assertNotNull(cta)
    }

    private class FakeInterstitialGateway(
        var failLoad: Boolean = false,
        var failShow: Boolean = false
    ) : InterstitialAdGateway {
        var loadCalls = 0
        var showCalls = 0
        var lastAdUnitId: String? = null

        override fun load(
            context: Context,
            adUnitId: String,
            onLoaded: (InterstitialAdHandle) -> Unit,
            onFailed: (String) -> Unit
        ) {
            loadCalls++
            lastAdUnitId = adUnitId
            if (failLoad) {
                onFailed("No fill")
                return
            }
            onLoaded(object : InterstitialAdHandle {
                override fun show(
                    activity: Activity,
                    onDismissed: () -> Unit,
                    onFailedToShow: (String) -> Unit
                ) {
                    showCalls++
                    if (failShow) {
                        onFailedToShow("Display failed")
                    } else {
                        onDismissed()
                    }
                }
            })
        }
    }

    @Test
    fun interstitialManagerRespectsConsentTransitionPacingAndCooldown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gateway = FakeInterstitialGateway()
        var nowMs = 1_000_000L
        val manager = InterstitialAdManager(
            appContext = context,
            gateway = gateway,
            clockMillis = { nowMs },
            minIntervalMillis = 120_000L,
            minTransitionsBetweenAds = 3
        )

        // Never loads or shows when consent does not permit ads
        manager.preload(canRequestAds = false)
        assertEquals(0, gateway.loadCalls)
        var continueCount = 0
        manager.showIfReady(activity, canRequestAds = false, bypassTransitionCount = true) {
            continueCount++
        }
        assertEquals(1, continueCount)
        assertEquals(0, gateway.showCalls)

        // Preloads once consent allows
        manager.preload(canRequestAds = true)
        assertEquals(1, gateway.loadCalls)
        assertEquals(AdConfig.GOOGLE_TEST_INTERSTITIAL_AD_UNIT_ID, gateway.lastAdUnitId)
        assertTrue(manager.isAdReady)

        // First two tab switches do not show interstitial, navigation still continues immediately
        manager.showIfReady(activity, canRequestAds = true) { continueCount++ }
        manager.showIfReady(activity, canRequestAds = true) { continueCount++ }
        assertEquals(3, continueCount)
        assertEquals(0, gateway.showCalls)

        // Third tab switch displays interstitial, continues once on dismissal, and preloads next ad
        manager.showIfReady(activity, canRequestAds = true) { continueCount++ }
        assertEquals(4, continueCount)
        assertEquals(1, gateway.showCalls)
        assertEquals(2, gateway.loadCalls)

        // Within 2-minute cooldown, even bypassTransitionCount=true does not show another ad
        nowMs += 60_000L
        manager.showIfReady(activity, canRequestAds = true, bypassTransitionCount = true) {
            continueCount++
        }
        assertEquals(5, continueCount)
        assertEquals(1, gateway.showCalls)

        // Once 2-minute cooldown elapses, natural transition shows next preloaded ad
        nowMs += 65_000L
        manager.showIfReady(activity, canRequestAds = true, bypassTransitionCount = true) {
            continueCount++
        }
        assertEquals(6, continueCount)
        assertEquals(2, gateway.showCalls)
    }

    @Test
    fun interstitialManagerNeverBlocksNavigationWhenLoadOrShowFails() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gateway = FakeInterstitialGateway(failLoad = false, failShow = true)
        val manager = InterstitialAdManager(
            appContext = context,
            gateway = gateway,
            clockMillis = { 10_000L },
            minIntervalMillis = 120_000L,
            minTransitionsBetweenAds = 1
        )

        manager.preload(canRequestAds = true)
        var continued = 0
        manager.showIfReady(activity, canRequestAds = true, bypassTransitionCount = true) {
            continued++
        }
        assertEquals(1, gateway.showCalls)
        assertEquals(1, continued)

        // When loading fails, navigation still continues immediately without crashing
        gateway.failLoad = true
        gateway.failShow = false
        val emptyManager = InterstitialAdManager(
            appContext = context,
            gateway = gateway
        )
        emptyManager.preload(canRequestAds = true)
        assertFalse(emptyManager.isAdReady)
        emptyManager.showIfReady(activity, canRequestAds = true, bypassTransitionCount = true) {
            continued++
        }
        assertEquals(2, continued)
    }

    @Test
    fun touchClippedAdContainerBlocksTouchesOutsideVisibleWindowBounds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = TouchClippedAdContainer(context)
        var childReceivedDown = 0
        val child = object : View(context) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    childReceivedDown++
                }
                return true
            }
        }
        container.addView(child)
        container.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY)
        )
        container.layout(0, 0, 400, 200)

        // Only the top half (y: 0..100) is inside the visible viewport; bottom half (y: 100..200) is clipped
        container.visibleWindowBounds = RectF(0f, 0f, 400f, 100f)

        val insideEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 120f, 50f, 0)
        assertTrue(container.dispatchTouchEvent(insideEvent))
        assertEquals(1, childReceivedDown)
        insideEvent.recycle()

        // Tap inside the clipped bottom portion (e.g. where a bottom tab bar sits) must NOT be consumed
        val outsideEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 120f, 150f, 0)
        assertFalse(container.dispatchTouchEvent(outsideEvent))
        assertEquals(1, childReceivedDown)
        outsideEvent.recycle()

        // When touches are disabled (e.g. hidden/loading banner), even inside taps must NOT be consumed
        container.allowTouches = false
        val disabledEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 120f, 50f, 0)
        assertFalse(container.dispatchTouchEvent(disabledEvent))
        assertEquals(1, childReceivedDown)
        disabledEvent.recycle()
    }

    @Test
    fun googlePlayPolicyPermissionsAndMetadataCompliance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("App name must be <= 30 chars for Google Play: '$appName'", appName.length <= 30)

        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        val restrictedPermissions = listOf(
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.USE_EXACT_ALARM",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES"
        )
        for (perm in restrictedPermissions) {
            assertFalse("Restricted/unnecessary permission should not be declared: $perm", permissions.contains(perm))
        }
    }

    @Test
    fun consentRevocationHidesAdsClearsPreloadedInterstitialAndTracksPrivacyOptionsStatus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val consentGateway = FakeConsentGateway(
            initialCanRequest = false,
            initialPrivacyRequired = false,
            gatherResult = ConsentCheckResult(
                canRequestAds = true,
                isPrivacyOptionsRequired = true
            ),
            privacyOptionsResult = ConsentCheckResult(
                canRequestAds = false,
                isPrivacyOptionsRequired = true,
                errorMessage = null
            )
        )
        val consentManager = AdsConsentManager(
            appContext = context,
            gateway = consentGateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        // Before consent check: privacy options hidden and ads cannot load
        assertFalse(consentManager.state.value.isPrivacyOptionsRequired)
        assertFalse(consentManager.state.value.canLoadAds)

        // After UMP grants consent in a regulated region: SDK initializes, ads can load, privacy options shown
        consentManager.gatherConsentAndInitialize(activity)
        assertTrue(consentManager.state.value.canRequestAds)
        assertTrue(consentManager.state.value.isSdkInitialized)
        assertTrue(consentManager.state.value.canLoadAds)
        assertTrue(consentManager.state.value.isPrivacyOptionsRequired)

        // Preload an interstitial while consent is granted
        val interstitialGateway = FakeInterstitialGateway()
        val interstitialManager = InterstitialAdManager(
            appContext = context,
            gateway = interstitialGateway
        )
        interstitialManager.preload(canRequestAds = consentManager.state.value.canLoadAds)
        assertTrue(interstitialManager.isAdReady)

        // User reopens Privacy Options and revokes ad consent
        consentManager.showPrivacyOptionsForm(activity)
        assertFalse(consentManager.state.value.canRequestAds)
        assertFalse(consentManager.state.value.canLoadAds)
        assertTrue(consentManager.state.value.isPrivacyOptionsRequired)

        // Clearing preloaded ad drops cached interstitial immediately
        interstitialManager.clearPreloadedAd()
        assertFalse(interstitialManager.isAdReady)

        // When region does not require privacy options, privacy options entry stays hidden
        consentGateway.privacyOptionsResult = ConsentCheckResult(
            canRequestAds = true,
            isPrivacyOptionsRequired = false
        )
        consentManager.showPrivacyOptionsForm(activity)
        assertFalse(consentManager.state.value.isPrivacyOptionsRequired)
        assertTrue(consentManager.state.value.canLoadAds)
    }

    @Test
    fun canLoadAdsRemainsFalseUntilMobileAdsSdkFinishesInitializing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var pendingInitCallback: (() -> Unit)? = null
        val deferredInitGateway = object : AdsConsentGateway {
            override fun currentCanRequestAds(): Boolean = false
            override fun currentPrivacyOptionsRequired(): Boolean = false
            override fun gatherConsent(activity: Activity, onComplete: (ConsentCheckResult) -> Unit) {
                onComplete(ConsentCheckResult(canRequestAds = true, isPrivacyOptionsRequired = true))
            }
            override fun showPrivacyOptionsForm(activity: Activity, onDismissed: (ConsentCheckResult) -> Unit) {
                onDismissed(ConsentCheckResult(canRequestAds = true, isPrivacyOptionsRequired = true))
            }
            override fun initializeMobileAds(onInitialized: () -> Unit) {
                pendingInitCallback = onInitialized
            }
        }
        val manager = AdsConsentManager(
            appContext = context,
            gateway = deferredInitGateway,
            ioDispatcher = UnconfinedTestDispatcher()
        )

        manager.gatherConsentAndInitialize(activity)
        assertTrue(manager.state.value.canRequestAds)
        assertFalse(manager.state.value.isSdkInitialized)
        assertFalse("Ads must not load before MobileAds.initialize() completes", manager.state.value.canLoadAds)

        pendingInitCallback?.invoke()
        assertTrue(manager.state.value.isSdkInitialized)
        assertTrue(manager.state.value.canLoadAds)
    }
}
