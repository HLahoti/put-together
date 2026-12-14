package com.example.puttogether.ui.play

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.exp

/**
 * Mouse wheel (and trackpad pinch, which browsers send as a wheel) zooms
 * around the pointer: [onZoom] gets a factor above 1 to zoom in. Touch
 * screens never send these, so phones are unaffected.
 */
fun Modifier.wheelZoom(key: Any?, onZoom: (factor: Float, at: Offset) -> Unit): Modifier =
    pointerInput(key) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.firstOrNull() ?: continue
                val dy = change.scrollDelta.y
                if (dy == 0f) continue
                onZoom(exp(-dy * WHEEL_ZOOM_PER_NOTCH).coerceIn(0.5f, 2f), change.position)
                change.consume()
            }
        }
    }

/** One wheel notch zooms by about 16%. */
private const val WHEEL_ZOOM_PER_NOTCH = 0.15f
