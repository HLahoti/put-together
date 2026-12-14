package com.example.puttogether.haptics

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import kotlin.math.roundToInt

/**
 * Haptics through [Vibrator] directly. View.performHapticFeedback (and Compose's
 * LocalHapticFeedback) goes quiet when the system "touch feedback" switch is
 * off; this keeps working either way, and respects the in-app setting instead.
 *
 * Patterns come from [AppConfig.Haptics]. Composition primitives are used when
 * the phone supports them (checked once per primitive), then predefined
 * effects, then a plain one-shot.
 */
class VibratorHaptics(context: Context, private val settings: UserSettings) : Haptics {

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }?.takeIf { it.hasVibrator() }

    private val supported = HashMap<Int, Boolean>()
    private var lastAt = 0L

    override fun play(event: HapticEvent) {
        val vibrator = vibrator ?: return
        if (!settings.hapticsOn.value) return
        val now = SystemClock.uptimeMillis()
        if (event != HapticEvent.COMPLETE && now - lastAt < AppConfig.Haptics.MIN_GAP_MS) return
        lastAt = now
        val strength = settings.hapticStrength.value.coerceIn(0.1f, 1f)
        runCatching { vibrate(vibrator, patternFor(event), strength) }
    }

    private fun patternFor(event: HapticEvent): AppConfig.Haptics.Pattern = when (event) {
        HapticEvent.TAP -> AppConfig.Haptics.TAP
        HapticEvent.PICK_UP -> AppConfig.Haptics.PICK_UP
        HapticEvent.SNAP -> AppConfig.Haptics.SNAP
        HapticEvent.MULTI_SNAP -> AppConfig.Haptics.MULTI_SNAP
        HapticEvent.LOCK -> AppConfig.Haptics.LOCK
        HapticEvent.BORDER_DONE -> AppConfig.Haptics.BORDER_DONE
        HapticEvent.COMPLETE -> AppConfig.Haptics.COMPLETE
        HapticEvent.DENIED -> AppConfig.Haptics.DENIED
        HapticEvent.PLAYER_JOINED -> AppConfig.Haptics.PLAYER_JOINED
    }

    @SuppressLint("MissingPermission") // VIBRATE is declared in the manifest.
    private fun vibrate(vibrator: Vibrator, pattern: AppConfig.Haptics.Pattern, strength: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val composition = VibrationEffect.startComposition()
            var ok = true
            for (step in pattern.steps) {
                val primitive = when {
                    isSupported(vibrator, step.primitive) -> step.primitive
                    step.fallback != null && isSupported(vibrator, step.fallback) -> step.fallback
                    else -> { ok = false; break }
                }
                composition.addPrimitive(primitive, (step.scale * strength).coerceIn(0f, 1f), step.delayMs)
            }
            if (ok) {
                vibrator.vibrate(composition.compose())
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator.vibrate(VibrationEffect.createPredefined(pattern.predefined))
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val amplitude = (strength * 255).roundToInt().coerceIn(1, 255)
            vibrator.vibrate(VibrationEffect.createOneShot(pattern.oneShotMs, amplitude))
            return
        }
        @Suppress("DEPRECATION")
        vibrator.vibrate(pattern.oneShotMs)
    }

    private fun isSupported(vibrator: Vibrator, primitive: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return supported.getOrPut(primitive) { vibrator.areAllPrimitivesSupported(primitive) }
    }
}
