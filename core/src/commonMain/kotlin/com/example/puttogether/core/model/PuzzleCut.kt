package com.example.puttogether.core.model

/**
 * One piece, in its solved position, in puzzle units.
 *
 * @property neighbors ids of the pieces above, right, below and left; -1 on the border.
 * @property center centre of the piece's cell, used as the pivot for rotation.
 */
class PieceShape(
    val id: Int,
    val row: Int,
    val col: Int,
    val outline: Outline,
    val center: Point,
    val neighbors: IntArray,
) {
    /** Conservative bounds of the outline. */
    val bounds: Box = outline.bounds()

    /** Flattened outline, for hit-testing. */
    val polygon: DoubleArray = outline.flatten()

    val isEdge: Boolean get() = neighbors.any { it < 0 }
    val isCorner: Boolean get() = neighbors.count { it < 0 } >= 2

    fun contains(x: Double, y: Double): Boolean =
        bounds.contains(x, y) && polygonContains(polygon, x, y)

    companion object {
        const val TOP = 0
        const val RIGHT = 1
        const val BOTTOM = 2
        const val LEFT = 3
    }
}

/** All pieces of a puzzle, as produced by a [com.example.puttogether.core.cut.CutGenerator]. */
class PuzzleCut(
    val rows: Int,
    val cols: Int,
    val width: Double,
    val height: Double,
    val pieces: List<PieceShape>,
) {
    val pieceCount: Int get() = pieces.size

    operator fun get(id: Int): PieceShape = pieces[id]

    /** The solved puzzle's rectangle: (0, 0) to (width, height). */
    val frame: Box get() = Box(0.0, 0.0, width, height)

    /** Ids of every border piece. */
    val edgePieces: IntArray by lazy { pieces.filter { it.isEdge }.map { it.id }.toIntArray() }

    fun idOf(row: Int, col: Int): Int = row * cols + col
}
