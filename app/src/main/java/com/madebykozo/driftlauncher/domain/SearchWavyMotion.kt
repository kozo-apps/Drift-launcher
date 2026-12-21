package com.madebykozo.driftlauncher.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class WavyOffset(val dx: Float, val dy: Float)

object SearchWavyMotion {
    const val MAX_RADIUS_DP = 6f

    private const val TWO_PI = PI * 2.0
    private const val SPEED_SCALE = 0.28

    fun computeOffset(
        index: Int,
        timeSeconds: Float,
        maxRadiusPx: Float,
        seed: Int = 0
    ): WavyOffset {
        if (!maxRadiusPx.isFinite() || maxRadiusPx <= 0f || !timeSeconds.isFinite()) {
            return WavyOffset(0f, 0f)
        }

        val h1 = mixHash(index * 73856093 xor (seed * 19349663) xor 0x9E3779B9.toInt())
        val h2 = mixHash(index * 83492791 xor (seed * 297121507) xor 0x517CC1B7.toInt())

        val u1 = ((h1 ushr 0) and 0xFFFF) / 65536.0
        val u2 = ((h1 ushr 16) and 0xFFFF) / 65536.0
        val u3 = ((h2 ushr 0) and 0xFFFF) / 65536.0
        val u4 = ((h2 ushr 16) and 0xFFFF) / 65536.0

        val phaseX = u1 * TWO_PI
        val phaseY = u2 * TWO_PI + 1.15
        val omegaX = (1.30 + u3 * 0.75) * SPEED_SCALE
        val omegaY = (1.10 + u4 * 0.80) * SPEED_SCALE

        val t = timeSeconds.toDouble()
        val rawX = 0.72 * sin(omegaX * t + phaseX) + 0.28 * cos(omegaY * 0.63 * t + phaseY)
        val rawY = 0.72 * cos(omegaY * t + phaseY) + 0.28 * sin(omegaX * 0.57 * t + phaseX)

        var dx = (rawX * 0.70 * maxRadiusPx).toFloat()
        var dy = (rawY * 0.70 * maxRadiusPx).toFloat()

        val magnitude = hypot(dx, dy)
        if (magnitude > maxRadiusPx) {
            val safeLimit = maxRadiusPx * (1f - 1e-5f)
            val scale = safeLimit / magnitude
            dx *= scale
            dy *= scale
        }

        return WavyOffset(dx = dx, dy = dy)
    }

    private fun mixHash(value: Int): Int {
        var x = value
        x = x xor (x ushr 16)
        x *= 0x7FEB352D
        x = x xor (x ushr 15)
        x *= 0x846CA68B.toInt()
        x = x xor (x ushr 16)
        return x
    }
}
