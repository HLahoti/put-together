package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState
import java.util.TreeMap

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
    private val entries = TreeMap<String, BoardOp>()
    private var state: BoardState = base.copy()
    private var lastKey: String? = null

    /** The folded board. Replaced on re-fold, so re-read it after every change. */
    val board: BoardState get() = state

    val size: Int get() = entries.size

    /** Adds an op. Returns false if the key was already present (an echo of our own write). */
    fun add(key: String, op: BoardOp): Boolean {
        if (entries.containsKey(key)) return false
        entries[key] = op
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
        if (entries.remove(key) != null) refold()
    }

    /**
     * Replaces the base with a snapshot that already includes every op up to
     * and including [upTo], forgetting those ops.
     */
    fun rebase(snapshot: BoardState, upTo: String) {
        base = snapshot.copy()
        entries.headMap(upTo, true).clear()
        refold()
    }

    /** Keys at or before [key], oldest first: what a snapshot taken now would cover. */
    fun keysUpTo(key: String): List<String> = entries.headMap(key, true).keys.toList()

    fun lastKey(): String? = if (entries.isEmpty()) null else entries.lastKey()

    private fun refold() {
        val s = base.copy()
        for (op in entries.values) s.apply(op)
        state = s
        lastKey = if (entries.isEmpty()) null else entries.lastKey()
    }
}
