package com.example.puttogether.render

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.model.Outline
import com.example.puttogether.core.model.PuzzleCut
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Core outline (puzzle units) → android Path in the same units. */
fun Outline.toPath(): Path {
    val path = Path()
    path.moveTo(start.x.toFloat(), start.y.toFloat())
    for (s in segments) {
        path.cubicTo(
            s.c1.x.toFloat(), s.c1.y.toFloat(),
            s.c2.x.toFloat(), s.c2.y.toFloat(),
            s.end.x.toFloat(), s.end.y.toFloat(),
        )
    }
    path.close()
    return path
}

/** How much memory sprites may use on this phone. */
object MemoryBudget {
    fun bytes(context: Context): Long {
        val am = context.getSystemService(ActivityManager::class.java)
        val classMb = am?.memoryClass ?: 192
        val mb = min(AppConfig.Sprites.BUDGET_MAX_MB.toFloat(), classMb * AppConfig.Sprites.BUDGET_FRACTION)
        return (mb * 1024 * 1024).toLong()
    }

    /** Largest puzzle this phone can render at the minimum sprite resolution. */
    fun maxPieces(context: Context): Int {
        val perPiece = 2.2 * AppConfig.Sprites.MIN_PX_PER_UNIT * AppConfig.Sprites.MIN_PX_PER_UNIT * 5
        return (bytes(context) / perPiece).toInt().coerceIn(48, AppConfig.Pieces.MAX_SOLO)
    }
}

/**
 * Every piece pre-rendered once: the photo cut to the outline, with a soft
 * cardboard bevel, packed into a few atlas pages, plus matching blurred
 * shadow masks. Drawing a frame is then just bitmap blits, which the GPU
 * batches well even for 1000 pieces.
 *
 * Sprites are laid out in puzzle units, so the board draws them with the
 * same transform as the outlines.
 */
class PieceSprites private constructor(
    /** Sprite resolution, px per puzzle unit. */
    val pxPerUnit: Float,
    private val pages: List<Bitmap>,
    private val shadows: List<Bitmap>,
    private val shadowOffsets: List<IntArray>,
    private val pageOf: IntArray,
    private val src: Array<Rect>,
    /** Where each sprite goes, in puzzle units (solved layout). */
    private val dst: Array<RectF>,
    /** Outline paths in puzzle units, for highlights and hit feedback. */
    val paths: List<Path>,
) {
    private val shadowSrc = Rect()

    fun draw(canvas: Canvas, piece: Int, paint: Paint) {
        canvas.drawBitmap(pages[pageOf[piece]], src[piece], dst[piece], paint)
    }

    /** Shadow mask for a piece; tint it with [paint]'s colour and alpha. */
    fun drawShadow(canvas: Canvas, piece: Int, paint: Paint) {
        val p = pageOf[piece]
        val off = shadowOffsets[p]
        val s = src[piece]
        shadowSrc.set(s.left - off[0], s.top - off[1], s.right - off[0], s.bottom - off[1])
        canvas.drawBitmap(shadows[p], shadowSrc, dst[piece], paint)
    }

    /** Sprite bounds in puzzle units, for tray tiles. */
    fun bounds(piece: Int): RectF = dst[piece]

    fun recycle() {
        pages.forEach { it.recycle() }
        shadows.forEach { it.recycle() }
    }

    companion object {

        /**
         * Renders sprites for [cut] from [image] (the puzzle's photo, any size).
         * Heavy: call off the main thread. [onProgress] gets 0..1.
         */
        suspend fun build(
            cut: PuzzleCut,
            image: Bitmap,
            budgetBytes: Long,
            onProgress: (Float) -> Unit = {},
        ): PieceSprites {
            val n = cut.pieceCount
            val avgArea = cut.pieces.sumOf { it.bounds.width * it.bounds.height } / n
            // 4 bytes per sprite pixel + 1 per shadow pixel, plus padding slack.
            val budgetPpu = sqrt(budgetBytes / (n * avgArea * 5.0 * 1.25)).toFloat()
            val sourcePpu = image.width / cut.width.toFloat()
            val ppu = min(min(budgetPpu, sourcePpu), AppConfig.Sprites.MAX_PX_PER_UNIT.toFloat())
                .coerceAtLeast(AppConfig.Sprites.MIN_PX_PER_UNIT.toFloat())

            val blurPx = max(1f, AppConfig.Sprites.SHADOW_BLUR * ppu)
            val pad = ceil(blurPx).toInt() + 2
            val pageSize = AppConfig.Sprites.ATLAS_PAGE

            // Shelf-pack every sprite.
            val src = Array(n) { Rect() }
            val pageOf = IntArray(n)
            val pageHeights = ArrayList<Int>()
            var page = 0
            var x = 0
            var y = 0
            var shelf = 0
            val order = (0 until n).sortedByDescending { cut[it].bounds.height }
            for (id in order) {
                val b = cut[id].bounds
                val w = ceil(b.width * ppu).toInt() + 2 * pad
                val h = ceil(b.height * ppu).toInt() + 2 * pad
                if (x + w > pageSize) { x = 0; y += shelf; shelf = 0 }
                if (y + h > pageSize) {
                    pageHeights += y
                    page++; x = 0; y = 0; shelf = 0
                }
                src[id].set(x, y, x + w, y + h)
                pageOf[id] = page
                x += w
                shelf = max(shelf, h)
            }
            pageHeights += y + shelf

            val dst = Array(n) { id ->
                val b = cut[id].bounds
                val padU = pad / ppu
                val r = src[id]
                RectF(
                    (b.left - padU).toFloat(),
                    (b.top - padU).toFloat(),
                    (b.left - padU + r.width() / ppu).toFloat(),
                    (b.top - padU + r.height() / ppu).toFloat(),
                )
            }

            val pages = pageHeights.map { h -> Bitmap.createBitmap(pageSize, max(1, h), Bitmap.Config.ARGB_8888) }
            val canvases = pages.map { Canvas(it) }
            val paths = cut.pieces.map { it.outline.toPath() }

            val unitsPerSourcePx = cut.width.toFloat() / image.width
            val shaderMatrix = Matrix().apply { setScale(unitsPerSourcePx, unitsPerSourcePx) }
            val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(shaderMatrix) }
            }
            val bevel = AppConfig.Sprites.BEVEL
            val atop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = bevel * 2
                color = Color.argb(AppConfig.Sprites.BEVEL_LIGHT_ALPHA, 255, 255, 255)
                xfermode = atop
                // The canvas is scaled to puzzle units and blur radii follow it.
                maskFilter = BlurMaskFilter(max(0.002f, bevel * 0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            val shade = Paint(light).apply {
                color = Color.argb(AppConfig.Sprites.BEVEL_SHADE_ALPHA, 0, 0, 0)
                xfermode = atop
                maskFilter = BlurMaskFilter(max(0.002f, bevel * 0.8f), BlurMaskFilter.Blur.NORMAL)
            }
            val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AppConfig.Sprites.OUTLINE * 2
                color = Color.argb(AppConfig.Sprites.OUTLINE_ALPHA, 0, 0, 0)
                xfermode = atop
            }

            for ((done, id) in (0 until n).withIndex()) {
                coroutineContext.ensureActive()
                val c = canvases[pageOf[id]]
                val r = src[id]
                val d = dst[id]
                c.save()
                c.clipRect(r)
                // Map puzzle units into this sprite's slot.
                c.translate(r.left.toFloat(), r.top.toFloat())
                c.scale(ppu, ppu)
                c.translate(-d.left, -d.top)
                val path = paths[id]
                c.drawPath(path, fill)
                c.save(); c.translate(bevel, bevel); c.drawPath(path, light); c.restore()
                c.save(); c.translate(-bevel, -bevel); c.drawPath(path, shade); c.restore()
                c.drawPath(path, hairline)
                c.restore()
                if (done % 16 == 0) onProgress(0.85f * done / n)
            }

            // Blurred alpha masks of each page, for drop shadows.
            val blur = Paint().apply { maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL) }
            val shadowOffsets = ArrayList<IntArray>()
            val shadows = pages.mapIndexed { i, p ->
                coroutineContext.ensureActive()
                val off = IntArray(2)
                val s = p.extractAlpha(blur, off)
                shadowOffsets += off
                onProgress(0.85f + 0.15f * (i + 1) / pages.size)
                s
            }
            pages.forEach { it.prepareToDraw() }
            return PieceSprites(ppu, pages, shadows, shadowOffsets, pageOf, src, dst, paths)
        }
    }
}
