package com.madebykozo.driftlauncher.haptics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticFeedbackControllerTest {

    private sealed interface RecordedEvent {
        data class OneShot(val durationMs: Long, val amplitude: Int) : RecordedEvent
        data class DefaultAmplitude(val durationMs: Long) : RecordedEvent
        data class Predefined(
            val effect: PredefinedHapticEffect,
            val fallbackDurationMs: Long
        ) : RecordedEvent

        data object Cancel : RecordedEvent
    }

    private class FakeHapticDriver(
        override val hasVibrator: Boolean = true,
        override val hasAmplitudeControl: Boolean = true
    ) : HapticDriver {
        val events = mutableListOf<RecordedEvent>()

        override fun vibrateOneShot(durationMs: Long, amplitude: Int) {
            events += RecordedEvent.OneShot(durationMs, amplitude)
        }

        override fun vibrateDefaultAmplitude(durationMs: Long) {
            events += RecordedEvent.DefaultAmplitude(durationMs)
        }

        override fun vibratePredefinedOrFallback(
            effect: PredefinedHapticEffect,
            fallbackDurationMs: Long
        ) {
            events += RecordedEvent.Predefined(effect, fallbackDurationMs)
        }

        override fun cancel() {
            events += RecordedEvent.Cancel
        }
    }

    @Test
    fun tapShort_withAmplitudeControl_triggersCrispShortTick() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        val controller = HapticFeedbackController(driver = driver)

        controller.tapShort()

        assertEquals(
            listOf(
                RecordedEvent.OneShot(
                    durationMs = HapticFeedbackController.TAP_SHORT_DURATION_MS,
                    amplitude = HapticFeedbackController.TAP_SHORT_AMPLITUDE
                )
            ),
            driver.events
        )
    }

    @Test
    fun tapShort_withoutAmplitudeControl_usesPredefinedTickWithFallback() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = false)
        val controller = HapticFeedbackController(driver = driver)

        controller.tapShort()

        assertEquals(
            listOf(
                RecordedEvent.Predefined(
                    effect = PredefinedHapticEffect.TICK,
                    fallbackDurationMs = HapticFeedbackController.TAP_SHORT_DURATION_MS
                )
            ),
            driver.events
        )
    }

    @Test
    fun tapWithCooldown_triggersOnceSuppressesWithinWindowAndRetriggersAfterCooldown() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        var nowMs = 1_000L
        val controller = HapticFeedbackController(driver = driver, clockMs = { nowMs })

        controller.tapWithCooldown(450L)
        assertEquals(1, driver.events.size)

        nowMs = 1_000L
        controller.tapWithCooldown(450L)
        nowMs = 1_250L
        controller.tapWithCooldown(450L)
        nowMs = 1_449L
        controller.tapWithCooldown(450L)
        assertEquals("Calls within < 450ms should be suppressed", 1, driver.events.size)

        nowMs = 1_450L
        controller.tapWithCooldown(450L)
        assertEquals("Call at >= 450ms should re-trigger", 2, driver.events.size)

        nowMs = 1_899L
        controller.tapWithCooldown(450L)
        assertEquals("Calls within < 450ms of second trigger should be suppressed", 2, driver.events.size)

        nowMs = 1_900L
        controller.tapWithCooldown(450L)
        assertEquals("Call at >= 450ms after second trigger should re-trigger", 3, driver.events.size)
    }

    @Test
    fun onHoldProgress_withAmplitudeControl_escalatesMonotonicallyWithoutRefiring() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        val controller = HapticFeedbackController(driver = driver)

        // Sweep from 0f to 1f in small increments
        for (i in 0..100) {
            controller.onHoldProgress(i / 100f)
        }
        // Repeated calls at high or slightly regressed progress (> 0f) must not re-fire
        controller.onHoldProgress(1.0f)
        controller.onHoldProgress(0.95f)
        controller.onHoldProgress(0.50f)

        val pulses = driver.events.filterIsInstance<RecordedEvent.OneShot>()
        assertEquals(HapticFeedbackController.HOLD_RAMP_STEPS.size, pulses.size)
        assertEquals(driver.events.size, pulses.size)

        for (i in 1 until pulses.size) {
            assertTrue(
                "Expected strictly increasing amplitude at step $i: ${pulses[i - 1].amplitude} -> ${pulses[i].amplitude}",
                pulses[i].amplitude > pulses[i - 1].amplitude
            )
            assertTrue(
                "Expected non-decreasing duration at step $i: ${pulses[i - 1].durationMs} -> ${pulses[i].durationMs}",
                pulses[i].durationMs >= pulses[i - 1].durationMs
            )
        }
    }

    @Test
    fun onHoldProgress_withoutAmplitudeControl_escalatesFallbackDurationsWithoutRefiring() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = false)
        val controller = HapticFeedbackController(driver = driver)

        for (i in 0..100) {
            controller.onHoldProgress(i / 100f)
        }
        controller.onHoldProgress(1.0f)
        controller.onHoldProgress(0.80f)

        val pulses = driver.events.filterIsInstance<RecordedEvent.DefaultAmplitude>()
        assertEquals(HapticFeedbackController.HOLD_RAMP_STEPS.size, pulses.size)
        assertEquals(driver.events.size, pulses.size)

        for (i in 1 until pulses.size) {
            assertTrue(
                "Expected strictly increasing fallback duration at step $i: ${pulses[i - 1].durationMs} -> ${pulses[i].durationMs}",
                pulses[i].durationMs > pulses[i - 1].durationMs
            )
        }
    }

    @Test
    fun onHoldProgress_resetsStepStateWhenProgressReachesZero() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        val controller = HapticFeedbackController(driver = driver)

        controller.onHoldProgress(0.15f)
        controller.onHoldProgress(0.30f)
        assertEquals(2, driver.events.size)

        // Reset via 0f and ramp again
        controller.onHoldProgress(0f)
        controller.onHoldProgress(0.15f)
        assertEquals(3, driver.events.size)
        assertEquals(driver.events[0], driver.events[2])
    }

    @Test
    fun onHoldComplete_emitsDistinctStrongerPulseAndResetsHoldState() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        val controller = HapticFeedbackController(driver = driver)

        for (i in 0..100) {
            controller.onHoldProgress(i / 100f)
        }
        val lastRampPulse = driver.events.last() as RecordedEvent.OneShot

        controller.onHoldComplete()

        val completePulse = driver.events.last() as RecordedEvent.OneShot
        assertEquals(HapticFeedbackController.HOLD_COMPLETE_DURATION_MS, completePulse.durationMs)
        assertEquals(HapticFeedbackController.HOLD_COMPLETE_AMPLITUDE, completePulse.amplitude)
        assertTrue(completePulse.amplitude > lastRampPulse.amplitude)
        assertTrue(completePulse.durationMs > lastRampPulse.durationMs)

        // Next hold ramps cleanly from step 0 again
        val countBeforeNextHold = driver.events.size
        controller.onHoldProgress(0.12f)
        assertEquals(countBeforeNextHold + 1, driver.events.size)
        assertEquals(
            RecordedEvent.OneShot(
                durationMs = HapticFeedbackController.HOLD_RAMP_STEPS.first().durationMs,
                amplitude = HapticFeedbackController.HOLD_RAMP_STEPS.first().amplitude
            ),
            driver.events.last()
        )
    }

    @Test
    fun onHoldComplete_withoutAmplitudeControl_usesHeavyClickPredefinedFallback() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = false)
        val controller = HapticFeedbackController(driver = driver)

        controller.onHoldProgress(0.50f)
        controller.onHoldComplete()

        assertEquals(
            RecordedEvent.Predefined(
                effect = PredefinedHapticEffect.HEAVY_CLICK,
                fallbackDurationMs = HapticFeedbackController.HOLD_COMPLETE_DURATION_MS
            ),
            driver.events.last()
        )
    }

    @Test
    fun cancelHold_cancelsVibrationAndResetsHoldStateForSubsequentHold() {
        val driver = FakeHapticDriver(hasVibrator = true, hasAmplitudeControl = true)
        val controller = HapticFeedbackController(driver = driver)

        controller.onHoldProgress(0.15f)
        controller.onHoldProgress(0.40f)
        assertEquals(2, driver.events.size)

        controller.cancelHold()
        assertEquals(RecordedEvent.Cancel, driver.events.last())

        // Subsequent hold starts cleanly from step 0 again
        controller.onHoldProgress(0.12f)
        assertEquals(4, driver.events.size)
        assertEquals(driver.events[0], driver.events[3])
    }

    @Test
    fun noVibrator_safelyIgnoresAllHapticRequests() {
        val driver = FakeHapticDriver(hasVibrator = false, hasAmplitudeControl = false)
        var nowMs = 0L
        val controller = HapticFeedbackController(driver = driver, clockMs = { nowMs })

        controller.tapShort()
        controller.tapWithCooldown()
        nowMs = 1_000L
        controller.tapWithCooldown()
        controller.onHoldProgress(0.5f)
        controller.onHoldProgress(Float.NaN)
        controller.onHoldComplete()
        controller.cancelHold()

        assertTrue("Expected zero driver events when device has no vibrator", driver.events.isEmpty())
    }
}
