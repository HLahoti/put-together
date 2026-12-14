package com.example.puttogether.spike

import com.example.puttogether.core.rng.SplitMix64
import org.jetbrains.skia.Color
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.PI
import kotlin.math.sin

/**
 * A drawn landscape standing in for a photo: varied enough that pieces can be
 * told apart, with no photo import or download needed for this test.
 */
object SampleImage {

    fun make(width: Int, height: Int, seed: Long = 7): Image {
        val surface = Surface.makeRasterN32Premul(width, height)
        val c = surface.canvas
        val w = width.toFloat()
        val h = height.toFloat()
        val rng = SplitMix64(seed)
        val p = Paint().apply { isAntiAlias = true }

        // Sky: dusk gradient in bands.
        val bands = 96
        for (i in 0 until bands) {
            val f = i / (bands - 1f)
            p.color = mix(0xFF2B3A67.toInt(), 0xFFF2A65A.toInt(), f)
            c.drawRect(Rect.makeXYWH(0f, h * 0.62f * i / bands, w, h * 0.62f / bands + 1f), p)
        }
        // Sun and haze.
        for (k in 6 downTo 0) {
            p.color = Color.makeARGB(if (k == 0) 255 else 22, 255, 226, 160)
            c.drawCircle(w * 0.7f, h * 0.45f, h * (0.07f + k * 0.035f), p)
        }
        // Three ranges of hills, far to near.
        val hills = intArrayOf(0xFF6B5B8A.toInt(), 0xFF3E6B5A.toInt(), 0xFF2F4F3A.toInt())
        for ((layer, colour) in hills.withIndex()) {
            val base = h * (0.55f + layer * 0.12f)
            val b = PathBuilder()
            b.moveTo(0f, h)
            val steps = 48
            val phase = rng.nextDouble() * 2 * PI
            for (s in 0..steps) {
                val x = w * s / steps
                val y = base - (h * 0.06f * sin(s * 0.35 + phase) + h * 0.03f * sin(s * 0.9 + phase * 2)).toFloat()
                b.lineTo(x, y)
            }
            b.lineTo(w, h)
            b.closePath()
            p.color = colour
            c.drawPath(b.detach(), p)
        }
        // Meadow flowers.
        val flowers = intArrayOf(0xFFE85D75.toInt(), 0xFFF7D154.toInt(), 0xFFF4F1EA.toInt(), 0xFF8E7DD8.toInt(), 0xFFF28C38.toInt())
        repeat(900) {
            val y = h * (0.78f + 0.22f * rng.nextDouble().toFloat())
            val x = w * rng.nextDouble().toFloat()
            val r = h * (0.003f + 0.006f * (y / h - 0.78f) / 0.22f) * (0.6f + rng.nextDouble().toFloat())
            p.color = flowers[rng.nextInt(flowers.size)]
            c.drawCircle(x, y, r, p)
        }
        // Birds, so the sky isn't one flat colour.
        p.color = Color.makeARGB(200, 30, 30, 50)
        repeat(40) {
            val x = w * rng.nextDouble().toFloat()
            val y = h * 0.4f * rng.nextDouble().toFloat()
            c.drawCircle(x, y, h * 0.004f, p)
        }
        return surface.makeImageSnapshot()
    }

    private fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(v: Int, s: Int) = (v shr s) and 0xFF
        fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * f).toInt()
        return Color.makeARGB(255, m(16), m(8), m(0))
    }
}
