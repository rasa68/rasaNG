package com.v2ray.ang.ui.main

import com.v2ray.ang.ui.mobile.main.component.SubscriptionInfoCollapseState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionInfoCollapseStateTest {
    private fun newState(
        heightPx: Int = 200,
        extraTuckPx: Float = 20f,
        fadeWhileTucking: Boolean = true,
    ): SubscriptionInfoCollapseState =
        SubscriptionInfoCollapseState(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)).apply {
            this.extraTuckPx = extraTuckPx
            this.fadeWhileTucking = fadeWhileTucking
            updateCardHeight(heightPx)
        }

    @Test
    fun `collapses and expands proportionally with list scroll`() {
        val state = newState(heightPx = 200, extraTuckPx = 20f)
        assertEquals(0f, state.collapseFraction)
        assertEquals(0f, state.translationYPx)
        assertEquals(1f, state.cardAlpha)

        state.onListScrolled(consumedY = -100f, topScrollOffsetPx = null)
        assertEquals(-100f, state.heightOffsetPx)
        assertEquals(0.5f, state.collapseFraction)
        assertEquals(-110f, state.translationYPx)
        assertEquals(1f, state.cardAlpha)

        // Past max height clamps cleanly and fades only at the very end behind the tab bar.
        state.onListScrolled(consumedY = -150f, topScrollOffsetPx = null)
        assertEquals(-200f, state.heightOffsetPx)
        assertEquals(1f, state.collapseFraction)
        assertEquals(-220f, state.translationYPx)
        assertEquals(0f, state.cardAlpha)

        // Scrolling back up reveals the card from under the tab bar immediately.
        state.onListScrolled(consumedY = 80f, topScrollOffsetPx = null)
        assertEquals(-120f, state.heightOffsetPx)
        assertEquals(0.6f, state.collapseFraction, 1e-4f)
        assertEquals(1f, state.cardAlpha)
    }

    @Test
    fun `near top scroll offset clamps collapse so no gap opens above first server`() {
        val state = newState(heightPx = 200)
        state.onListScrolled(consumedY = -120f, topScrollOffsetPx = 60)
        assertEquals(-60f, state.heightOffsetPx)

        // Moving away from top allows full collapse.
        state.onListScrolled(consumedY = -180f, topScrollOffsetPx = null)
        assertEquals(-200f, state.heightOffsetPx)
    }

    @Test
    fun `resolveFlingTarget honors top zone, fling velocity, and scroll direction`() {
        val state = newState(heightPx = 200)

        // Near top always reopens.
        state.onListScrolled(consumedY = -150f, topScrollOffsetPx = 150)
        assertEquals(0f, state.resolveFlingTarget(velocityY = -500f, topScrollOffsetPx = 150))

        // Strong downward or upward fling snaps in fling direction.
        state.onListScrolled(consumedY = -50f, topScrollOffsetPx = null)
        assertEquals(-200f, state.resolveFlingTarget(velocityY = -400f, topScrollOffsetPx = null))
        assertEquals(0f, state.resolveFlingTarget(velocityY = 400f, topScrollOffsetPx = null))

        // Slow drag down past 20% hides; tiny accidental nudge stays open.
        val nudgeState = newState(heightPx = 200)
        nudgeState.onListScrolled(consumedY = -20f, topScrollOffsetPx = null)
        assertEquals(0f, nudgeState.resolveFlingTarget(velocityY = 0f, topScrollOffsetPx = null))

        nudgeState.onListScrolled(consumedY = -40f, topScrollOffsetPx = null) // 30% collapsed
        assertEquals(-200f, nudgeState.resolveFlingTarget(velocityY = 0f, topScrollOffsetPx = null))

        // Slow drag up from hidden: revealing >15% opens eagerly.
        val revealState = newState(heightPx = 200)
        revealState.onListScrolled(consumedY = -200f, topScrollOffsetPx = null)
        revealState.onListScrolled(consumedY = 40f, topScrollOffsetPx = null) // 20% revealed
        assertEquals(0f, revealState.resolveFlingTarget(velocityY = 0f, topScrollOffsetPx = null))
    }

    @Test
    fun `alpha stays opaque when fadeWhileTucking is disabled and height updates preserve closed state`() {
        val state = newState(heightPx = 200, fadeWhileTucking = false)
        state.onListScrolled(consumedY = -200f, topScrollOffsetPx = null)
        assertEquals(1f, state.cardAlpha)

        state.updateCardHeight(240)
        assertEquals(-240f, state.heightOffsetPx)
        assertTrue(state.collapseFraction == 1f)
    }
}
