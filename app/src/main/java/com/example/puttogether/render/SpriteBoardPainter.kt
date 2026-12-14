package com.example.puttogether.render

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.image.ImageNormalizer
import com.example.puttogether.ui.play.BoardPainter
import com.example.puttogether.ui.play.BoardPainters
import com.example.puttogether.ui.play.BoardRenderer
import com.example.puttogether.ui.play.RenderFrame
import kotlin.math.max

/** The Android board: pre-rendered [PieceSprites] drawn by [BoardRenderer] on android.graphics. */
class SpriteBoardPainter(
    cut: PuzzleCut,
    private val sprites: PieceSprites,
    display: Bitmap,
) : BoardPainter {

    private val renderer = BoardRenderer(cut, sprites, display)
    private val trayPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override val photo: ImageBitmap = display.asImageBitmap()

    override fun draw(canvas: Canvas, frame: RenderFrame) = renderer.draw(canvas.nativeCanvas, frame)

    override fun drawTrayPiece(canvas: Canvas, piece: Int, degrees: Float, size: Float) {
        val c = canvas.nativeCanvas
        val b = sprites.bounds(piece)
        val span = max(b.width(), b.height())
        val k = size / span * 0.9f
        c.save()
        c.translate(size / 2, size / 2)
        c.scale(k, k)
        c.rotate(degrees)
        c.translate(-b.centerX(), -b.centerY())
        sprites.draw(c, piece, trayPaint)
        c.restore()
    }
}

/** Cuts the sprites within [budgetBytes], and keeps the photo at no more than 2048 px for peek, ghost and reveal. */
class SpriteBoardPainters(private val budgetBytes: Long) : BoardPainters {

    override suspend fun build(cut: PuzzleCut, image: ImageBitmap, onProgress: (Float) -> Unit): BoardPainter {
        val bitmap = image.asAndroidBitmap()
        val sprites = PieceSprites.build(cut, bitmap, budgetBytes, onProgress)
        val display = ImageNormalizer.scaleDown(bitmap, 2048)
        if (display !== bitmap) bitmap.recycle()
        return SpriteBoardPainter(cut, sprites, display)
    }
}
