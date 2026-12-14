package com.example.puttogether.core.model

import kotlin.math.max
import kotlin.math.min

/*
 * Plain geometry in puzzle units: 1 unit = one cell width. Nothing here depends
 * on screen size or image resolution, so every device agrees on positions.
 */

data class Point(val x: Double, val y: Double) {
    operator fun plus(o: Point) = Point(x + o.x, y + o.y)
    operator fun minus(o: Point) = Point(x - o.x, y - o.y)
    operator fun times(k: Double) = Point(x * k, y * k)
}

/** One cubic Bézier segment; it starts where the previous segment ended. */
data class Cubic(val c1: Point, val c2: Point, val end: Point)

/** Axis-aligned box. */
data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top
    val centerX: Double get() = (left + right) / 2
    val centerY: Double get() = (top + bottom) / 2

    fun contains(x: Double, y: Double): Boolean = x >= left && x <= right && y >= top && y <= bottom

    fun inflate(d: Double) = Box(left - d, top - d, right + d, bottom + d)

    fun union(o: Box) = Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))

    fun intersects(o: Box): Boolean = left < o.right && o.left < right && top < o.bottom && o.top < bottom
}

/** A closed outline made of cubic segments. */
class Outline(val start: Point, val segments: List<Cubic>) {

    /** Conservative bounds: a Bézier curve stays inside the hull of its control points. */
    fun bounds(): Box {
        var l = start.x
        var t = start.y
        var r = start.x
        var b = start.y
        for (s in segments) {
            for (p in arrayOf(s.c1, s.c2, s.end)) {
                l = min(l, p.x); r = max(r, p.x)
                t = min(t, p.y); b = max(b, p.y)
            }
        }
        return Box(l, t, r, b)
    }

    /** Flattened polygon as x0, y0, x1, y1, …, with [steps] points per segment. */
    fun flatten(steps: Int = 8): DoubleArray {
        val out = DoubleArray(segments.size * steps * 2)
        var i = 0
        var p0 = start
        for (s in segments) {
            for (k in 1..steps) {
                val t = k.toDouble() / steps
                val u = 1 - t
                val a = u * u * u
                val b = 3 * u * u * t
                val c = 3 * u * t * t
                val d = t * t * t
                out[i++] = a * p0.x + b * s.c1.x + c * s.c2.x + d * s.end.x
                out[i++] = a * p0.y + b * s.c1.y + c * s.c2.y + d * s.end.y
            }
            p0 = s.end
        }
        return out
    }
}

/** Even–odd point-in-polygon test on a flattened outline. */
fun polygonContains(poly: DoubleArray, x: Double, y: Double): Boolean {
    var inside = false
    val n = poly.size / 2
    var j = n - 1
    for (i in 0 until n) {
        val xi = poly[2 * i]
        val yi = poly[2 * i + 1]
        val xj = poly[2 * j]
        val yj = poly[2 * j + 1]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
        j = i
    }
    return inside
}
