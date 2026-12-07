package com.example.ads

import android.content.Context
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/**
 * Native ViewGroup wrapper for AdMob [com.google.android.gms.ads.AdView] and
 * [com.google.android.gms.ads.nativead.NativeAdView] hosted inside Jetpack Compose [AndroidView].
 *
 * In Android Compose, native AndroidView children can intercept touch events even for portions
 * scrolled outside a LazyColumn's clipped viewport (for example, overlapping a bottom navigation
 * bar). This container enforces Compose's clipped visible window bounds before dispatching touches
 * to the underlying ad view so ads can never steal taps from navigation tabs or outside controls.
 */
class TouchClippedAdContainer(context: Context) : FrameLayout(context) {

    var allowTouches: Boolean = true
    var visibleWindowBounds: RectF? = null

    private val windowLocation = IntArray(2)

    init {
        clipChildren = true
        clipToPadding = true
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!allowTouches || visibility != View.VISIBLE || alpha <= 0f) {
            return false
        }

        val bounds = visibleWindowBounds
        if (bounds != null && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (bounds.isEmpty) {
                return false
            }
            getLocationInWindow(windowLocation)
            val touchWindowX = windowLocation[0] + ev.x
            val touchWindowY = windowLocation[1] + ev.y
            if (!bounds.contains(touchWindowX, touchWindowY)) {
                return false
            }
        }

        return super.dispatchTouchEvent(ev)
    }
}
