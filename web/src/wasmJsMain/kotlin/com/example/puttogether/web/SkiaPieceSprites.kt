package com.example.puttogether.web

import com.example.puttogether.config.AppConfig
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

/** A core outline (puzzle units) as a Skia path in the same units. */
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
 * The browser's twin of the Android app's PieceSprites, step for step: every
 * piece pre-rendered once (the photo cut to the outline, cardboard bevel,
 * hairline), shelf-packed into atlas pages, plus blurred shadow pages. A frame
 * is then only image blits. Sprites are laid out in puzzle units, so the board
 * draws them with the same transform as the outlines.
 */
class SkiaPieceSprites private constructor(
    private val pages: List<Image>,
    private val shadows: List<Image>,
    private val pageOf: IntArray,
    private val src: Array<Rect>,
    /** Where each sprite goes, in puzzle units (solved layout). */
    private val dst: Array<Rect>,
    /** Outline paths in puzzle units, for other players' highlights. */
    val paths: List<Path>,
) {
    fun draw(canvas: Canvas, piece: Int, paint: Paint) {
        canvas.drawImageRect(pages[pageOf[piece]], src[piece], dst[piece], SamplingMode.LINEAR, paint, true)
    }

    /** Shadow for a piece; [paint]'s alpha sets its strength. */
    fun drawShadow(canvas: Canvas, piece: Int, paint: Paint) {
        canvas.drawImageRect(shadows[pageOf[piece]], src[piece], dst[piece], SamplingMode.LINEAR, paint, true)
    }

    /** Sprite bounds in puzzle units, for tray tiles. */
    fun bounds(piece: Int): Rect = dst[piece]

    companion object {

        /**
         * Renders sprites for [cut] from [image]. The browser has one thread, so
         * this pauses every few pieces (a timer, so the browser gets to paint) to let the progress ring move.
         */
        suspend fun build(cut: PuzzleCut, image: Image, budgetBytes: Long, onProgress: (Float) -> Unit): SkiaPieceSprites {
            val n = cut.pieceCount
            val avgArea = cut.pieces.sumOf { it.bounds.width * it.bounds.height } / n
            // 4 bytes per sprite pixel and 4 per shadow pixel (Skia has no alpha-only snapshot here), plus slack.
            val budgetPpu = sqrt(budgetBytes / (n * avgArea * 8.0 * 1.25)).toFloat()
            val sourcePpu = image.width / cut.width.toFloat()
            val ppu = min(min(budgetPpu, sourcePpu), AppConfig.Sprites.MAX_PX_PER_UNIT.toFloat())
                .coerceAtLeast(AppConfig.Sprites.MIN_PX_PER_UNIT.toFloat())

            val blurPx = max(1f, AppConfig.Sprites.SHADOW_BLUR * ppu)
            // Room for the blur on both sides: unlike Android's extractAlpha, the shadow shares the sprite's slot.
            val pad = ceil(blurPx * 2).toInt() + 2
            val pageSize = AppConfig.Sprites.ATLAS_PAGE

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
                if (x + w > pageSize) { x = 0; y += shelf; shelf = 0 }
                if (y + h > pageSize) {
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
            val paths = cut.pieces.map { it.outline.toSkiaPath() }

            val surfaces = pageHeights.map { h -> Surface.makeRasterN32Premul(pageSize, max(1, h)) }
            val unitsPerSourcePx = cut.width.toFloat() / image.width
            val fill = Paint().apply {
                isAntiAlias = true
                shader = image.makeShader(
                    FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR,
                    Matrix33.makeScale(unitsPerSourcePx, unitsPerSourcePx),
                )
            }
            val bevel = AppConfig.Sprites.BEVEL
            // Android's BlurMaskFilter takes a radius; Skia takes a sigma (≈ radius × 0.58).
            val bevelBlur = MaskFilter.makeBlur(FilterBlurMode.NORMAL, max(0.002f, bevel * 0.8f) * 0.58f, true)
            fun rim(alpha: Int, rgb: Int) = Paint().apply {
                isAntiAlias = true
                mode = PaintMode.STROKE
                strokeWidth = bevel * 2
                color = Color.makeARGB(alpha, rgb, rgb, rgb)
                blendMode = BlendMode.SRC_ATOP
                maskFilter = bevelBlur
            }
            val light = rim(AppConfig.Sprites.BEVEL_LIGHT_ALPHA, 255)
            val shade = rim(AppConfig.Sprites.BEVEL_SHADE_ALPHA, 0)
            val hairline = Paint().apply {
                isAntiAlias = true
                mode = PaintMode.STROKE
                strokeWidth = AppConfig.Sprites.OUTLINE * 2
                color = Color.makeARGB(AppConfig.Sprites.OUTLINE_ALPHA, 0, 0, 0)
                blendMode = BlendMode.SRC_ATOP
            }

            for (id in 0 until n) {
                val c = surfaces[pageOf[id]].canvas
                val r = srcRects[id]
                val d = dst[id]
                c.save()
                c.clipRect(r)
                // Map puzzle units into this sprite's slot.
                c.translate(r.left, r.top)
                c.scale(ppu, ppu)
                c.translate(-d.left, -d.top)
                val path = paths[id]
                c.drawPath(path, fill)
                c.save(); c.translate(bevel, bevel); c.drawPath(path, light); c.restore()
                c.save(); c.translate(-bevel, -bevel); c.drawPath(path, shade); c.restore()
                c.drawPath(path, hairline)
                c.restore()
                if (id % 16 == 0) {
                    onProgress(0.85f * id / n)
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
                onProgress(0.85f + 0.15f * (i + 1) / pages.size)
                delay(1)
                s.makeImageSnapshot()
            }
            return SkiaPieceSprites(pages, shadows, pageOf, srcRects, dst, paths)
        }
    }
}
