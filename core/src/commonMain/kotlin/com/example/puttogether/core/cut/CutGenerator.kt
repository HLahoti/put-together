package com.example.puttogether.core.cut

import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec

/**
 * Turns a spec into piece shapes. Must be deterministic: the same inputs give
 * bit-identical output on every device, because players in a room each cut
 * their own copy of the puzzle from the shared spec.
 *
 * Changing an implementation's output means a new [versions] entry, keeping
 * the old one, so saved puzzles and mixed-version rooms still match.
 */
interface CutGenerator {
    val styles: Set<CutStyle>
    val versions: Set<Int>

    fun generate(rows: Int, cols: Int, width: Double, height: Double, cut: CutSpec): PuzzleCut
}

/** Every generator the app ships, looked up by style and version. */
class CutGenerators(private val generators: List<CutGenerator>) {

    constructor(vararg generators: CutGenerator) : this(generators.toList())

    fun supports(cut: CutSpec): Boolean = find(cut) != null

    fun generate(spec: PuzzleSpec): PuzzleCut {
        val gen = find(spec.cut)
            ?: throw UnsupportedCutException(spec.cut)
        return gen.generate(spec.rows, spec.cols, spec.width, spec.height, spec.cut)
    }

    private fun find(cut: CutSpec): CutGenerator? =
        generators.firstOrNull { cut.style in it.styles && cut.generatorVersion in it.versions }

    companion object {
        /** The generators this version of the app ships. */
        fun default() = CutGenerators(ClassicCutGenerator(), SquareCutGenerator())
    }
}

/** The puzzle needs a generator this app version doesn't have: the player should update. */
class UnsupportedCutException(val cut: CutSpec) :
    IllegalArgumentException("No generator for ${cut.style} v${cut.generatorVersion}")
