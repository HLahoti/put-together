package com.example.puttogether.haptics

import android.os.VibrationEffect

/**
 * Haptics: one pattern per event. Each step is a composition primitive
 * (API 30+; LOW_TICK/THUD/SPIN need 31+) at a scale, after a delay.
 * Phones missing a primitive fall back to [Step.fallback] or a predefined
 * effect. PRIMITIVE_TICK is too faint on some phones (learnt on Reversi),
 * so taps use a scaled-down CLICK.
 *
 * The rest of the app's tunables are in AppConfig (shared with the browser
 * version); these stay here because they are made of Android constants.
 */
object HapticPatterns {
    data class Step(val primitive: Int, val scale: Float, val delayMs: Int = 0, val fallback: Int? = null)

    /** Predefined effect (API 29) used when primitives aren't supported. */
    data class Pattern(val steps: List<Step>, val predefined: Int, val oneShotMs: Long)

    private const val CLICK = VibrationEffect.Composition.PRIMITIVE_CLICK
    private const val TICK = VibrationEffect.Composition.PRIMITIVE_TICK
    private const val LOW_TICK = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
    private const val THUD = VibrationEffect.Composition.PRIMITIVE_THUD
    private const val QUICK_RISE = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
    private const val SLOW_RISE = VibrationEffect.Composition.PRIMITIVE_SLOW_RISE

    val TAP = Pattern(listOf(Step(CLICK, 0.35f)), VibrationEffect.EFFECT_TICK, 10)
    val PICK_UP = Pattern(listOf(Step(LOW_TICK, 0.7f, fallback = CLICK)), VibrationEffect.EFFECT_TICK, 8)
    val SNAP = Pattern(listOf(Step(CLICK, 0.8f)), VibrationEffect.EFFECT_CLICK, 14)
    val MULTI_SNAP = Pattern(listOf(Step(CLICK, 0.9f), Step(CLICK, 0.7f, 45)), VibrationEffect.EFFECT_DOUBLE_CLICK, 24)
    val LOCK = Pattern(listOf(Step(THUD, 0.9f, fallback = CLICK)), VibrationEffect.EFFECT_HEAVY_CLICK, 20)
    val BORDER_DONE = Pattern(listOf(Step(QUICK_RISE, 0.6f), Step(CLICK, 0.8f, 60)), VibrationEffect.EFFECT_DOUBLE_CLICK, 30)
    val COMPLETE = Pattern(
        listOf(Step(SLOW_RISE, 0.7f), Step(CLICK, 0.9f, 80), Step(CLICK, 0.6f, 120)),
        VibrationEffect.EFFECT_HEAVY_CLICK, 40,
    )
    val DENIED = Pattern(listOf(Step(LOW_TICK, 0.5f, fallback = TICK), Step(LOW_TICK, 0.5f, 70, fallback = TICK)), VibrationEffect.EFFECT_DOUBLE_CLICK, 12)
    val PLAYER_JOINED = Pattern(listOf(Step(LOW_TICK, 0.6f, fallback = CLICK)), VibrationEffect.EFFECT_TICK, 10)

    /** Ignore an effect that starts sooner than this after the last one. */
    const val MIN_GAP_MS: Long = 30
}
