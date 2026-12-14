package com.example.puttogether.spike

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.board.SnapEngine
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import com.example.puttogether.core.model.Transform
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.TimeSource

/**
 * One puzzle on the table: the same :core board, snapping and layout the
 * Android app uses, a camera, and drag handling. Draws with Skia directly.
 */
class SpikeBoard(
    val spec: PuzzleSpec,
    val cut: PuzzleCut,
    private val atlas: SpriteAtlas,
    private val density: Float,
) {
    private val state: BoardState = ScatterLayout.initialBoard(cut, spec)
    private val snap = SnapEngine(cut)
    private val table = ScatterLayout.table(cut)

    /** Bumped on every change; the canvas reads it to know when to redraw. */
    var frame by mutableLongStateOf(0L)
        private set

    val groupsLeft: Int get() = state.groupCount
    var snaps = 0
        private set
    var drags = 0
        private set

    /** Every press on the board, piece or not, and where the last one landed (px). */
    var presses = 0
        private set
    var lastPress: Offset? = null
        private set

    fun notePress(at: Offset) {
        presses++
        lastPress = at
    }

    /** Screen position (px) of the topmost loose piece's centre, for scripted touch tests. */
    fun loosePieceOnScreen(): Offset? {
        ensureOrder()
        val g = order.lastOrNull { !state.isLocked(it) } ?: return null
        val p = state.members(g).first()
        val c = state.transform(g).apply(cut[p].center)
        return Offset(c.x.toFloat() * zoom + ox, c.y.toFloat() * zoom + oy)
    }

    // Camera: screen px = world units × zoom + offset.
    private var zoom = 1f
    private var ox = 0f
    private var oy = 0f
    private var viewW = 1f
    private var viewH = 1f
    private var fitted = false

    private class Drag(val piece: Int, val group: Int, val grab: Offset, var t: Transform)
    private var drag: Drag? = null

    private var order = IntArray(0)
    private var orderClock = -1L

    val meter = FrameMeter()

    fun setViewport(w: Float, h: Float) {
        if (w == viewW && h == viewH && fitted) return
        viewW = w; viewH = h
        if (!fitted) { fit(); fitted = true }
    }

    fun fit() {
        val margin = 16f * density
        zoom = min((viewW - 2 * margin) / table.width.toFloat(), (viewH - 2 * margin) / table.height.toFloat())
        ox = viewW / 2 - table.centerX.toFloat() * zoom
        oy = viewH / 2 - table.centerY.toFloat() * zoom
        frame++
    }

    fun pan(d: Offset) {
        ox += d.x; oy += d.y
        frame++
    }

    fun zoomAt(factor: Float, focus: Offset) {
        val fitZoom = min(viewW / table.width.toFloat(), viewH / table.height.toFloat())
        val z = (zoom * factor).coerceIn(fitZoom * 0.5f, fitZoom * 12f)
        val k = z / zoom
        ox = focus.x - (focus.x - ox) * k
        oy = focus.y - (focus.y - oy) * k
        zoom = z
        frame++
    }

    private fun world(p: Offset) = Offset((p.x - ox) / zoom, (p.y - oy) / zoom)

    /** The topmost loose piece under a screen point, or -1. */
    fun pieceAt(screen: Offset): Int {
        ensureOrder()
        val w = world(screen)
        for (i in order.indices.reversed()) {
            val g = order[i]
            if (state.isLocked(g)) continue
            val t = state.transform(g)
            for (p in state.members(g)) {
                val local = t.invert(w.x.toDouble(), w.y.toDouble())
                if (cut[p].contains(local.x, local.y)) return p
            }
        }
        return -1
    }

    fun startDrag(piece: Int, pointer: Offset) {
        val g = state.groupOf(piece)
        drag = Drag(piece, g, world(pointer), state.transform(g))
        drags++
        frame++
    }

    fun moveDrag(pointer: Offset) {
        val d = drag ?: return
        val w = world(pointer)
        val start = state.transform(d.group)
        d.t = start.moved((w.x - d.grab.x).toDouble(), (w.y - d.grab.y).toDouble())
        frame++
    }

    fun endDrag() {
        val d = drag ?: return
        drag = null
        val tolerance = (18f * density / zoom).toDouble()
        val op = snap.drop(state, d.piece, d.t, tolerance, spec.frame)
        if (state.apply(op) && (op.with.isNotEmpty() || op.lock)) snaps++
        frame++
    }

    /** Benchmark step: the camera drifts and one group circles, so every frame redraws everything. */
    fun benchStep(seconds: Double) {
        val piece = 0
        if (drag == null) startDrag(piece, Offset(viewW / 2, viewH / 2))
        val d = drag ?: return
        val r = cut.width * 0.25
        d.t = Transform(cut.width / 2 + r * cos(seconds * 2), cut.height / 2 + r * sin(seconds * 2), 0)
        ox += (sin(seconds * 1.3) * 0.6 * density).toFloat()
        frame++
    }

    fun endBench() {
        drag = null
        drags = 0
        fit()
    }

    private fun ensureOrder() {
        if (orderClock == state.clock) return
        order = state.groups().sortedBy { state.z(it) }.toIntArray()
        orderClock = state.clock
    }

    private val tablePaint = Paint().apply { color = Color.makeRGB(46, 50, 54) }
    private val framePaint = Paint().apply {
        isAntiAlias = true
        mode = PaintMode.STROKE
        color = Color.makeARGB(90, 255, 255, 255)
    }
    private val frameFill = Paint().apply { color = Color.makeARGB(18, 255, 255, 255) }
    private val spritePaint = Paint().apply { isAntiAlias = true }
    private val shadowPaint = Paint().apply { color = Color.makeARGB(110, 0, 0, 0) }
    private val liftShadowPaint = Paint().apply { color = Color.makeARGB(150, 0, 0, 0) }

    fun draw(canvas: Canvas) {
        val began = TimeSource.Monotonic.markNow()
        ensureOrder()
        canvas.drawPaint(tablePaint)
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(zoom, zoom)

        val frameRect = Rect.makeXYWH(0f, 0f, cut.width.toFloat(), cut.height.toFloat())
        canvas.drawRect(frameRect, frameFill)
        framePaint.strokeWidth = 1.5f * density / zoom
        canvas.drawRect(frameRect, framePaint)

        val held = drag
        val shadowOffset = 0.04f
        for (g in order) {
            if (held != null && g == held.group) continue
            val t = state.transform(g)
            val x = t.x.toFloat()
            val y = t.y.toFloat()
            val members = state.members(g)
            if (!state.isLocked(g)) {
                for (p in members) atlas.drawShadow(canvas, p, x + shadowOffset, y + shadowOffset, shadowPaint)
            }
            for (p in members) atlas.draw(canvas, p, x, y, spritePaint)
        }
        if (held != null) {
            val x = held.t.x.toFloat()
            val y = held.t.y.toFloat()
            val members = state.members(held.group)
            for (p in members) atlas.drawShadow(canvas, p, x + shadowOffset * 3, y + shadowOffset * 3, liftShadowPaint)
            for (p in members) atlas.draw(canvas, p, x, y, spritePaint)
        }
        canvas.restore()
        meter.frameDrawn(began.elapsedNow().inWholeMicroseconds / 1000.0)
    }
}

/** Frame cadence over the last second, measured where frames are actually drawn. */
class FrameMeter {
    private val mark = TimeSource.Monotonic.markNow()
    private val times = DoubleArray(4096)
    private val drawMs = DoubleArray(4096)
    private var count = 0

    fun now(): Double = mark.elapsedNow().inWholeMicroseconds / 1000.0

    fun frameDrawn(cpuMs: Double) {
        times[count % times.size] = now()
        drawMs[count % drawMs.size] = cpuMs
        count++
    }

    data class Stats(val fps: Int, val worstGapMs: Double, val avgDrawMs: Double)

    /** Frames in the last second; null when the board has been still. */
    fun lastSecond(): Stats? {
        val now = now()
        var n = 0
        var worst = 0.0
        var draw = 0.0
        var prev = -1.0
        val total = min(count, times.size)
        for (k in total downTo 1) {
            val i = (count - k) % times.size
            val t = times[i]
            if (now - t > 1000.0) continue
            if (prev >= 0) worst = max(worst, t - prev)
            prev = t
            draw += drawMs[i]
            n++
        }
        if (n < 2 || now - prev > 250) return null
        return Stats(n, worst, draw / n)
    }

    /** Every gap between frames since [fromCount], for the benchmark summary. */
    fun gapsSince(fromCount: Int): List<Double> {
        val total = count - fromCount
        if (total < 2) return emptyList()
        val n = min(total, times.size)
        val list = ArrayList<Double>(n)
        for (k in n downTo 2) {
            val a = times[(count - k) % times.size]
            val b = times[(count - k + 1) % times.size]
            list += b - a
        }
        return list
    }

    val frames: Int get() = count
}
