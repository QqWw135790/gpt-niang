package io.github.gptniang

import kotlin.math.roundToInt

internal object PetState {
    const val MIN_SIZE = 84
    const val MAX_SIZE = 220
    const val DEFAULT_SIZE = 140
    const val SLEEP_AFTER = 120_000L
    const val MAX_IMPORT_BYTES = 16 * 1024 * 1024
    const val TEXTURE_EDGE = 768
    private const val MAX_SOURCE_PIXELS = 48_000_000L

    data class Position(val x: Int, val y: Int)

    enum class Gesture { WAITING, PETTING, DRAGGING }
    enum class Rest { AWAKE, ASLEEP }

    enum class PowerMode(val targetFps: Int, val blinkIntervalMs: Long, val automaticWalk: Boolean) {
        STANDARD(20, 4_900L, true),
        LOW_POWER(15, 9_800L, false);

        val frameIntervalMs: Long get() = 1_000L / targetFps
    }

    fun defaultsToLowPower(model: String): Boolean =
        model.contains("V1818CA", ignoreCase = true) || model.trim().endsWith("Y93s", ignoreCase = true)

    fun classifyMovement(inHead: Boolean, distance: Float, slop: Int): Gesture = when {
        distance >= slop * (if (inHead) 3 else 1) -> Gesture.DRAGGING
        inHead && distance >= slop -> Gesture.PETTING
        else -> Gesture.WAITING
    }

    fun rest(inactiveMillis: Long): Rest =
        if (inactiveMillis >= SLEEP_AFTER) Rest.ASLEEP else Rest.AWAKE

    fun clamp(x: Int, y: Int, width: Int, height: Int, petWidth: Int, petHeight: Int) =
        Position(x.coerceIn(0, (width - petWidth).coerceAtLeast(0)),
            y.coerceIn(0, (height - petHeight).coerceAtLeast(0)))

    fun fraction(position: Int, available: Int): Float =
        if (available <= 0) 0.5f else (position.toFloat() / available).coerceIn(0f, 1f)

    fun position(fraction: Float, available: Int): Int =
        (fraction.coerceIn(0f, 1f) * available.coerceAtLeast(0)).roundToInt()

    fun allowedImage(mime: String?, width: Int, height: Int): Boolean =
        mime in setOf("image/png", "image/webp") &&
            width > 0 && height > 0 && width.toLong() * height <= MAX_SOURCE_PIXELS
}
