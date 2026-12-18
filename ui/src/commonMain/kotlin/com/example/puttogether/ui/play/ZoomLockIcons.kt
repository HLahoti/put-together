package com.example.puttogether.ui.play

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The zoom lock in the play screen's bottom bar: a full-size padlock, closed
 * or open, with a small magnifying glass cut out of its body. The lock's state
 * is the biggest shape on the button; the glass says what it locks. Drawn on
 * the same 24-unit grid as the Material icons beside it, so it tints and sizes
 * like them.
 */
object ZoomLockIcons {
    val Locked: ImageVector by lazy { build("ZoomLocked", open = false) }
    val Unlocked: ImageVector by lazy { build("ZoomUnlocked", open = true) }

    private fun build(name: String, open: Boolean) = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // The shackle: closed into the body, or lifted with its left leg out.
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
        ) {
            if (open) {
                moveTo(16.5f, 10f)
                lineTo(16.5f, 6.3f)
                arcTo(4.5f, 4.5f, 0f, isMoreThanHalf = false, isPositiveArc = false, 7.5f, 6.3f)
                lineTo(7.5f, 6.8f)
            } else {
                moveTo(7.5f, 10f)
                lineTo(7.5f, 7f)
                arcTo(4.5f, 4.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 16.5f, 7f)
                lineTo(16.5f, 10f)
            }
        }
        // The body, with the glass's ring and handle left as holes (even-odd:
        // the ring sits between two circles, and the lens inside stays solid).
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            roundRect(4f, 10f, 20f, 22f, 2.5f)
            circle(LENS_X, LENS_Y, 3.45f)
            circle(LENS_X, LENS_Y, 1.75f)
            // The handle, running down-right from the ring, with a round end.
            moveTo(14.04f, 16.968f)
            lineTo(15.56f, 18.488f)
            arcTo(0.9f, 0.9f, 0f, isMoreThanHalf = false, isPositiveArc = true, 14.288f, 19.76f)
            lineTo(12.768f, 18.24f)
            close()
        }
    }.build()

    private const val LENS_X = 11f
    private const val LENS_Y = 15.2f

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx + r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx - r, cy)
        arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, cx + r, cy)
        close()
    }

    private fun PathBuilder.roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        moveTo(l + rad, t)
        lineTo(r - rad, t)
        arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, r, t + rad)
        lineTo(r, b - rad)
        arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, r - rad, b)
        lineTo(l + rad, b)
        arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, l, b - rad)
        lineTo(l, t + rad)
        arcTo(rad, rad, 0f, isMoreThanHalf = false, isPositiveArc = true, l + rad, t)
        close()
    }
}
