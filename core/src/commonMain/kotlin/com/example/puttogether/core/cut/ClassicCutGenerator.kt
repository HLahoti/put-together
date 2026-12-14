package com.example.puttogether.core.cut

import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.core.model.CutTuning
import com.example.puttogether.core.model.Cubic
import com.example.puttogether.core.model.Point
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.rng.SplitMix64
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Knobbed pieces (CLASSIC and GENTLE).
 *
 * 1. Lattice: interior corners wander by up to `warp` of a cell, border corners
 *    slide only along the border, so rows and columns meander and pieces differ
 *    in outline, not just in their tabs.
 * 2. Each interior edge gets one tab built from six cubic segments
 *    (shoulder → neck → head → neck → shoulder), with its own random side,
 *    position, size, neck and head widths, height and lean.
 * 3. Guards keep tabs inside the middle of their edge and scaled to the cell,
 *    so tabs on neighbouring edges never collide (see the self-intersection test).
 *
 * Every edge and corner draws from its own seeded stream, so output doesn't
 * depend on generation order. Output for version 1 must never change; make a
 * version 2 instead.
 */
class ClassicCutGenerator : CutGenerator {

    override val styles: Set<CutStyle> = setOf(CutStyle.CLASSIC, CutStyle.GENTLE)
    override val versions: Set<Int> = setOf(1)

    override fun generate(rows: Int, cols: Int, width: Double, height: Double, cut: CutSpec): PuzzleCut {
        require(rows >= 2 && cols >= 2) { "need at least 2×2 pieces" }
        val params = CutParams.of(cut)
        val shape = if (cut.style == CutStyle.GENTLE) TabShape.GENTLE else TabShape.CLASSIC
        val cw = width / cols
        val ch = height / rows
        val points = Array(rows + 1) { i ->
            Array(cols + 1) { j ->
                val base = LatticeCut.gridPoint(i, j, rows, cols, width, height)
                val rng = SplitMix64(SplitMix64.seedOf(cut.seed, SALT_POINT, i.toLong(), j.toLong()))
                val dx = params.warp * cw * rng.nextSigned()
                val dy = params.warp * ch * rng.nextSigned()
                Point(
                    if (j == 0 || j == cols) base.x else base.x + dx,
                    if (i == 0 || i == rows) base.y else base.y + dy,
                )
            }
        }
        // Wandering corners make some cells smaller; size tabs for the smallest.
        val ref = min(cw, ch) * (1 - params.warp)
        return LatticeCut.assemble(
            rows, cols, width, height, points,
            horizontal = { i, j, p, q ->
                tab(p, q, ref, params, shape, SplitMix64(SplitMix64.seedOf(cut.seed, SALT_H, i.toLong(), j.toLong())))
            },
            vertical = { i, j, p, q ->
                tab(p, q, ref, params, shape, SplitMix64(SplitMix64.seedOf(cut.seed, SALT_V, i.toLong(), j.toLong())))
            },
        )
    }

    /**
     * One tabbed edge from [p] to [q], in edge-local coordinates (u along the
     * edge, v across it, towards the side the tab sticks out) mapped to the plane.
     * The random draws always happen in the same order, even when jitter is 0.
     */
    private fun tab(p: Point, q: Point, ref: Double, params: CutParams, shape: TabShape, rng: SplitMix64): List<Cubic> {
        val dx = q.x - p.x
        val dy = q.y - p.y
        val len = sqrt(dx * dx + dy * dy)
        val ax = dx / len
        val ay = dy / len
        val side = if (rng.nextBoolean()) 1.0 else -1.0
        val nx = -ay * side
        val ny = ax * side

        val j = params.jitter
        val s = min(params.tabSize * ref * (1 + 0.15 * j * rng.nextSigned()), len * 0.19)
        val c = len * (0.5 + 0.06 * j * rng.nextSigned())
        val neckL = s * (shape.neck + 0.08 * j * rng.nextSigned())
        val neckR = s * (shape.neck + 0.08 * j * rng.nextSigned())
        val headL = s * (shape.head + 0.12 * j * rng.nextSigned())
        val headR = s * (shape.head + 0.12 * j * rng.nextSigned())
        val top = s * (shape.height + 0.18 * j * rng.nextSigned())
        val lean = s * 0.22 * j * rng.nextSigned()
        val wobbleL = s * 0.12 * j * rng.nextSigned()
        val wobbleR = s * 0.12 * j * rng.nextSigned()

        val neckY = top * 0.2
        val headY = top * 0.6
        val k1 = c - neckL
        val k2 = c - headL + lean
        val k3 = c + lean
        val k4 = c + headR + lean
        val k5 = c + neckR
        val rise = (headY - neckY) * 0.5
        val cap = KAPPA * (top - headY)

        fun at(u: Double, v: Double) = Point(p.x + ax * u + nx * v, p.y + ay * u + ny * v)

        return listOf(
            Cubic(at(0.6 * k1, wobbleL), at(k1, neckY * 0.15), at(k1, neckY)),
            Cubic(at(k1, neckY + rise), at(k2, headY - rise), at(k2, headY)),
            Cubic(at(k2, headY + cap), at(k3 - KAPPA * (k3 - k2), top), at(k3, top)),
            Cubic(at(k3 + KAPPA * (k4 - k3), top), at(k4, headY + cap), at(k4, headY)),
            Cubic(at(k4, headY - rise), at(k5, neckY + rise), at(k5, neckY)),
            Cubic(at(k5, neckY * 0.15), at(len - 0.6 * (len - k5), wobbleR), q),
        )
    }

    /** Proportions of a tab, in units of its size `s`. */
    private data class TabShape(val neck: Double, val head: Double, val height: Double) {
        companion object {
            val CLASSIC = TabShape(neck = 0.45, head = 0.85, height = 1.75)
            val GENTLE = TabShape(neck = 0.62, head = 0.82, height = 1.40)
        }
    }

    private companion object {
        /** Control-point factor for a quarter ellipse made of one cubic. */
        const val KAPPA = 0.5523
        const val SALT_POINT = 0x11L
        const val SALT_H = 0x22L
        const val SALT_V = 0x33L
    }
}

/** Plain grid with straight edges (SQUARE). */
class SquareCutGenerator : CutGenerator {

    override val styles: Set<CutStyle> = setOf(CutStyle.SQUARE)
    override val versions: Set<Int> = setOf(1)

    override fun generate(rows: Int, cols: Int, width: Double, height: Double, cut: CutSpec): PuzzleCut {
        require(rows >= 2 && cols >= 2) { "need at least 2×2 pieces" }
        val points = Array(rows + 1) { i -> Array(cols + 1) { j -> LatticeCut.gridPoint(i, j, rows, cols, width, height) } }
        val straight = LatticeCut.EdgeBuilder { _, _, p, q -> listOf(LatticeCut.straight(p, q)) }
        return LatticeCut.assemble(rows, cols, width, height, points, straight, straight)
    }
}

/** Shape knobs, from the spec's tuning or derived from its variation. */
internal data class CutParams(val warp: Double, val jitter: Double, val tabSize: Double) {
    companion object {
        const val MAX_WARP = 0.15
        const val MIN_TAB = 0.10
        const val MAX_TAB = 0.20

        fun of(cut: CutSpec): CutParams {
            cut.tuning?.let {
                return CutParams(
                    warp = it.warp.coerceIn(0.0, MAX_WARP),
                    jitter = it.jitter.coerceIn(0.0, 1.0),
                    tabSize = it.tabSize.coerceIn(MIN_TAB, MAX_TAB),
                )
            }
            val v = cut.variation.coerceIn(0.0, 1.0)
            val base = if (cut.style == CutStyle.GENTLE) 0.145 else 0.16
            return CutParams(warp = v * MAX_WARP, jitter = v, tabSize = base)
        }

    }
}

/** The shape knobs this spec actually uses, e.g. to seed the "More" sliders. */
fun CutSpec.resolvedTuning(): CutTuning = CutParams.of(this).let { CutTuning(it.warp, it.jitter, it.tabSize) }

/** Allowed ranges for [CutTuning] fields. */
object CutLimits {
    const val MAX_WARP = CutParams.MAX_WARP
    const val MIN_TAB = CutParams.MIN_TAB
    const val MAX_TAB = CutParams.MAX_TAB
}
