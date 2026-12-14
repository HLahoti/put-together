package com.example.puttogether.ui.play

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.session.Peer

/** Everything one frame of the board needs. */
class RenderFrame(
    val board: BoardView,
    val order: IntArray,
    val camera: Camera,
    val drag: Drag?,
    val settles: List<Settle>,
    val settleOf: IntArray,
    val now: Long,
    val ghostAlpha: Float,
    val reveal: Float,
    val peers: List<Peer>,
    val frame: Boolean,
)

/**
 * Draws one puzzle's board: the frame, the ghost photo, the pieces in
 * stacking order, the held group on top, and the finished photo fading in.
 * Each platform brings its own, because pre-rendering the pieces is where
 * they differ (android.graphics on Android, Skia in the browser); everything
 * about what is drawn where lives in [RenderFrame] and is shared.
 */
interface BoardPainter {
    /** The photo at display size, for peek. */
    val photo: ImageBitmap

    fun draw(canvas: Canvas, frame: RenderFrame)

    /** One piece centred in a [size] px tray tile, turned by [degrees]. */
    fun drawTrayPiece(canvas: Canvas, piece: Int, degrees: Float, size: Float)
}

/** Makes the [BoardPainter] for a puzzle. Called off the main thread where there is one. */
fun interface BoardPainters {
    /** [image] is the photo as opened; [onProgress] goes 0..1 while pieces are cut out. */
    suspend fun build(cut: PuzzleCut, image: ImageBitmap, onProgress: (Float) -> Unit): BoardPainter
}
