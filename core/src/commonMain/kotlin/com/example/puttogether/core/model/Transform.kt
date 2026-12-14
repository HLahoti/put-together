package com.example.puttogether.core.model

import kotlinx.serialization.Serializable
import kotlin.math.hypot

/**
 * Where a group of joined pieces sits on the table: a quarter-turn rotation
 * followed by a translation, applied to the *solved* layout.
 *
 * Every piece in a group shares the group's transform, so a piece's table
 * position is `transform.apply(solved position)`. That means:
 *  - joining two groups = giving them the same transform (fit is automatic);
 *  - "in the frame" = the identity transform;
 *  - two neighbouring pieces fit exactly when their groups' transforms match.
 *
 * Rotation is clockwise in y-down screen coordinates, in quarter turns (0..3),
 * matching android.graphics.Canvas.rotate with positive degrees.
 */
@Serializable
data class Transform(val x: Double, val y: Double, val rot: Int = 0) {

    fun apply(px: Double, py: Double): Point = when (rot and 3) {
        0 -> Point(px + x, py + y)
        1 -> Point(-py + x, px + y)
        2 -> Point(-px + x, -py + y)
        else -> Point(py + x, -px + y)
    }

    fun apply(p: Point): Point = apply(p.x, p.y)

    /** Table position → solved-layout position. */
    fun invert(wx: Double, wy: Double): Point {
        val dx = wx - x
        val dy = wy - y
        return when (rot and 3) {
            0 -> Point(dx, dy)
            1 -> Point(dy, -dx)
            2 -> Point(-dx, -dy)
            else -> Point(-dy, dx)
        }
    }

    val degrees: Float get() = (rot and 3) * 90f

    /** Translated by (dx, dy) on the table. */
    fun moved(dx: Double, dy: Double) = copy(x = x + dx, y = y + dy)

    /**
     * Turned by [turns] quarter turns about [pivot] (a solved-layout point),
     * keeping that point where it is on the table.
     */
    fun rotatedAbout(pivot: Point, turns: Int): Transform {
        val world = apply(pivot)
        val r = ((rot + turns) % 4 + 4) % 4
        val turned = Transform(0.0, 0.0, r).apply(pivot)
        return Transform(world.x - turned.x, world.y - turned.y, r)
    }

    /** How far apart two transforms are; only meaningful when the rotations match. */
    fun distanceTo(o: Transform): Double = hypot(x - o.x, y - o.y)

    companion object {
        val IDENTITY = Transform(0.0, 0.0, 0)

        /** Places a piece so its solved-layout point [anchor] lands on table point [at]. */
        fun placing(anchor: Point, at: Point, rot: Int): Transform {
            val turned = Transform(0.0, 0.0, rot).apply(anchor)
            return Transform(at.x - turned.x, at.y - turned.y, rot and 3)
        }
    }
}
