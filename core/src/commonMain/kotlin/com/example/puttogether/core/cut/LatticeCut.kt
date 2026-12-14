package com.example.puttogether.core.cut

import com.example.puttogether.core.model.Cubic
import com.example.puttogether.core.model.Outline
import com.example.puttogether.core.model.PieceShape
import com.example.puttogether.core.model.Point
import com.example.puttogether.core.model.PuzzleCut

/**
 * Shared assembly for grid-based cuts: a lattice of (rows+1)×(cols+1) corner
 * points, one path per edge, and four edges per piece.
 *
 * Each interior edge is generated once and used by both pieces that share it
 * (one forwards, one reversed), so every tab fits its blank exactly.
 */
internal object LatticeCut {

    /** Builds the path of one interior edge from [p] to [q]; the last segment must end at [q]. */
    fun interface EdgeBuilder {
        fun build(i: Int, j: Int, p: Point, q: Point): List<Cubic>
    }

    /**
     * @param points lattice corners, `points[i][j]` for row line i in 0..rows, column line j in 0..cols
     * @param horizontal edge on row line i between columns j and j+1 (interior lines only)
     * @param vertical edge on column line j between rows i and i+1 (interior lines only)
     */
    fun assemble(
        rows: Int,
        cols: Int,
        width: Double,
        height: Double,
        points: Array<Array<Point>>,
        horizontal: EdgeBuilder,
        vertical: EdgeBuilder,
    ): PuzzleCut {
        // h[i][j]: row line i (0..rows), from column j to j+1.
        val h = Array(rows + 1) { i ->
            Array(cols) { j ->
                val p = points[i][j]
                val q = points[i][j + 1]
                if (i == 0 || i == rows) listOf(straight(p, q)) else horizontal.build(i, j, p, q)
            }
        }
        // v[i][j]: column line j (0..cols), from row i to i+1.
        val v = Array(rows) { i ->
            Array(cols + 1) { j ->
                val p = points[i][j]
                val q = points[i + 1][j]
                if (j == 0 || j == cols) listOf(straight(p, q)) else vertical.build(i, j, p, q)
            }
        }

        val pieces = ArrayList<PieceShape>(rows * cols)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val segments = ArrayList<Cubic>()
                segments += h[r][c]                                  // top, left → right
                segments += v[r][c + 1]                              // right, top → bottom
                segments += reversed(points[r + 1][c], h[r + 1][c])  // bottom, right → left
                segments += reversed(points[r][c], v[r][c])          // left, bottom → top
                val tl = points[r][c]
                val tr = points[r][c + 1]
                val br = points[r + 1][c + 1]
                val bl = points[r + 1][c]
                val center = Point((tl.x + tr.x + br.x + bl.x) / 4, (tl.y + tr.y + br.y + bl.y) / 4)
                val id = r * cols + c
                val neighbors = intArrayOf(
                    if (r > 0) id - cols else -1,
                    if (c < cols - 1) id + 1 else -1,
                    if (r < rows - 1) id + cols else -1,
                    if (c > 0) id - 1 else -1,
                )
                pieces += PieceShape(id, r, c, Outline(tl, segments), center, neighbors)
            }
        }
        return PuzzleCut(rows, cols, width, height, pieces)
    }

    /** A path that started at [start], walked backwards. */
    fun reversed(start: Point, segments: List<Cubic>): List<Cubic> {
        val out = ArrayList<Cubic>(segments.size)
        for (k in segments.indices.reversed()) {
            val from = if (k == 0) start else segments[k - 1].end
            val s = segments[k]
            out += Cubic(s.c2, s.c1, from)
        }
        return out
    }

    fun straight(p: Point, q: Point): Cubic = Cubic(
        Point(p.x + (q.x - p.x) / 3, p.y + (q.y - p.y) / 3),
        Point(p.x + (q.x - p.x) * 2 / 3, p.y + (q.y - p.y) * 2 / 3),
        q,
    )

    /** Grid corner positions without any wander; borders land exactly on the frame. */
    fun gridPoint(i: Int, j: Int, rows: Int, cols: Int, width: Double, height: Double): Point = Point(
        if (j == cols) width else j * (width / cols),
        if (i == rows) height else i * (height / rows),
    )
}
