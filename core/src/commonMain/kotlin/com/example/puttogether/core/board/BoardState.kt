package com.example.puttogether.core.board

import com.example.puttogether.core.model.Transform
import kotlinx.serialization.Serializable

/** Read-only view of the board, for rendering and snapping. */
interface BoardView {
    val pieceCount: Int

    /** Number of separate groups; 1 means everything is joined. */
    val groupCount: Int

    /** Bumped by every applied op; also the stacking order of the last-touched group. */
    val clock: Long

    /** The group a piece belongs to. A group's id is its smallest piece id. */
    fun groupOf(piece: Int): Int

    /** Pieces in a group, ascending. */
    fun members(group: Int): IntArray

    fun transform(group: Int): Transform
    fun isLocked(group: Int): Boolean
    fun isInTray(group: Int): Boolean

    /** Stacking order: higher is drawn on top. */
    fun z(group: Int): Long

    /** Every group id. */
    fun groups(): IntArray

    /** Everything joined (and, with a frame, locked in it). */
    fun isSolved(frame: Boolean): Boolean
}

/**
 * The board: which pieces are joined, where each group sits, and which are
 * locked into the frame or waiting in the tray.
 *
 * [apply] is deterministic: the same ops in the same order give the same board
 * on every device. That is what keeps players in a room in agreement:
 *  - joins only ever union groups (never split), so their order doesn't matter;
 *  - a group's position is whatever the last op touching it said;
 *  - locked groups ignore moves, and anything joined to them locks at the identity.
 *
 * Not thread-safe: one session owns it and mutates it on one thread.
 */
class BoardState private constructor(
    override val pieceCount: Int,
    private val groupOf: IntArray,
    private val members: Array<IntArray?>,
    private val tx: DoubleArray,
    private val ty: DoubleArray,
    private val rot: IntArray,
    private val locked: BooleanArray,
    private val tray: BooleanArray,
    private val z: LongArray,
    clock: Long,
    groupCount: Int,
) : BoardView {

    override var clock: Long = clock
        private set

    override var groupCount: Int = groupCount
        private set

    override fun groupOf(piece: Int): Int = groupOf[piece]

    override fun members(group: Int): IntArray = members[group] ?: error("$group is not a group")

    override fun transform(group: Int) = Transform(tx[group], ty[group], rot[group])

    override fun isLocked(group: Int): Boolean = locked[group]

    override fun isInTray(group: Int): Boolean = tray[group]

    override fun z(group: Int): Long = z[group]

    override fun groups(): IntArray {
        val out = IntArray(groupCount)
        var k = 0
        for (i in 0 until pieceCount) if (members[i] != null) out[k++] = i
        return out
    }

    override fun isSolved(frame: Boolean): Boolean =
        groupCount == 1 && (!frame || locked[0])

    /**
     * Applies [op]. Returns false, changing nothing, when the op is invalid
     * (unknown pieces, a non-finite position, a move of a locked group, …), so
     * a bad op from another device can't break the board.
     */
    fun apply(op: BoardOp): Boolean = when (op) {
        is BoardOp.Drop -> applyDrop(op)
        is BoardOp.ToTray -> applyToTray(op)
    }

    private fun applyDrop(op: BoardOp.Drop): Boolean {
        if (op.piece !in 0 until pieceCount) return false
        if (op.with.any { it !in 0 until pieceCount }) return false
        if (op.t.rot !in 0..3 || !op.t.x.isFinite() || !op.t.y.isFinite()) return false

        val first = groupOf[op.piece]
        // Ascending group ids, so the merged group is always the smallest id.
        val involved = (op.with.map { groupOf[it] } + first).distinct().sorted()
        val anyLocked = op.lock || involved.any { locked[it] }
        // A locked group stays where it is unless something joins it.
        if (involved.size == 1 && locked[first]) return false

        val target = involved.first()
        if (involved.size > 1) {
            var size = 0
            for (g in involved) size += members[g]!!.size
            val merged = IntArray(size)
            var k = 0
            for (g in involved) {
                for (p in members[g]!!) merged[k++] = p
                if (g != target) members[g] = null
            }
            merged.sort()
            members[target] = merged
            for (p in merged) groupOf[p] = target
            groupCount -= involved.size - 1
        }

        val t = if (anyLocked) Transform.IDENTITY else op.t
        tx[target] = t.x
        ty[target] = t.y
        rot[target] = t.rot
        locked[target] = anyLocked
        tray[target] = false
        z[target] = ++clock
        return true
    }

    private fun applyToTray(op: BoardOp.ToTray): Boolean {
        if (op.piece !in 0 until pieceCount) return false
        val g = groupOf[op.piece]
        if (locked[g] || tray[g] || members[g]!!.size != 1) return false
        tray[g] = true
        z[g] = ++clock
        return true
    }

    fun copy(): BoardState = BoardState(
        pieceCount,
        groupOf.copyOf(),
        Array(pieceCount) { members[it] },
        tx.copyOf(), ty.copyOf(), rot.copyOf(),
        locked.copyOf(), tray.copyOf(), z.copyOf(),
        clock, groupCount,
    )

    fun toSaved(): SavedBoard = SavedBoard(
        pieceCount = pieceCount,
        clock = clock,
        groups = groups().map { g ->
            SavedGroup(
                pieces = members[g]!!.toList(),
                x = tx[g], y = ty[g], r = rot[g],
                locked = locked[g], tray = tray[g], z = z[g],
            )
        },
    )

    /** Same groups, positions and flags: for tests and convergence checks. */
    fun sameAs(o: BoardState): Boolean = toSaved() == o.toSaved()

    companion object {

        /** Every piece on its own, at the given transforms. */
        fun create(placements: List<Transform>, inTray: Boolean, order: IntArray? = null): BoardState {
            val n = placements.size
            return BoardState(
                pieceCount = n,
                groupOf = IntArray(n) { it },
                members = Array(n) { intArrayOf(it) },
                tx = DoubleArray(n) { placements[it].x },
                ty = DoubleArray(n) { placements[it].y },
                rot = IntArray(n) { placements[it].rot and 3 },
                locked = BooleanArray(n),
                tray = BooleanArray(n) { inTray },
                z = LongArray(n) { order?.get(it)?.toLong() ?: it.toLong() },
                clock = n.toLong(),
                groupCount = n,
            )
        }

        /** Rebuilds a saved board; null if it's inconsistent (corrupt or for another puzzle). */
        fun fromSaved(saved: SavedBoard, pieceCount: Int): BoardState? {
            if (saved.pieceCount != pieceCount) return null
            val groupOf = IntArray(pieceCount) { -1 }
            val members = arrayOfNulls<IntArray>(pieceCount)
            val tx = DoubleArray(pieceCount)
            val ty = DoubleArray(pieceCount)
            val rot = IntArray(pieceCount)
            val locked = BooleanArray(pieceCount)
            val tray = BooleanArray(pieceCount)
            val z = LongArray(pieceCount)
            for (g in saved.groups) {
                if (g.pieces.isEmpty() || g.r !in 0..3 || !g.x.isFinite() || !g.y.isFinite()) return null
                val sorted = g.pieces.sorted().toIntArray()
                val id = sorted.first()
                if (id !in 0 until pieceCount) return null
                for (p in sorted) {
                    if (p !in 0 until pieceCount || groupOf[p] != -1) return null
                    groupOf[p] = id
                }
                members[id] = sorted
                tx[id] = g.x; ty[id] = g.y; rot[id] = g.r
                locked[id] = g.locked; tray[id] = g.tray; z[id] = g.z
            }
            if (groupOf.any { it == -1 }) return null
            return BoardState(
                pieceCount, groupOf, members, tx, ty, rot, locked, tray, z,
                clock = saved.clock, groupCount = saved.groups.size,
            )
        }
    }
}

/** On-disk / snapshot form of a [BoardState]. */
@Serializable
data class SavedBoard(
    val version: Int = 1,
    val pieceCount: Int,
    val clock: Long,
    val groups: List<SavedGroup>,
)

@Serializable
data class SavedGroup(
    val pieces: List<Int>,
    val x: Double,
    val y: Double,
    val r: Int = 0,
    val locked: Boolean = false,
    val tray: Boolean = false,
    val z: Long = 0,
)
