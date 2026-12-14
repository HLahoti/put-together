package com.example.puttogether.core.cut

import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CutGeneratorTest {

    private val generators = CutGenerators.default()

    private fun spec(style: CutStyle, seed: Long, variation: Double, rows: Int = 6, cols: Int = 8, aspect: Double = 4.0 / 3) =
        PuzzleSpec(
            imageHash = "test",
            aspect = aspect,
            rows = rows,
            cols = cols,
            cut = CutSpec(style = style, seed = seed, variation = variation),
            layoutSeed = 1,
        )

    /** Hash of every control point's exact bits: any change to generator output changes it. */
    private fun geometryHash(cut: PuzzleCut): Long {
        var h = 1125899906842597L
        fun mix(d: Double) { h = 31 * h + d.toRawBits() }
        for (p in cut.pieces) {
            mix(p.outline.start.x); mix(p.outline.start.y)
            for (s in p.outline.segments) {
                mix(s.c1.x); mix(s.c1.y); mix(s.c2.x); mix(s.c2.y); mix(s.end.x); mix(s.end.y)
            }
        }
        return h
    }

    @Test
    fun sameSpecGivesIdenticalPieces() {
        for (style in CutStyle.entries) {
            val a = generators.generate(spec(style, 42, 0.7))
            val b = generators.generate(spec(style, 42, 0.7))
            assertEquals(geometryHash(a), geometryHash(b))
        }
    }

    @Test
    fun differentSeedsGiveDifferentPieces() {
        val a = generators.generate(spec(CutStyle.CLASSIC, 1, 0.5))
        val b = generators.generate(spec(CutStyle.CLASSIC, 2, 0.5))
        assertTrue(geometryHash(a) != geometryHash(b))
    }

    /**
     * Version 1 output is frozen: saved puzzles and rooms with players on other
     * app versions depend on it. If this fails, the generator changed: restore
     * it and put the change in a new generatorVersion instead.
     */
    @Test
    fun version1OutputIsFrozen() {
        val actual = listOf(CutStyle.CLASSIC, CutStyle.GENTLE, CutStyle.SQUARE)
            .map { geometryHash(generators.generate(spec(it, 20261214, 0.6))) }
        assertEquals("actual: $actual", listOf(GOLDEN_CLASSIC, GOLDEN_GENTLE, GOLDEN_SQUARE), actual)
    }

    /** Tabs fill blanks exactly: piece areas add up to the frame with no gaps or overlaps. */
    @Test
    fun piecesTileTheFrame() {
        for (style in CutStyle.entries) {
            for (seed in 1L..5L) {
                val cut = generators.generate(spec(style, seed, 1.0))
                val total = cut.pieces.sumOf { abs(area(it.outline.flatten(24))) }
                val frame = cut.width * cut.height
                assertEquals("style $style seed $seed", frame, total, frame * 0.002)
            }
        }
    }

    /** No piece outline crosses itself, even at full variation (tabs never collide). */
    @Test
    fun outlinesNeverSelfIntersect() {
        for (style in listOf(CutStyle.CLASSIC, CutStyle.GENTLE)) {
            for (seed in 1L..40L) {
                for (aspect in listOf(1.0, 16.0 / 9, 9.0 / 16)) {
                    val cut = generators.generate(spec(style, seed * 7919, 1.0, rows = 5, cols = 5, aspect = aspect))
                    for (p in cut.pieces) {
                        assertFalse(
                            "style $style seed $seed aspect $aspect piece ${p.id} self-intersects",
                            selfIntersects(p.outline.flatten(12)),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun borderPiecesHaveStraightOuterEdges() {
        val cut = generators.generate(spec(CutStyle.CLASSIC, 9, 1.0))
        val eps = 1e-9
        for (p in cut.pieces) {
            if (p.row == 0) assertEquals(0.0, p.bounds.top, eps)
            if (p.col == 0) assertEquals(0.0, p.bounds.left, eps)
            if (p.row == cut.rows - 1) assertEquals(cut.height, p.bounds.bottom, eps)
            if (p.col == cut.cols - 1) assertEquals(cut.width, p.bounds.right, eps)
        }
    }

    @Test
    fun neighboursAreConsistent() {
        val cut = generators.generate(spec(CutStyle.CLASSIC, 3, 0.5))
        for (p in cut.pieces) {
            p.neighbors.forEachIndexed { side, q ->
                if (q >= 0) assertEquals(p.id, cut[q].neighbors[(side + 2) % 4])
            }
        }
        assertEquals(2 * (cut.rows + cut.cols) - 4, cut.edgePieces.size)
    }

    @Test
    fun gridSizerKeepsPiecesNearlySquare() {
        assertEquals(GridSizer.Grid(rows = 8, cols = 12), GridSizer.grid(96, 1.5))
        assertEquals(GridSizer.Grid(rows = 10, cols = 10), GridSizer.grid(100, 1.0))
        assertEquals(GridSizer.Grid(rows = 2, cols = 2), GridSizer.grid(1, 1.0))
        for (target in GridSizer.PRESETS) {
            for (aspect in listOf(0.5, 0.75, 1.0, 4.0 / 3, 16.0 / 9)) {
                val g = GridSizer.grid(target, aspect)
                val cellAspect = (aspect / g.cols) * g.rows
                assertTrue("$target @ $aspect → $g", cellAspect in 0.7..1.4)
                assertTrue("$target @ $aspect → $g", abs(g.pieces - target) <= target * 0.15 + 2)
            }
        }
    }

    private fun area(poly: DoubleArray): Double {
        var a = 0.0
        val n = poly.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            a += poly[2 * i] * poly[2 * j + 1] - poly[2 * j] * poly[2 * i + 1]
        }
        return a / 2
    }

    private fun selfIntersects(poly: DoubleArray): Boolean {
        val n = poly.size / 2
        for (i in 0 until n) {
            val i2 = (i + 1) % n
            for (j in i + 2 until n) {
                val j2 = (j + 1) % n
                if (j2 == i) continue
                if (segmentsCross(
                        poly[2 * i], poly[2 * i + 1], poly[2 * i2], poly[2 * i2 + 1],
                        poly[2 * j], poly[2 * j + 1], poly[2 * j2], poly[2 * j2 + 1],
                    )
                ) return true
            }
        }
        return false
    }

    private fun segmentsCross(
        ax: Double, ay: Double, bx: Double, by: Double,
        cx: Double, cy: Double, dx: Double, dy: Double,
    ): Boolean {
        fun cross(ox: Double, oy: Double, px: Double, py: Double, qx: Double, qy: Double) =
            (px - ox) * (qy - oy) - (py - oy) * (qx - ox)
        val d1 = cross(cx, cy, dx, dy, ax, ay)
        val d2 = cross(cx, cy, dx, dy, bx, by)
        val d3 = cross(ax, ay, bx, by, cx, cy)
        val d4 = cross(ax, ay, bx, by, dx, dy)
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))
    }

    private companion object {
        // Pinned from the first run of version 1. Never update these to make the test pass.
        const val GOLDEN_CLASSIC = 8366521261181868242L
        const val GOLDEN_GENTLE = 3482764974204172510L
        const val GOLDEN_SQUARE = 7002467758121345673L
    }
}
