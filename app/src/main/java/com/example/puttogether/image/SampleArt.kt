package com.example.puttogether.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.puttogether.core.rng.SplitMix64
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generated sample pictures, so a first-time player can try a puzzle before
 * choosing a photo. Each has enough distinct regions to be solvable.
 */
object SampleArt {

    data class Sample(val id: Int, val title: String)

    val samples = listOf(
        Sample(0, "Dusk hills"),
        Sample(1, "Tide pools"),
        Sample(2, "Garden tiles"),
    )

    fun render(id: Int, width: Int = 2400, height: Int = 1800): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        when (id) {
            0 -> duskHills(c, width.toFloat(), height.toFloat())
            1 -> tidePools(c, width.toFloat(), height.toFloat())
            else -> gardenTiles(c, width.toFloat(), height.toFloat())
        }
        return bmp
    }

    private fun duskHills(c: Canvas, w: Float, h: Float) {
        val rng = SplitMix64(7)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.7f,
            intArrayOf(Color.rgb(32, 30, 74), Color.rgb(122, 72, 132), Color.rgb(246, 156, 112), Color.rgb(253, 214, 146)),
            floatArrayOf(0f, 0.45f, 0.8f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Stars
        repeat(220) {
            val x = (rng.nextDouble() * w).toFloat()
            val y = (rng.nextDouble() * h * 0.4).toFloat()
            p.color = Color.argb((80 + rng.nextInt(170)), 255, 248, 230)
            c.drawCircle(x, y, (1.5 + rng.nextDouble() * 3).toFloat(), p)
        }
        // Sun with a glow
        val sx = w * 0.68f
        val sy = h * 0.56f
        p.shader = RadialGradient(sx, sy, h * 0.35f, intArrayOf(Color.argb(170, 255, 226, 160), Color.argb(0, 255, 200, 140)), null, Shader.TileMode.CLAMP)
        c.drawCircle(sx, sy, h * 0.35f, p)
        p.shader = null
        p.color = Color.rgb(255, 236, 190)
        c.drawCircle(sx, sy, h * 0.085f, p)
        // Hills, back to front
        val hills = listOf(
            Triple(Color.rgb(146, 92, 140), 0.58f, 0.05f),
            Triple(Color.rgb(102, 66, 120), 0.64f, 0.07f),
            Triple(Color.rgb(66, 50, 98), 0.72f, 0.06f),
            Triple(Color.rgb(38, 34, 70), 0.82f, 0.05f),
            Triple(Color.rgb(22, 22, 44), 0.9f, 0.04f),
        )
        for ((i, hill) in hills.withIndex()) {
            val (color, base, amp) = hill
            val path = Path()
            path.moveTo(0f, h)
            val phase = rng.nextDouble() * 2 * PI
            val freq = 1.5 + i * 0.6
            var x = 0f
            while (x <= w) {
                val t = x / w
                val y = h * (base + amp * sin(t * freq * PI + phase).toFloat() + amp * 0.4f * sin(t * freq * 3.1 * PI + phase * 2).toFloat())
                path.lineTo(x, y)
                x += w / 200
            }
            path.lineTo(w, h)
            path.close()
            p.color = color
            c.drawPath(path, p)
        }
        // A few lit windows on the nearest hill
        p.color = Color.argb(220, 255, 214, 140)
        repeat(18) {
            val x = (w * 0.08 + rng.nextDouble() * w * 0.84).toFloat()
            val y = (h * 0.93 + rng.nextDouble() * h * 0.05).toFloat()
            c.drawRect(x, y, x + w * 0.006f, y + h * 0.01f, p)
        }
    }

    private fun tidePools(c: Canvas, w: Float, h: Float) {
        val rng = SplitMix64(11)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w, h,
            intArrayOf(Color.rgb(12, 52, 74), Color.rgb(22, 110, 128), Color.rgb(96, 182, 168)),
            null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Bands of water and foam
        for (band in 0 until 14) {
            val path = Path()
            val y0 = h * band / 13f
            val phase = rng.nextDouble() * 2 * PI
            path.moveTo(0f, y0)
            var x = 0f
            while (x <= w) {
                val y = y0 + h * 0.03f * sin(x / w * 6 * PI + phase).toFloat()
                path.lineTo(x, y)
                x += w / 160
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = h * (0.004f + band % 3 * 0.003f)
            p.color = Color.argb(70 + band * 8, 220, 245, 240)
            c.drawPath(path, p)
        }
        p.style = Paint.Style.FILL
        // Pebbles and pools
        repeat(90) {
            val x = (rng.nextDouble() * w).toFloat()
            val y = (rng.nextDouble() * h).toFloat()
            val r = (h * (0.01 + rng.nextDouble() * 0.05)).toFloat()
            val hue = floatArrayOf((20 + rng.nextDouble() * 40).toFloat(), (0.25 + rng.nextDouble() * 0.4).toFloat(), (0.55 + rng.nextDouble() * 0.4).toFloat())
            p.color = Color.HSVToColor(230, hue)
            c.drawOval(x - r, y - r * 0.7f, x + r, y + r * 0.7f, p)
            p.color = Color.argb(60, 255, 255, 255)
            c.drawOval(x - r * 0.6f, y - r * 0.55f, x + r * 0.1f, y - r * 0.1f, p)
        }
        // Starfish
        repeat(9) {
            val cx = (rng.nextDouble() * w).toFloat()
            val cy = (rng.nextDouble() * h).toFloat()
            val r = (h * (0.04 + rng.nextDouble() * 0.04)).toFloat()
            val path = Path()
            for (k in 0 until 10) {
                val a = k * PI / 5 + rng.nextDouble() * 0.1
                val rr = if (k % 2 == 0) r else r * 0.42f
                val x = cx + rr * cos(a).toFloat()
                val y = cy + rr * sin(a).toFloat()
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            p.color = Color.rgb(240, 120 + rng.nextInt(80), 90 + rng.nextInt(40))
            c.drawPath(path, p)
        }
    }

    private fun gardenTiles(c: Canvas, w: Float, h: Float) {
        val rng = SplitMix64(23)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.rgb(240, 232, 216))
        val cols = 12
        val rows = 9
        val tw = w / cols
        val th = h / rows
        val palette = intArrayOf(
            Color.rgb(222, 120, 96), Color.rgb(240, 186, 98), Color.rgb(120, 168, 132), Color.rgb(84, 128, 168),
            Color.rgb(190, 120, 170), Color.rgb(108, 96, 160), Color.rgb(232, 150, 140), Color.rgb(70, 140, 130),
        )
        for (r in 0 until rows) {
            for (col in 0 until cols) {
                val x = col * tw
                val y = r * th
                p.color = palette[(r * 3 + col * 5 + rng.nextInt(3)) % palette.size]
                p.alpha = 60
                c.drawRect(x, y, x + tw, y + th, p)
                p.alpha = 255
                val cx = x + tw / 2
                val cy = y + th / 2
                val petals = 5 + rng.nextInt(4)
                val color = palette[rng.nextInt(palette.size)]
                val rr = minOf(tw, th) * 0.36f
                for (k in 0 until petals) {
                    val a = k * 2 * PI / petals
                    p.color = color
                    c.drawCircle(cx + (rr * 0.55f * cos(a)).toFloat(), cy + (rr * 0.55f * sin(a)).toFloat(), rr * 0.42f, p)
                }
                p.color = palette[(rng.nextInt(palette.size))]
                c.drawCircle(cx, cy, rr * 0.3f, p)
                p.color = Color.argb(200, 255, 248, 236)
                c.drawCircle(cx, cy, rr * 0.12f, p)
            }
        }
        // Grout lines
        p.color = Color.argb(90, 120, 100, 80)
        p.strokeWidth = 3f
        for (col in 0..cols) c.drawLine(col * tw, 0f, col * tw, h, p)
        for (r in 0..rows) c.drawLine(0f, r * th, w, r * th, p)
    }
}
