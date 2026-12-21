package com.madebykozo.driftlauncher.haptics

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

internal enum class PredefinedHapticEffect {
    TICK,
    HEAVY_CLICK
}

internal interface HapticDriver {
    val hasVibrator: Boolean
    val hasAmplitudeControl: Boolean

    fun vibrateOneShot(durationMs: Long, amplitude: Int)
    fun vibrateDefaultAmplitude(durationMs: Long)
    fun vibratePredefinedOrFallback(effect: PredefinedHapticEffect, fallbackDurationMs: Long)
    fun cancel()
}

internal data class HoldRampStep(
    val threshold: Float,
    val durationMs: Long,
    val amplitude: Int,
    val fallbackDurationMs: Long
)

class HapticFeedbackController internal constructor(
    private val driver: HapticDriver,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    constructor(context: Context) : this(
        driver = AndroidHapticDriver(context.applicationContext ?: context),
        clockMs = SystemClock::elapsedRealtime
    )

    private var lastCooldownTapMs: Long? = null
    private var lastHoldStepIndex: Int = -1

    fun tapShort() {
        if (!driver.hasVibrator) return
        if (driver.hasAmplitudeControl) {
            driver.vibrateOneShot(TAP_SHORT_DURATION_MS, TAP_SHORT_AMPLITUDE)
        } else {
            driver.vibratePredefinedOrFallback(
                effect = PredefinedHapticEffect.TICK,
                fallbackDurationMs = TAP_SHORT_DURATION_MS
            )
        }
    }

    fun tapWithCooldown(cooldownMs: Long = DEFAULT_TAP_COOLDOWN_MS) {
        if (!driver.hasVibrator) return
        val now = clockMs()
        val effectiveCooldown = cooldownMs.coerceAtLeast(0L)
        val previous = lastCooldownTapMs
        if (previous != null && effectiveCooldown > 0L) {
            val elapsed = now - previous
            if (elapsed in 0L until effectiveCooldown) {
                return
            }
        }
        lastCooldownTapMs = now
        tapShort()
    }

    fun onHoldProgress(progress: Float) {
        if (!progress.isFinite()) return
        if (progress <= 0f) {
            lastHoldStepIndex = -1
            return
        }

        val clamped = progress.coerceIn(0f, 1f)
        var targetStepIndex = -1
        for (index in HOLD_RAMP_STEPS.indices) {
            if (clamped >= HOLD_RAMP_STEPS[index].threshold) {
                targetStepIndex = index
            } else {
                break
            }
        }

        if (targetStepIndex <= lastHoldStepIndex) return
        lastHoldStepIndex = targetStepIndex

        if (!driver.hasVibrator) return
        val step = HOLD_RAMP_STEPS[targetStepIndex]
        if (driver.hasAmplitudeControl) {
            driver.vibrateOneShot(step.durationMs, step.amplitude)
        } else {
            driver.vibrateDefaultAmplitude(step.fallbackDurationMs)
        }
    }

    fun onHoldComplete() {
        lastHoldStepIndex = -1
        if (!driver.hasVibrator) return
        if (driver.hasAmplitudeControl) {
            driver.vibrateOneShot(HOLD_COMPLETE_DURATION_MS, HOLD_COMPLETE_AMPLITUDE)
        } else {
            driver.vibratePredefinedOrFallback(
                effect = PredefinedHapticEffect.HEAVY_CLICK,
                fallbackDurationMs = HOLD_COMPLETE_DURATION_MS
            )
        }
    }

    fun cancelHold() {
        lastHoldStepIndex = -1
        if (!driver.hasVibrator) return
        driver.cancel()
    }

    companion object {
        const val DEFAULT_TAP_COOLDOWN_MS = 450L
        internal const val TAP_SHORT_DURATION_MS = 12L
        internal const val TAP_SHORT_AMPLITUDE = 75
        internal const val HOLD_COMPLETE_DURATION_MS = 24L
        internal const val HOLD_COMPLETE_AMPLITUDE = 225

        internal val HOLD_RAMP_STEPS: List<HoldRampStep> = listOf(
            HoldRampStep(threshold = 0.12f, durationMs = 8L, amplitude = 40, fallbackDurationMs = 7L),
            HoldRampStep(threshold = 0.25f, durationMs = 9L, amplitude = 58, fallbackDurationMs = 8L),
            HoldRampStep(threshold = 0.38f, durationMs = 10L, amplitude = 78, fallbackDurationMs = 10L),
            HoldRampStep(threshold = 0.50f, durationMs = 11L, amplitude = 98, fallbackDurationMs = 11L),
            HoldRampStep(threshold = 0.62f, durationMs = 12L, amplitude = 120, fallbackDurationMs = 13L),
            HoldRampStep(threshold = 0.74f, durationMs = 13L, amplitude = 142, fallbackDurationMs = 15L),
            HoldRampStep(threshold = 0.85f, durationMs = 15L, amplitude = 164, fallbackDurationMs = 16L),
            HoldRampStep(threshold = 0.94f, durationMs = 16L, amplitude = 185, fallbackDurationMs = 18L)
        )
    }
}

private class AndroidHapticDriver(context: Context) : HapticDriver {

    private val vibrator: Vibrator? = resolveVibrator(context)

    override val hasVibrator: Boolean
        get() = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)

    override val hasAmplitudeControl: Boolean
        get() = runCatching { vibrator?.hasAmplitudeControl() == true }.getOrDefault(false)

    override fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val activeVibrator = vibrator ?: return
        if (!hasVibrator) return
        val safeDuration = durationMs.coerceAtLeast(1L)
        val safeAmplitude = amplitude.coerceIn(1, 255)
        runCatching {
            activeVibrator.vibrate(VibrationEffect.createOneShot(safeDuration, safeAmplitude))
        }
    }

    override fun vibrateDefaultAmplitude(durationMs: Long) {
        val activeVibrator = vibrator ?: return
        if (!hasVibrator) return
        val safeDuration = durationMs.coerceAtLeast(1L)
        runCatching {
            activeVibrator.vibrate(
                VibrationEffect.createOneShot(safeDuration, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    override fun vibratePredefinedOrFallback(
        effect: PredefinedHapticEffect,
        fallbackDurationMs: Long
    ) {
        val activeVibrator = vibrator ?: return
        if (!hasVibrator) return
        val safeDuration = fallbackDurationMs.coerceAtLeast(1L)
        runCatching {
            val vibrationEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = when (effect) {
                    PredefinedHapticEffect.TICK -> VibrationEffect.EFFECT_TICK
                    PredefinedHapticEffect.HEAVY_CLICK -> VibrationEffect.EFFECT_HEAVY_CLICK
                }
                VibrationEffect.createPredefined(effectId)
            } else {
                VibrationEffect.createOneShot(safeDuration, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            activeVibrator.vibrate(vibrationEffect)
        }
    }

    override fun cancel() {
        val activeVibrator = vibrator ?: return
        runCatching {
            activeVibrator.cancel()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager =
                    context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }
}
