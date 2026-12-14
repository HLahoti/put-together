package com.example.puttogether.core.session

import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.BoardState
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.PuzzleSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Solo play: ops apply to the board immediately. [onChange] runs after each
 * applied op (the app debounces it into an autosave), and once more on [close].
 */
class LocalPuzzleSession(
    override val spec: PuzzleSpec,
    override val cut: PuzzleCut,
    private val state: BoardState,
    private val onChange: (BoardState) -> Unit = {},
    private val onClose: (BoardState) -> Unit = {},
) : PuzzleSession {

    override val board: BoardView get() = state

    private val _version = MutableStateFlow(0L)
    override val version: StateFlow<Long> = _version.asStateFlow()

    override val peers: StateFlow<List<Peer>> = MutableStateFlow(emptyList())

    private var closed = false

    override fun submit(op: BoardOp) {
        if (closed) return
        if (state.apply(op)) {
            _version.value++
            onChange(state)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        onClose(state)
    }
}
