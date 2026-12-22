// Modified for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
/*
 * Copyright (c) 2026 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.app.browser.nativeinput

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.duckduckgo.app.browser.R
import com.duckduckgo.di.scopes.FragmentScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.RelativeCornerSize
import dev.zacsweers.metro.ContributesBinding
import javax.inject.Inject

data class Margins(val top: Int, val bottom: Int)

interface NativeInputAnimator {
    fun init(widgetCard: View, omnibarCard: View, omnibarWidth: Int, omnibarHeight: Int, isBottom: Boolean): Margins?
    fun animateEnter(
        widgetCard: View,
        omnibarCard: View,
        widgetView: View,
        margins: Margins,
        onUpdate: (fraction: Float) -> Unit = {},
        /**
         * Invoked after the omnibar's on-screen position has been captured and before the morph
         * starts. Use to hide the omnibar when a nav bar is replacing it, so it doesn't cover the
         * bar for the duration of the enter.
         */
        onStart: () -> Unit = {},
        onCancel: () -> Unit = {},
        onComplete: () -> Unit = {},
    )
    fun animateExit(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit = {},
        onCancel: () -> Unit = {},
        onComplete: () -> Unit,
    )

    /**
     * @param moveWidgetWithBar top mode only: when true, [widgetView] tracks the bar's translation
     * (mid-session latch). Pass false while an enter/exit morph is running so the card can morph
     * from/to the omnibar while the bar (buttons) slides alone. Ignored in bottom mode — the widget
     * never rides the bar there.
     */
    fun animateNavBarVisibility(
        navBarView: View,
        widgetView: View,
        isBottom: Boolean,
        heightPx: Int,
        show: Boolean,
        animate: Boolean,
        moveWidgetWithBar: Boolean = !isBottom,
        onFrame: (onScreenHeightPx: Int) -> Unit = {},
        onComplete: () -> Unit = {},
    )
    fun cancelAnimation()

    /** Cancels only the enter/exit morph; leaves an in-flight nav-bar slide running. */
    fun cancelMorphAnimation()
    fun applyLayoutTransitions(widgetView: View)
    fun applyLayoutTransitions(widgetView: View, isBottom: Boolean)
    fun clearLayoutTransitions(widgetView: View)
}

@ContributesBinding(FragmentScope::class)
class RealNativeInputAnimator @Inject constructor() : NativeInputAnimator {

    private var transitionAnimator: ValueAnimator? = null
    private var navBarAnimator: ValueAnimator? = null
    private var animationCleanup: (() -> Unit)? = null
    private var pendingPreDraw: Pair<View, ViewTreeObserver.OnPreDrawListener>? = null

    private var omnibarCornerRadius = 0f
    private var widgetCornerRadius = 0f
    private var widgetUsesRelativeCornerSize = false
    private var widgetCardElevation = 0f
    private var isBottomCard = false

    // The card is a weighted LinearLayout child (width=0dp), which ignores an
    // explicit width. We zero the weight for the duration of the morph so the width lerps take
    // effect, saving the original here to restore the resting layout afterwards.
    private var savedCardWeight = 0f

    override fun init(
        widgetCard: View,
        omnibarCard: View,
        omnibarWidth: Int,
        omnibarHeight: Int,
        isBottom: Boolean,
    ): Margins? {
        if (omnibarWidth <= 0 || omnibarHeight <= 0) return null
        val params = widgetCard.layoutParams as? ViewGroup.MarginLayoutParams ?: return null

        captureCardProperties(widgetCard, omnibarCard)
        isBottomCard = isBottom

        val margins = Margins(params.topMargin, params.bottomMargin)

        detachWeightForMorph(params)
        animateCornerRadius(widgetCard, omnibarCornerRadius)
        shrinkCardToMatchOmnibar(widgetCard, params, omnibarWidth, omnibarHeight, isBottom)
        widgetCard.visibility = View.INVISIBLE

        return margins
    }

    override fun animateEnter(
        widgetCard: View,
        omnibarCard: View,
        widgetView: View,
        margins: Margins,
        onUpdate: (fraction: Float) -> Unit,
        onStart: () -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        // Morph only — a concurrent nav-bar slide (open/close) must keep running.
        cancelMorphAnimation()

        val params = widgetCard.layoutParams as ViewGroup.MarginLayoutParams
        val startSurfaceWidth = (params.width - widgetCard.paddingLeft - widgetCard.paddingRight).coerceAtLeast(1)
        val startSurfaceHeight = (params.height - widgetCard.paddingTop - widgetCard.paddingBottom).coerceAtLeast(1)
        animationCleanup = {
            omnibarCard.alpha = 1f
            resetCardTransforms(widgetCard)
            setHardwareLayer(widgetCard, false)
            setHardwareLayer(omnibarCard, false)
        }

        // Apply final target layout and corners before the single pre-draw pass so the morph runs
        // purely on GPU transforms with zero per-frame measure/layout passes.
        animateCornerRadius(widgetCard, widgetCornerRadius)
        if (!widgetUsesRelativeCornerSize) {
            (widgetCard as? MaterialCardView)?.let { it.maxCardElevation = it.maxCardElevation }
        }
        restoreLayout(widgetCard, params, margins)

        waitForLayout(widgetCard) {
            val omnibarPosition = visibleSurfacePosition(omnibarCard)
            // Position is captured — safe to tear down the omnibar (e.g. reveal the nav bar) before
            // the morph runs.
            onStart()
            performEnterAnimation(
                widgetCard,
                omnibarCard,
                widgetView,
                startSurfaceWidth,
                startSurfaceHeight,
                omnibarPosition,
                onUpdate,
                onCancel,
                onComplete,
            )
        }
    }

    override fun animateExit(
        widgetCard: View,
        widgetView: View,
        omnibarCard: View,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        // Morph only — hideNativeInput may already be sliding the nav bar out in parallel.
        cancelMorphAnimation()
        // Search-only sessions skip the enter morph, so init() never captured these.
        captureCardProperties(widgetCard, omnibarCard)
        clearLayoutTransitions(widgetView)
        (widgetView as? ViewGroup)?.clipChildren = false
        (widgetView.parent as? ViewGroup)?.clipChildren = false

        performExitAnimation(widgetCard, omnibarCard, isBottom, onUpdate, onCancel, onComplete)
    }

    override fun animateNavBarVisibility(
        navBarView: View,
        widgetView: View,
        isBottom: Boolean,
        heightPx: Int,
        show: Boolean,
        animate: Boolean,
        moveWidgetWithBar: Boolean,
        onFrame: (onScreenHeightPx: Int) -> Unit,
        onComplete: () -> Unit,
    ) {
        navBarAnimator?.cancel()
        navBarAnimator = null

        val hiddenY = -heightPx.toFloat()
        // Bottom mode never couples the widget to the bar; top mode only when the caller asks.
        val ridesWidget = !isBottom && moveWidgetWithBar
        val endBar = if (show) 0f else hiddenY

        // How much of the bar is currently on screen given its slide translation, used to keep the
        // content offset in lock-step with the bar every frame.
        fun onScreenHeight(barTranslationY: Float): Int = (heightPx + barTranslationY).toInt().coerceIn(0, heightPx)

        if (!animate) {
            navBarView.translationY = endBar
            navBarView.visibility = if (show) View.VISIBLE else View.GONE
            if (ridesWidget) widgetView.translationY = endBar
            onComplete()
            return
        }

        navBarView.visibility = View.VISIBLE
        val endWidget = if (ridesWidget) endBar else 0f
        // Fresh show often lands with translationY already at the end (0) — e.g. a re-show after a
        // cancelled slide. Start from off-screen whenever there's no travel so the slide-in is visible.
        var startBar = navBarView.translationY
        if (show && startBar == endBar) {
            startBar = hiddenY
            navBarView.translationY = hiddenY
        }
        if (ridesWidget && show && widgetView.translationY == endWidget && startBar == hiddenY) {
            // Keep the widget locked to the bar when the bar is forced (or pre-positioned) off-screen.
            widgetView.translationY = hiddenY
        }
        val startWidget = if (ridesWidget) widgetView.translationY else 0f

        setHardwareLayer(navBarView, true)
        if (ridesWidget) setHardwareLayer(widgetView, true)

        navBarAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = SMOOTH_DECELERATE_INTERPOLATOR
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                val bar = lerpF(startBar, endBar, f)
                navBarView.translationY = bar
                if (ridesWidget) widgetView.translationY = lerpF(startWidget, endWidget, f)
                onFrame(onScreenHeight(bar))
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    setHardwareLayer(navBarView, false)
                    if (ridesWidget) setHardwareLayer(widgetView, false)
                }
                override fun onAnimationEnd(animation: Animator) {
                    navBarAnimator = null
                    setHardwareLayer(navBarView, false)
                    if (ridesWidget) setHardwareLayer(widgetView, false)
                    if (cancelled) return
                    navBarView.translationY = endBar
                    if (ridesWidget) widgetView.translationY = endWidget
                    if (!show) navBarView.visibility = View.GONE
                    onFrame(onScreenHeight(endBar))
                    onComplete()
                }
            })
            start()
        }
    }

    private fun performExitAnimation(
        widgetCard: View,
        omnibarCard: View,
        isBottom: Boolean,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        val startSurface = visibleSurfacePosition(widgetCard)
        val startSurfaceW = (widgetCard.width - widgetCard.paddingLeft - widgetCard.paddingRight).coerceAtLeast(1)
        val startSurfaceH = (widgetCard.height - widgetCard.paddingTop - widgetCard.paddingBottom).coerceAtLeast(1)
        val omnibarPosition = visibleSurfacePosition(omnibarCard)
        val targetW = omnibarCard.width.coerceAtLeast(1)
        val targetH = omnibarCard.height.coerceAtLeast(1)

        val endScaleX = (targetW.toFloat() / startSurfaceW).coerceIn(0.1f, 2f)
        val endScaleY = (targetH.toFloat() / startSurfaceH).coerceIn(0.1f, 2f)
        val endTx = (omnibarPosition.x - startSurface.x).toFloat()
        // In bottom mode omnibarCard may be GONE with stale Y; keep bottom edge pinned while scaling down.
        val endTy = if (isBottom) {
            (startSurfaceH - targetH).toFloat()
        } else {
            (omnibarPosition.y - startSurface.y).toFloat()
        }

        widgetCard.pivotX = widgetCard.paddingLeft.toFloat()
        widgetCard.pivotY = widgetCard.paddingTop.toFloat()
        setHardwareLayer(widgetCard, true)
        setHardwareLayer(omnibarCard, true)

        val widgetContent = widgetCard.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        omnibarCard.alpha = 0f

        runAnimator(
            cleanup = {
                omnibarCard.alpha = 1f
                resetCardTransforms(widgetCard)
                setHardwareLayer(widgetCard, false)
                setHardwareLayer(omnibarCard, false)
            },
            onUpdate = { fraction ->
                widgetCard.translationX = lerpF(0f, endTx, fraction)
                widgetCard.translationY = lerpF(0f, endTy, fraction)
                widgetCard.scaleX = lerpF(1f, endScaleX, fraction)
                widgetCard.scaleY = lerpF(1f, endScaleY, fraction)
                widgetContent?.alpha = (1f - fraction * 1.4f).coerceIn(0f, 1f)
                omnibarCard.alpha = fraction
                onUpdate(fraction)
            },
            onCancel = onCancel,
            onEnd = {
                omnibarCard.alpha = 1f
                resetCardTransforms(widgetCard)
                setHardwareLayer(widgetCard, false)
                setHardwareLayer(omnibarCard, false)
                onComplete()
            },
        )
    }

    override fun cancelAnimation() {
        cancelMorphAnimation()
        navBarAnimator?.cancel()
        navBarAnimator = null
    }

    override fun cancelMorphAnimation() {
        pendingPreDraw?.let { (view, listener) -> view.viewTreeObserver.removeOnPreDrawListener(listener) }
        pendingPreDraw = null
        animationCleanup?.invoke()
        animationCleanup = null
        transitionAnimator?.cancel()
        transitionAnimator = null
    }

    override fun applyLayoutTransitions(widgetView: View) {
        applyLayoutTransitions(widgetView, isBottomCard)
    }

    override fun applyLayoutTransitions(widgetView: View, isBottom: Boolean) {
        val changingTransition = {
            LayoutTransition().apply {
                enableTransitionType(LayoutTransition.CHANGING)
                setDuration(ANIMATION_DURATION_MS)
                setAnimateParentHierarchy(false)
            }
        }
        widgetView.findViewById<ViewGroup?>(R.id.inputModeWidgetCard)?.layoutTransition = changingTransition()
        widgetView.findViewById<ViewGroup?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)?.layoutTransition = changingTransition()
        if (isBottom) {
            (widgetView as? ViewGroup)?.layoutTransition = changingTransition()
        }
    }

    private fun captureCardProperties(widgetCard: View, omnibarCard: View) {
        val materialCard = widgetCard as? MaterialCardView
        widgetUsesRelativeCornerSize = materialCard?.shapeAppearanceModel?.topLeftCornerSize is RelativeCornerSize
        widgetCornerRadius = materialCard?.radius ?: 0f
        omnibarCornerRadius = (omnibarCard as? MaterialCardView)?.radius ?: 0f
        widgetCardElevation = materialCard?.cardElevation ?: 0f
    }

    private fun shrinkCardToMatchOmnibar(
        card: View,
        params: ViewGroup.MarginLayoutParams,
        omnibarWidth: Int,
        omnibarHeight: Int,
        isBottom: Boolean,
    ) {
        params.width = omnibarWidth + card.paddingLeft + card.paddingRight
        params.height = omnibarHeight + card.paddingTop + card.paddingBottom
        params.topMargin = 0
        params.bottomMargin = 0
        // Gravity only applies to FrameLayout children. For the LinearLayout case the
        // card's horizontal placement is driven by translationX toward the omnibar, so no gravity is needed.
        if (params is FrameLayout.LayoutParams) {
            params.gravity = Gravity.CENTER_HORIZONTAL or if (isBottom) Gravity.BOTTOM else Gravity.TOP
        }
    }

    private fun waitForLayout(card: View, block: () -> Unit) {
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                card.viewTreeObserver.removeOnPreDrawListener(this)
                pendingPreDraw = null
                block()
                return true
            }
        }
        pendingPreDraw = Pair(card, listener)
        card.viewTreeObserver.addOnPreDrawListener(listener)
    }

    private fun performEnterAnimation(
        card: View,
        omnibarCard: View,
        widgetView: View,
        startSurfaceWidth: Int,
        startSurfaceHeight: Int,
        omnibarPosition: Position,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit,
        onComplete: () -> Unit,
    ) {
        val restingSurface = visibleSurfacePosition(card)
        val targetSurfaceW = (card.width - card.paddingLeft - card.paddingRight).coerceAtLeast(1)
        val targetSurfaceH = (card.height - card.paddingTop - card.paddingBottom).coerceAtLeast(1)

        val startScaleX = (startSurfaceWidth.toFloat() / targetSurfaceW).coerceIn(0.1f, 2f)
        val startScaleY = (startSurfaceHeight.toFloat() / targetSurfaceH).coerceIn(0.1f, 2f)
        val startTx = (omnibarPosition.x - restingSurface.x).toFloat()
        val startTy = (omnibarPosition.y - restingSurface.y).toFloat()

        card.pivotX = card.paddingLeft.toFloat()
        card.pivotY = card.paddingTop.toFloat()
        card.translationX = startTx
        card.translationY = startTy
        card.scaleX = startScaleX
        card.scaleY = startScaleY
        card.visibility = View.VISIBLE

        val widgetContent = card.findViewById<View?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)
        widgetContent?.alpha = 0f

        setHardwareLayer(card, true)
        setHardwareLayer(omnibarCard, true)

        runAnimator(
            cleanup = {
                omnibarCard.alpha = 1f
                resetCardTransforms(card)
                setHardwareLayer(card, false)
                setHardwareLayer(omnibarCard, false)
            },
            onUpdate = { fraction ->
                card.translationX = lerpF(startTx, 0f, fraction)
                card.translationY = lerpF(startTy, 0f, fraction)
                card.scaleX = lerpF(startScaleX, 1f, fraction)
                card.scaleY = lerpF(startScaleY, 1f, fraction)
                widgetContent?.alpha = ((fraction - 0.15f) / 0.85f).coerceIn(0f, 1f)
                omnibarCard.alpha = (1f - fraction * 1.4f).coerceIn(0f, 1f)
                onUpdate(fraction)
            },
            onCancel = onCancel,
            onEnd = {
                widgetContent?.alpha = 1f
                // Leave omnibarCard at 0 — [onComplete] hides the omnibar. Restoring alpha here
                // flashes the card for a frame before hide().
                resetCardTransforms(card)
                setHardwareLayer(card, false)
                setHardwareLayer(omnibarCard, false)
                card.post { applyLayoutTransitions(widgetView) }
                onComplete()
            },
        )
    }

    private fun resetCardTransforms(card: View) {
        card.scaleX = 1f
        card.scaleY = 1f
        card.translationX = 0f
        card.translationY = 0f
    }

    private fun setHardwareLayer(view: View, enabled: Boolean) {
        val targetType = if (enabled) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        if (view.layerType != targetType) {
            view.setLayerType(targetType, null)
        }
    }

    private fun animateCornerRadius(card: View, topRadius: Float) {
        if (widgetUsesRelativeCornerSize) return
        val materialCard = card as? MaterialCardView ?: return
        materialCard.radius = topRadius
    }

    private fun restoreLayout(card: View, params: ViewGroup.MarginLayoutParams, margins: Margins) {
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT
        params.topMargin = margins.top
        params.bottomMargin = margins.bottom
        when (params) {
            // Both positions: restore the card's XML resting state (width=0dp + weight) and hand width
            // distribution back to the LinearLayout, undoing detachWeightForMorph.
            is LinearLayout.LayoutParams -> {
                params.width = 0
                params.weight = savedCardWeight
            }
            is FrameLayout.LayoutParams -> {
                params.width = ViewGroup.LayoutParams.MATCH_PARENT
                params.gravity = FrameLayout.LayoutParams.UNSPECIFIED_GRAVITY
            }
            else -> params.width = ViewGroup.LayoutParams.MATCH_PARENT
        }
        card.layoutParams = params
        card.translationX = 0f
        card.translationY = 0f
    }

    // A weighted (width=0dp) LinearLayout child, which ignores explicit
    // widths, so zero the weight for the morph and remember it. restoreLayout puts it back (enter); exit
    // ends in widget removal.
    private fun detachWeightForMorph(params: ViewGroup.MarginLayoutParams) {
        if (params is LinearLayout.LayoutParams) {
            savedCardWeight = params.weight
            params.weight = 0f
        }
    }

    override fun clearLayoutTransitions(widgetView: View) {
        (widgetView as? ViewGroup)?.layoutTransition = null
        widgetView.findViewById<ViewGroup?>(R.id.inputModeWidgetCard)?.layoutTransition = null
        widgetView.findViewById<ViewGroup?>(com.duckduckgo.duckchat.impl.R.id.inputModeWidget)?.layoutTransition = null
    }

    private fun visibleSurfacePosition(view: View): Position {
        val loc = IntArray(2).also { view.getLocationInWindow(it) }
        return Position(loc[0] + view.paddingLeft, loc[1] + view.paddingTop)
    }

    private fun lerpF(from: Float, to: Float, fraction: Float): Float =
        from + (to - from) * fraction

    private fun runAnimator(
        cleanup: (() -> Unit)?,
        onUpdate: (fraction: Float) -> Unit,
        onCancel: () -> Unit = {},
        onEnd: () -> Unit,
    ) {
        cancelMorphAnimation()
        animationCleanup = cleanup
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ANIMATION_DURATION_MS
            interpolator = SMOOTH_DECELERATE_INTERPOLATOR
            addUpdateListener { onUpdate(it.animatedFraction) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                    onCancel()
                }
                override fun onAnimationEnd(animation: Animator) {
                    transitionAnimator = null
                    animationCleanup = null
                    if (!cancelled) onEnd()
                }
            })
            start()
        }
    }

    private data class Position(val x: Int, val y: Int)

    companion object {
        const val ANIMATION_DURATION_MS = 220L
        private val SMOOTH_DECELERATE_INTERPOLATOR = PathInterpolator(0.2f, 0f, 0f, 1f)
    }
}
