package com.example.ads

import android.graphics.RectF
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

enum class BannerAdLoadState {
    DISABLED,
    LOADING,
    LOADED,
    FAILED
}

/**
 * Anchored adaptive Google AdMob banner tailored for BuildLedger's non-critical screens.
 *
 * - Automatically adapts to phone, foldable, and tablet widths via BoxWithConstraints.
 * - Completely collapses (0.dp height, not displayed) when consent disallows ads, offline,
 *   or when ad loading fails.
 * - Avoids duplicate ad requests across recompositions and cleanly disposes AdView resources.
 */
@Composable
fun BuildLedgerBannerAd(
    canRequestAds: Boolean,
    modifier: Modifier = Modifier,
    adUnitId: String = AdConfig.current().bannerAdUnitId,
    testTag: String = "buildledger_banner_ad"
) {
    if (!canRequestAds || adUnitId.isBlank()) {
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        val adaptiveWidthDp = maxWidth.value.toInt().coerceIn(320, 728)
        var loadState by remember(adUnitId, adaptiveWidthDp) {
            mutableStateOf(BannerAdLoadState.LOADING)
        }

        if (loadState == BannerAdLoadState.FAILED) {
            return@BoxWithConstraints
        }

        val adView = remember(adUnitId, adaptiveWidthDp) {
            runCatching {
                val adSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(
                    context,
                    adaptiveWidthDp
                )
                AdView(context).apply {
                    this.adUnitId = adUnitId
                    setAdSize(adSize)
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            loadState = BannerAdLoadState.LOADED
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            Log.w(TAG, "Banner ad failed to load (${error.code}): ${error.message}")
                            loadState = BannerAdLoadState.FAILED
                        }
                    }
                    loadAd(AdRequest.Builder().build())
                }
            }.onFailure { err ->
                Log.w(TAG, "Banner AdView initialization skipped: ${err.message}")
                loadState = BannerAdLoadState.FAILED
            }.getOrNull()
        }

        DisposableEffect(lifecycleOwner, adView) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> runCatching { adView?.resume() }
                    Lifecycle.Event.ON_PAUSE -> runCatching { adView?.pause() }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching { adView?.destroy() }
            }
        }

        if (adView == null || loadState == BannerAdLoadState.FAILED) {
            return@BoxWithConstraints
        }

        val isVisible = loadState == BannerAdLoadState.LOADED
        val latestBounds = remember { RectF() }
        val containerRef = remember { arrayOfNulls<TouchClippedAdContainer>(1) }

        Surface(
            modifier = (if (isVisible) {
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(0.dp)
                    .alpha(0f)
            }).clipToBounds(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = if (isVisible) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            } else {
                null
            },
            shadowElevation = if (isVisible) 1.dp else 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isVisible) 6.dp else 0.dp)
                    .clipToBounds()
                    .onGloballyPositioned { coords ->
                        if (isVisible && coords.isAttached) {
                            val r = coords.boundsInWindow()
                            latestBounds.set(r.left, r.top, r.right, r.bottom)
                        } else {
                            latestBounds.setEmpty()
                        }
                        containerRef[0]?.visibleWindowBounds = RectF(latestBounds)
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        TouchClippedAdContainer(ctx).apply {
                            (adView.parent as? ViewGroup)?.removeView(adView)
                            addView(
                                adView,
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
                        container.allowTouches = isVisible
                        container.visibility = if (isVisible) View.VISIBLE else View.INVISIBLE
                        container.visibleWindowBounds = RectF(latestBounds)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private const val TAG = "BuildLedgerBannerAd"
