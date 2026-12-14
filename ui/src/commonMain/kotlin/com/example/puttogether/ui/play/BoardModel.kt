package com.example.puttogether.ui.play

import androidx.compose.ui.geometry.Offset
import com.example.puttogether.core.model.Box
import com.example.puttogether.core.model.Point
import com.example.puttogether.core.model.Transform
import kotlin.math.min

/** Screen = world × scale + offset. World is in puzzle units. */
data class Camera(val scale: Float, val ox: Float, val oy: Float) {

    fun toWorld(s: Offset): Point = Point(((s.x - ox) / scale).toDouble(), ((s.y - oy) / scale).toDouble())

    fun toScreen(p: Point): Offset = Offset((p.x * scale + ox).toFloat(), (p.y * scale + oy).toFloat())

    /** Zoomed by [factor] about screen point [focus]. */
    fun zoomed(factor: Float, focus: Offset): Camera {
        val s = scale * factor
        return Camera(s, focus.x - (focus.x - ox) * factor, focus.y - (focus.y - oy) * factor)
    }

    fun panned(d: Offset) = copy(ox = ox + d.x, oy = oy + d.y)

    companion object {
        val ZERO = Camera(1f, 0f, 0f)

        /** Fits [box] into a view, leaving room for the controls at the top and bottom. */
        fun fit(box: Box, viewW: Float, viewH: Float, topInset: Float, bottomInset: Float): Camera {
            val availH = (viewH - topInset - bottomInset).coerceAtLeast(viewH * 0.4f)
            val s = min(viewW / box.width.toFloat(), availH / box.height.toFloat()) * 0.92f
            val cx = viewW / 2
            val cy = topInset + availH / 2
            return Camera(s, (cx - box.centerX * s).toFloat(), (cy - box.centerY * s).toFloat())
        }

        fun lerp(a: Camera, b: Camera, t: Float) = Camera(
            a.scale + (b.scale - a.scale) * t,
            a.ox + (b.ox - a.ox) * t,
            a.oy + (b.oy - a.oy) * t,
        )
    }
}

/** A group being dragged by this player. */
data class Drag(
    val group: Int,
    val piece: Int,
    /** World point under the finger when the drag began. */
    val startWorld: Point,
    val startT: Transform,
    val current: Transform,
    /** Finger position on screen, for edge panning. */
    val pointer: Offset,
    /** Where the finger was when the drag began. */
    val startPointer: Offset,
    /** When the piece was lifted (System.nanoTime), for the lift animation. */
    val liftedAt: Long,
    /** Pulled out of the tray rather than picked up from the table. */
    val fromTray: Boolean = false,
)

/**
 * Some pieces moving from one transform to another: a snap settling into
 * place, a quarter turn, or another player's drop gliding in.
 */
class Settle(
    val pieces: IntArray,
    val from: Transform,
    val to: Transform,
    /** Solved-layout point that travels in a straight line (the turn's pivot). */
    val pivot: Point,
    val startNanos: Long,
    val durationMs: Int,
) {
    fun progress(now: Long): Float = ((now - startNanos) / 1e6f / durationMs).coerceIn(0f, 1f)
    fun done(now: Long) = progress(now) >= 1f
}

/** Smooth ease-out for settles and camera moves. */
fun easeOut(t: Float): Float {
    val u = 1 - t
    return 1 - u * u * u
}
