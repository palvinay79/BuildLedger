package com.example.ads

import android.graphics.RectF
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Unobtrusive Material 3 Native Ad card styled to match BuildLedger's informational cards.
 *
 * - Uses official Google Mobile Ads NativeAdView + AdChoices attribution for full policy compliance.
 * - Completely hidden (renders nothing) while loading, when unavailable, or when consent disallows ads.
 * - Properly destroys NativeAd instances on disposal to prevent memory leaks.
 */
@Composable
fun BuildLedgerNativeAdCard(
    canRequestAds: Boolean,
    modifier: Modifier = Modifier,
    adUnitId: String = AdConfig.current().nativeAdUnitId,
    testTag: String = "buildledger_native_ad_card"
) {
    if (!canRequestAds || adUnitId.isBlank()) {
        return
    }

    val context = LocalContext.current
    var loadedAd by remember(adUnitId) { mutableStateOf<NativeAd?>(null) }
    var failed by remember(adUnitId) { mutableStateOf(false) }

    LaunchedEffect(canRequestAds, adUnitId) {
        if (!canRequestAds || loadedAd != null || failed) return@LaunchedEffect
        runCatching {
            val loader = AdLoader.Builder(context, adUnitId)
                .forNativeAd { nativeAd ->
                    loadedAd?.destroy()
                    loadedAd = nativeAd
                }
                .withAdListener(
                    object : AdListener() {
                        override fun onAdFailedToLoad(error: LoadAdError) {
                            Log.w(TAG, "Native ad failed to load (${error.code}): ${error.message}")
                            failed = true
                        }
                    }
                )
                .withNativeAdOptions(
                    NativeAdOptions.Builder()
                        .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                        .build()
                )
                .build()
            loader.loadAd(AdRequest.Builder().build())
        }.onFailure { err ->
            Log.w(TAG, "Native ad loader skipped: ${err.message}")
            failed = true
        }
    }

    DisposableEffect(adUnitId) {
        onDispose {
            runCatching { loadedAd?.destroy() }
            loadedAd = null
        }
    }

    val activeNativeAd = loadedAd ?: return

    val headlineColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val primaryColor = MaterialTheme.colorScheme.primary.toArgb()
    val latestBounds = remember { RectF() }
    val containerRef = remember { arrayOfNulls<TouchClippedAdContainer>(1) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val r = coords.boundsInWindow()
                    latestBounds.set(r.left, r.top, r.right, r.bottom)
                } else {
                    latestBounds.setEmpty()
                }
                containerRef[0]?.visibleWindowBounds = RectF(latestBounds)
            }
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { ctx ->
                val nativeAdView = LayoutInflater.from(ctx).inflate(
                    R.layout.ad_native_buildledger_card,
                    null,
                    false
                ) as NativeAdView
                TouchClippedAdContainer(ctx).apply {
                    addView(
                        nativeAdView,
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                    containerRef[0] = this
                }
            },
            update = { container ->
                containerRef[0] = container
                container.allowTouches = true
                if (!latestBounds.isEmpty) {
                    container.visibleWindowBounds = RectF(latestBounds)
                }
                val adView = container.getChildAt(0) as? NativeAdView ?: return@AndroidView
                val headlineView = adView.findViewById<TextView>(R.id.ad_headline)
                val bodyView = adView.findViewById<TextView>(R.id.ad_body)
                val advertiserView = adView.findViewById<TextView>(R.id.ad_advertiser)
                val iconView = adView.findViewById<ImageView>(R.id.ad_app_icon)
                val ctaView = adView.findViewById<Button>(R.id.ad_call_to_action)
                val badgeView = adView.findViewById<TextView>(R.id.ad_badge)

                badgeView.setTextColor(primaryColor)

                headlineView.text = activeNativeAd.headline.orEmpty()
                headlineView.setTextColor(headlineColor)
                adView.headlineView = headlineView

                val bodyText = activeNativeAd.body
                if (bodyText.isNullOrBlank()) {
                    bodyView.visibility = View.GONE
                } else {
                    bodyView.visibility = View.VISIBLE
                    bodyView.text = bodyText
                    bodyView.setTextColor(bodyColor)
                    adView.bodyView = bodyView
                }

                val advertiserText = activeNativeAd.advertiser ?: activeNativeAd.store
                if (advertiserText.isNullOrBlank()) {
                    advertiserView.visibility = View.GONE
                } else {
                    advertiserView.visibility = View.VISIBLE
                    advertiserView.text = advertiserText
                    advertiserView.setTextColor(bodyColor)
                    adView.advertiserView = advertiserView
                }

                val iconDrawable = activeNativeAd.icon?.drawable
                if (iconDrawable == null) {
                    iconView.visibility = View.GONE
                } else {
                    iconView.visibility = View.VISIBLE
                    iconView.setImageDrawable(iconDrawable)
                    adView.iconView = iconView
                }

                val ctaText = activeNativeAd.callToAction
                if (ctaText.isNullOrBlank()) {
                    ctaView.visibility = View.GONE
                } else {
                    ctaView.visibility = View.VISIBLE
                    ctaView.text = ctaText
                    adView.callToActionView = ctaView
                }

                if (adView.tag !== activeNativeAd) {
                    adView.setNativeAd(activeNativeAd)
                    adView.tag = activeNativeAd
                }
            }
        )
    }
}

private const val TAG = "BuildLedgerNativeAd"
