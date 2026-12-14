package com.example.puttogether.spike

import com.example.puttogether.core.model.Outline
import com.example.puttogether.core.model.PuzzleCut
import kotlinx.coroutines.delay
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Path
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Core outline (puzzle units) → Skia path in the same units. */
fun Outline.toSkiaPath(): Path {
    val b = PathBuilder()
    b.moveTo(start.x.toFloat(), start.y.toFloat())
    for (s in segments) {
        b.cubicTo(
            s.c1.x.toFloat(), s.c1.y.toFloat(),
            s.c2.x.toFloat(), s.c2.y.toFloat(),
            s.end.x.toFloat(), s.end.y.toFloat(),
        )
    }
    b.closePath()
    return b.detach()
}

/**
 * The web counterpart of the app's PieceSprites, almost line for line: every
 * piece pre-rendered once (photo clipped to the outline, cardboard bevel,
 * hairline), shelf-packed into 2048² atlas pages, plus blurred shadow pages.
 * A frame is then only image blits. Skia's API mirrors android.graphics, so in
 * the real app this would be the Skia implementation of a shared PieceRenderer.
 */
class SpriteAtlas private constructor(
    val pxPerUnit: Float,
    val pageCount: Int,
    val bytes: Long,
    private val pages: List<Image>,
    private val shadows: List<Image>,
    private val pageOf: IntArray,
    private val src: Array<Rect>,
    /** Where each sprite goes, in puzzle units (solved layout). */
    private val dst: Array<Rect>,
) {
    /** Draws [piece] with its group translated by (dx, dy) units. No rotation in this test. */
    fun draw(canvas: Canvas, piece: Int, dx: Float, dy: Float, paint: Paint?) {
        canvas.drawImageRect(pages[pageOf[piece]], src[piece], dst[piece].offset(dx, dy), paint)
    }

    /** Shadow under [piece]; [paint]'s alpha sets its strength. */
    fun drawShadow(canvas: Canvas, piece: Int, dx: Float, dy: Float, paint: Paint) {
        canvas.drawImageRect(shadows[pageOf[piece]], src[piece], dst[piece].offset(dx, dy), paint)
    }

    companion object {
        private const val MAX_PX_PER_UNIT = 256f
        private const val MIN_PX_PER_UNIT = 40f
        private const val ATLAS_PAGE = 2048
        private const val BEVEL = 0.022f
        private const val BEVEL_LIGHT_ALPHA = 95
        private const val BEVEL_SHADE_ALPHA = 110
        private const val OUTLINE = 0.008f
        private const val OUTLINE_ALPHA = 70
        private const val SHADOW_BLUR = 0.05f

        /**
         * Renders sprites for [cut] from [image]. Browsers run this on the one
         * main thread, so it pauses every few pieces to let progress paint.
         */
        suspend fun build(cut: PuzzleCut, image: Image, budgetBytes: Long, onProgress: (Float) -> Unit): SpriteAtlas {
            val n = cut.pieceCount
            val avgArea = cut.pieces.sumOf { it.bounds.width * it.bounds.height } / n
            val budgetPpu = sqrt(budgetBytes / (n * avgArea * 8.0 * 1.25)).toFloat()
            val sourcePpu = image.width / cut.width.toFloat()
            val ppu = min(min(budgetPpu, sourcePpu), MAX_PX_PER_UNIT).coerceAtLeast(MIN_PX_PER_UNIT)

            val blurPx = max(1f, SHADOW_BLUR * ppu)
            val pad = ceil(blurPx * 2).toInt() + 2

            // Shelf-pack every sprite, tallest first.
            val src = arrayOfNulls<Rect>(n)
            val pageOf = IntArray(n)
            val pageHeights = ArrayList<Int>()
            var page = 0
            var x = 0
            var y = 0
            var shelf = 0
            for (id in (0 until n).sortedByDescending { cut[it].bounds.height }) {
                val b = cut[id].bounds
                val w = ceil(b.width * ppu).toInt() + 2 * pad
                val h = ceil(b.height * ppu).toInt() + 2 * pad
                if (x + w > ATLAS_PAGE) { x = 0; y += shelf; shelf = 0 }
                if (y + h > ATLAS_PAGE) {
                    pageHeights += y
                    page++; x = 0; y = 0; shelf = 0
                }
                src[id] = Rect.makeXYWH(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat())
                pageOf[id] = page
                x += w
                shelf = max(shelf, h)
            }
            pageHeights += y + shelf
            val srcRects = Array(n) { src[it]!! }

            val padU = pad / ppu
            val dst = Array(n) { id ->
                val b = cut[id].bounds
                val r = srcRects[id]
                val l = (b.left - padU).toFloat()
                val t = (b.top - padU).toFloat()
                Rect.makeLTRB(l, t, l + r.width / ppu, t + r.height / ppu)
            }

            val surfaces = pageHeights.map { h -> Surface.makeRasterN32Premul(ATLAS_PAGE, max(1, h)) }
            val unitsPerSourcePx = cut.width.toFloat() / image.width
            val fill = Paint().apply {
                isAntiAlias = true
                shader = image.makeShader(
                    FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR,
                    Matrix33.makeScale(unitsPerSourcePx, unitsPerSourcePx),
                )
            }
            val bevelBlur = MaskFilter.makeBlur(FilterBlurMode.NORMAL, max(0.002f, BEVEL * 0.8f) * 0.58f, true)
            val light = Paint().apply {
                isAntiAlias = true
                mode = PaintMode.STROKE
                strokeWidth = BEVEL * 2
                color = Color.makeARGB(BEVEL_LIGHT_ALPHA, 255, 255, 255)
                blendMode = BlendMode.SRC_ATOP
                maskFilter = bevelBlur
            }
            val shade = Paint().apply {
                isAntiAlias = true
                mode = PaintMode.STROKE
                strokeWidth = BEVEL * 2
                color = Color.makeARGB(BEVEL_SHADE_ALPHA, 0, 0, 0)
                blendMode = BlendMode.SRC_ATOP
                maskFilter = bevelBlur
            }
            val hairline = Paint().apply {
                isAntiAlias = true
                mode = PaintMode.STROKE
                strokeWidth = OUTLINE * 2
                color = Color.makeARGB(OUTLINE_ALPHA, 0, 0, 0)
                blendMode = BlendMode.SRC_ATOP
            }

            for (id in 0 until n) {
                val c = surfaces[pageOf[id]].canvas
                val r = srcRects[id]
                val d = dst[id]
                c.save()
                c.clipRect(r)
                c.translate(r.left, r.top)
                c.scale(ppu, ppu)
                c.translate(-d.left, -d.top)
                val path = cut[id].outline.toSkiaPath()
                c.drawPath(path, fill)
                c.save(); c.translate(BEVEL, BEVEL); c.drawPath(path, light); c.restore()
                c.save(); c.translate(-BEVEL, -BEVEL); c.drawPath(path, shade); c.restore()
                c.drawPath(path, hairline)
                c.restore()
                if (id % 24 == 0) {
                    onProgress(0.9f * id / n)
                    delay(1)
                }
            }
            val pages = surfaces.map { it.makeImageSnapshot() }

            // Blurred black silhouettes of each page, for drop shadows.
            val sigma = blurPx * 0.58f
            val silhouette = Paint().apply {
                imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.DECAL, null, null)
                colorFilter = ColorFilter.makeBlend(Color.BLACK, BlendMode.SRC_IN)
            }
            val shadows = pages.mapIndexed { i, p ->
                val s = Surface.makeRasterN32Premul(p.width, p.height)
                s.canvas.drawImage(p, 0f, 0f, silhouette)
                onProgress(0.9f + 0.1f * (i + 1) / pages.size)
                delay(1)
                s.makeImageSnapshot()
            }
            val bytes = pages.sumOf { it.width.toLong() * it.height * 4 } * 2
            return SpriteAtlas(ppu, pages.size, bytes, pages, shadows, pageOf, srcRects, dst)
        }
    }
}
