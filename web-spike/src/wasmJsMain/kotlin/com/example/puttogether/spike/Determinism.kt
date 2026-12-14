package com.example.puttogether.spike

import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec

/**
 * The frozen-output checks from :core's tests, run again inside whatever
 * browser opened the page. Node (V8) already passes them in the build; this
 * covers Safari's JavaScriptCore and Firefox's SpiderMonkey too. The golden
 * values are what the shipped Android app computes.
 */
object Determinism {

    data class Result(val cutsMatch: Int, val cutsTotal: Int, val scatterMatches: Boolean) {
        val ok: Boolean get() = cutsMatch == cutsTotal && scatterMatches
    }

    fun check(): Result {
        val generators = CutGenerators.default()
        val styles = listOf(CutStyle.CLASSIC to GOLDEN_CLASSIC, CutStyle.GENTLE to GOLDEN_GENTLE, CutStyle.SQUARE to GOLDEN_SQUARE)
        val matching = styles.count { (style, golden) ->
            val spec = PuzzleSpec(
                imageHash = "test", aspect = 4.0 / 3, rows = 6, cols = 8,
                cut = CutSpec(style = style, seed = 20261214, variation = 0.6), layoutSeed = 1,
            )
            geometryHash(generators.generate(spec)) == golden
        }
        val scatterSpec = PuzzleSpec(
            imageHash = "test", aspect = 4.0 / 3, rows = 20, cols = 25,
            cut = CutSpec(seed = 20261214, variation = 0.6), rotation = true, layoutSeed = 77,
        )
        val board = ScatterLayout.initialBoard(generators.generate(scatterSpec), scatterSpec)
        var h = 1125899906842597L
        for (g in board.groups()) {
            val t = board.transform(g)
            h = 31 * h + t.x.toRawBits()
            h = 31 * h + t.y.toRawBits()
            h = 31 * h + t.rot
            h = 31 * h + board.z(g)
        }
        return Result(matching, styles.size, h == GOLDEN_SCATTER)
    }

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

    // Same constants as CutGeneratorTest and BoardTest in :core.
    private const val GOLDEN_CLASSIC = 8366521261181868242L
    private const val GOLDEN_GENTLE = 3482764974204172510L
    private const val GOLDEN_SQUARE = 7002467758121345673L
    private const val GOLDEN_SCATTER = -5304232292209154069L
}
