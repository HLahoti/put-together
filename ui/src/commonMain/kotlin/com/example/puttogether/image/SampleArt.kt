package com.example.puttogether.image

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RadialGradientShader
import com.example.puttogether.core.rng.SplitMix64
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generated sample pictures, so a first-time player can try a puzzle before
 * choosing a photo. Each has enough distinct regions to be solvable. Drawn
 * with Compose's canvas, so Android and the browser paint the same pictures.
 */
object SampleArt {

    data class Sample(val id: Int, val title: String)

    val samples = listOf(
        Sample(0, "Dusk hills"),
        Sample(1, "Tide pools"),
        Sample(2, "Garden tiles"),
    )

    fun render(id: Int, width: Int = 2400, height: Int = 1800): ImageBitmap {
        val bmp = ImageBitmap(width, height)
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
        val p = paint()
        p.shader = LinearGradientShader(
            Offset(0f, 0f), Offset(0f, h * 0.7f),
            listOf(Color(32, 30, 74), Color(122, 72, 132), Color(246, 156, 112), Color(253, 214, 146)),
            listOf(0f, 0.45f, 0.8f, 1f),
        )
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Stars
        repeat(220) {
            val x = (rng.nextDouble() * w).toFloat()
            val y = (rng.nextDouble() * h * 0.4).toFloat()
            p.color = Color(255, 248, 230, 80 + rng.nextInt(170))
            c.drawCircle(Offset(x, y), (1.5 + rng.nextDouble() * 3).toFloat(), p)
        }
        // Sun with a glow
        val sx = w * 0.68f
        val sy = h * 0.56f
        p.shader = RadialGradientShader(Offset(sx, sy), h * 0.35f, listOf(Color(255, 226, 160, 170), Color(255, 200, 140, 0)))
        c.drawCircle(Offset(sx, sy), h * 0.35f, p)
        p.shader = null
        p.color = Color(255, 236, 190)
        c.drawCircle(Offset(sx, sy), h * 0.085f, p)
        // Hills, back to front
        val hills = listOf(
            Triple(Color(146, 92, 140), 0.58f, 0.05f),
            Triple(Color(102, 66, 120), 0.64f, 0.07f),
            Triple(Color(66, 50, 98), 0.72f, 0.06f),
            Triple(Color(38, 34, 70), 0.82f, 0.05f),
            Triple(Color(22, 22, 44), 0.9f, 0.04f),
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
        p.color = Color(255, 214, 140, 220)
        repeat(18) {
            val x = (w * 0.08 + rng.nextDouble() * w * 0.84).toFloat()
            val y = (h * 0.93 + rng.nextDouble() * h * 0.05).toFloat()
            c.drawRect(x, y, x + w * 0.006f, y + h * 0.01f, p)
        }
    }

    private fun tidePools(c: Canvas, w: Float, h: Float) {
        val rng = SplitMix64(11)
        val p = paint()
        p.shader = LinearGradientShader(
            Offset(0f, 0f), Offset(w, h),
            listOf(Color(12, 52, 74), Color(22, 110, 128), Color(96, 182, 168)),
        )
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
            p.style = PaintingStyle.Stroke
            p.strokeWidth = h * (0.004f + band % 3 * 0.003f)
            p.color = Color(220, 245, 240, 70 + band * 8)
            c.drawPath(path, p)
        }
        p.style = PaintingStyle.Fill
        // Pebbles and pools
        repeat(90) {
            val x = (rng.nextDouble() * w).toFloat()
            val y = (rng.nextDouble() * h).toFloat()
            val r = (h * (0.01 + rng.nextDouble() * 0.05)).toFloat()
            val hue = (20 + rng.nextDouble() * 40).toFloat()
            val saturation = (0.25 + rng.nextDouble() * 0.4).toFloat()
            val value = (0.55 + rng.nextDouble() * 0.4).toFloat()
            p.color = Color.hsv(hue, saturation, value, alpha = 230 / 255f)
            c.drawOval(x - r, y - r * 0.7f, x + r, y + r * 0.7f, p)
            p.color = Color(255, 255, 255, 60)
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
            p.color = Color(240, 120 + rng.nextInt(80), 90 + rng.nextInt(40))
            c.drawPath(path, p)
        }
    }

    private fun gardenTiles(c: Canvas, w: Float, h: Float) {
        val rng = SplitMix64(23)
        val p = paint()
        p.color = Color(240, 232, 216)
        c.drawRect(0f, 0f, w, h, p)
        val cols = 12
        val rows = 9
        val tw = w / cols
        val th = h / rows
        val palette = listOf(
            Color(222, 120, 96), Color(240, 186, 98), Color(120, 168, 132), Color(84, 128, 168),
            Color(190, 120, 170), Color(108, 96, 160), Color(232, 150, 140), Color(70, 140, 130),
        )
        for (r in 0 until rows) {
            for (col in 0 until cols) {
                val x = col * tw
                val y = r * th
                p.color = palette[(r * 3 + col * 5 + rng.nextInt(3)) % palette.size].copy(alpha = 60 / 255f)
                c.drawRect(x, y, x + tw, y + th, p)
                val cx = x + tw / 2
                val cy = y + th / 2
                val petals = 5 + rng.nextInt(4)
                val color = palette[rng.nextInt(palette.size)]
                val rr = minOf(tw, th) * 0.36f
                for (k in 0 until petals) {
                    val a = k * 2 * PI / petals
                    p.color = color
                    c.drawCircle(Offset(cx + (rr * 0.55f * cos(a)).toFloat(), cy + (rr * 0.55f * sin(a)).toFloat()), rr * 0.42f, p)
                }
                p.color = palette[(rng.nextInt(palette.size))]
                c.drawCircle(Offset(cx, cy), rr * 0.3f, p)
                p.color = Color(255, 248, 236, 200)
                c.drawCircle(Offset(cx, cy), rr * 0.12f, p)
            }
        }
        // Grout lines
        p.color = Color(120, 100, 80, 90)
        p.strokeWidth = 3f
        for (col in 0..cols) c.drawLine(Offset(col * tw, 0f), Offset(col * tw, h), p)
        for (r in 0..rows) c.drawLine(Offset(0f, r * th), Offset(w, r * th), p)
    }

    private fun paint() = Paint().apply { isAntiAlias = true }
}
