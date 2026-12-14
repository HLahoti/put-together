package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState

/**
 * A room's ordered op log folded into a board.
 *
 * Ops are keyed by a sortable string (a Realtime Database push key). Every
 * device sorts keys the same way and folds them through the same deterministic
 * reducer, so every device ends up with the same board, whatever order the ops
 * arrived in. An op that arrives after a later-keyed one triggers a re-fold
 * from the base snapshot (cheap: thousands of ops take milliseconds).
 */
class OpLog(base: BoardState) {

    private var base: BoardState = base.copy()
    private val entries = HashMap<String, BoardOp>()

    /** Every key in [entries], ascending. Ops nearly always arrive in order, so inserts are appends. */
    private val keys = ArrayList<String>()
    private var state: BoardState = base.copy()
    private var lastKey: String? = null

    /** The folded board. Replaced on re-fold, so re-read it after every change. */
    val board: BoardState get() = state

    val size: Int get() = entries.size

    /** Adds an op. Returns false if the key was already present (an echo of our own write). */
    fun add(key: String, op: BoardOp): Boolean {
        if (entries.containsKey(key)) return false
        entries[key] = op
        keys.add(-(keys.binarySearch(key) + 1), key)
        val last = lastKey
        if (last == null || key > last) {
            state.apply(op)
            lastKey = key
        } else {
            refold()
        }
        return true
    }

    /** Drops an op (e.g. a local write the server refused) and re-folds. */
    fun remove(key: String) {
        if (entries.remove(key) == null) return
        keys.removeAt(keys.binarySearch(key))
        refold()
    }

    /**
     * Replaces the base with a snapshot that already includes every op up to
     * and including [upTo], forgetting those ops.
     */
    fun rebase(snapshot: BoardState, upTo: String) {
        base = snapshot.copy()
        val n = countUpTo(upTo)
        for (k in keys.subList(0, n)) entries.remove(k)
        keys.subList(0, n).clear()
        refold()
    }

    /** Keys at or before [key], oldest first: what a snapshot taken now would cover. */
    fun keysUpTo(key: String): List<String> = keys.subList(0, countUpTo(key)).toList()

    fun lastKey(): String? = keys.lastOrNull()

    /** How many keys sort at or before [key]. */
    private fun countUpTo(key: String): Int {
        val i = keys.binarySearch(key)
        return if (i >= 0) i + 1 else -(i + 1)
    }

    private fun refold() {
        val s = base.copy()
        for (k in keys) s.apply(entries.getValue(k))
        state = s
        lastKey = keys.lastOrNull()
    }
}
