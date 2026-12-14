package com.example.puttogether.web

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.session.Peer
import com.example.puttogether.ui.play.BoardPainter
import com.example.puttogether.ui.play.BoardPainters
import com.example.puttogether.ui.play.Drag
import com.example.puttogether.ui.play.RenderFrame
import com.example.puttogether.ui.play.Settle
import com.example.puttogether.ui.play.easeOut
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import kotlin.math.max
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/**
 * The browser board: [SkiaPieceSprites] drawn on Skia, a line-for-line port
 * of the Android app's BoardRenderer (android.graphics and Skia have the same
 * shape). What is drawn where comes from the shared [RenderFrame].
 */
class SkiaBoardPainter(
    private val cut: PuzzleCut,
    private val sprites: SkiaPieceSprites,
    private val image: Image,
) : BoardPainter {

    override val photo: ImageBitmap = image.toComposeImageBitmap()

    private val spritePaint = Paint().apply { isAntiAlias = true }
    private val shadowPaint = Paint().apply { color = 0xFF000000.toInt() }
    private val ghostPaint = Paint()
    private val framePaint = Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE }
    private val frameFill = Paint().apply { color = AppConfig.Board.FRAME_FILL.toArgb() }
    private val peerPaint = Paint().apply { isAntiAlias = true; mode = PaintMode.STROKE }
    private val trayPaint = Paint().apply { isAntiAlias = true }
    private val frameRect = Rect.makeWH(cut.width.toFloat(), cut.height.toFloat())
    private val imageRect = Rect.makeWH(image.width.toFloat(), image.height.toFloat())

    override fun draw(canvas: ComposeCanvas, frame: RenderFrame) = draw(canvas.skiaCanvas, frame)

    private fun draw(c: Canvas, f: RenderFrame) {
        val cam = f.camera
        c.save()
        c.translate(cam.ox, cam.oy)
        c.scale(cam.scale, cam.scale)

        if (f.frame) {
            c.drawRect(frameRect, frameFill)
            framePaint.color = AppConfig.Board.FRAME_STROKE.toArgb()
            framePaint.strokeWidth = 1.5f / cam.scale
            c.drawRect(frameRect, framePaint)
        }
        if (f.ghostAlpha > 0f) {
            ghostPaint.setAlphaf(f.ghostAlpha)
            c.drawImageRect(image, imageRect, frameRect, SamplingMode.LINEAR, ghostPaint, true)
        }

        val held = f.drag?.let { f.board.groupOf(it.piece) } ?: -1
        val heldByPeers = if (f.peers.isEmpty()) emptyMap() else
            f.peers.mapNotNull { p -> p.holding?.let { f.board.groupOf(it) to p } }.toMap()

        for (g in f.order) {
            // Skip ids that stopped being groups since the order was computed.
            if (f.board.groupOf(g) != g) continue
            if (g == held || f.board.isInTray(g)) continue
            val locked = f.board.isLocked(g)
            val members = f.board.members(g)
            val peer = heldByPeers[g]
            // Another player's held group follows their live drag, when they share it.
            val t = peer?.drag ?: f.board.transform(g)
            if (!locked) {
                shadowPaint.setAlphaf(AppConfig.Board.SHADOW_ALPHA)
                drawPieces(c, members, t, f, shadow = true, offset = AppConfig.Board.SHADOW_OFFSET)
            }
            drawPieces(c, members, t, f, shadow = false)
            if (peer != null) outline(c, members, t, f, peer)
        }

        f.drag?.let { d -> drawHeld(c, d, f) }

        if (f.reveal > 0f) {
            val t = f.board.transform(0)
            ghostPaint.setAlphaf(f.reveal)
            c.save()
            c.translate(t.x.toFloat(), t.y.toFloat())
            c.rotate(t.degrees)
            c.drawImageRect(image, imageRect, frameRect, SamplingMode.LINEAR, ghostPaint, true)
            c.restore()
        }
        c.restore()
    }

    override fun drawTrayPiece(canvas: ComposeCanvas, piece: Int, degrees: Float, size: Float) {
        val c = canvas.skiaCanvas
        val b = sprites.bounds(piece)
        val span = max(b.width, b.height)
        val k = size / span * 0.9f
        c.save()
        c.translate(size / 2, size / 2)
        c.scale(k, k)
        c.rotate(degrees)
        c.translate(-(b.left + b.right) / 2, -(b.top + b.bottom) / 2)
        sprites.draw(c, piece, trayPaint)
        c.restore()
    }

    private fun drawHeld(c: Canvas, d: Drag, f: RenderFrame) {
        val members = f.board.members(f.board.groupOf(d.piece))
        val lift = easeOut(((f.now - d.liftedAt) / 1e6f / 120f).coerceIn(0f, 1f))
        val k = 1f + (AppConfig.Board.LIFT_SCALE - 1f) * lift
        val finger = f.camera.toWorld(d.pointer)
        c.save()
        c.translate(finger.x.toFloat(), finger.y.toFloat())
        c.scale(k, k)
        c.translate(-finger.x.toFloat(), -finger.y.toFloat())
        val off = AppConfig.Board.SHADOW_OFFSET + (AppConfig.Board.LIFTED_SHADOW_OFFSET - AppConfig.Board.SHADOW_OFFSET) * lift
        shadowPaint.setAlphaf(AppConfig.Board.SHADOW_ALPHA + (AppConfig.Board.LIFTED_SHADOW_ALPHA - AppConfig.Board.SHADOW_ALPHA) * lift)
        drawWhole(c, members, d.current, shadow = true, offset = off)
        drawWhole(c, members, d.current, shadow = false)
        c.restore()
    }

    /** Draws a group's pieces, sending any that are mid-settle through their own transform. */
    private fun drawPieces(c: Canvas, members: IntArray, t: Transform, f: RenderFrame, shadow: Boolean, offset: Float = 0f) {
        var anySettling = false
        for (p in members) if (f.settleOf[p] >= 0) { anySettling = true; break }
        if (!anySettling) {
            drawWhole(c, members, t, shadow, offset)
            return
        }
        // Pieces at rest.
        c.save()
        if (shadow) c.translate(offset, offset)
        c.translate(t.x.toFloat(), t.y.toFloat())
        c.rotate(t.degrees)
        for (p in members) if (f.settleOf[p] < 0) piece(c, p, shadow)
        c.restore()
        // Pieces settling, each through its settle's interpolated transform.
        for (p in members) {
            val si = f.settleOf[p]
            if (si < 0) continue
            c.save()
            if (shadow) c.translate(offset, offset)
            applySettle(c, f.settles[si], f.now)
            piece(c, p, shadow)
            c.restore()
        }
    }

    private fun drawWhole(c: Canvas, members: IntArray, t: Transform, shadow: Boolean, offset: Float = 0f) {
        c.save()
        if (shadow) c.translate(offset, offset)
        c.translate(t.x.toFloat(), t.y.toFloat())
        c.rotate(t.degrees)
        for (p in members) piece(c, p, shadow)
        c.restore()
    }

    private fun piece(c: Canvas, p: Int, shadow: Boolean) {
        if (shadow) sprites.drawShadow(c, p, shadowPaint) else sprites.draw(c, p, spritePaint)
    }

    private fun applySettle(c: Canvas, s: Settle, now: Long) {
        val e = easeOut(s.progress(now))
        val from = s.from.apply(s.pivot)
        val to = s.to.apply(s.pivot)
        var a0 = s.from.degrees
        val a1 = s.to.degrees
        if (a1 - a0 > 180f) a0 += 360f
        if (a0 - a1 > 180f) a0 -= 360f
        val angle = a0 + (a1 - a0) * e
        c.translate((from.x + (to.x - from.x) * e).toFloat(), (from.y + (to.y - from.y) * e).toFloat())
        c.rotate(angle)
        c.translate(-s.pivot.x.toFloat(), -s.pivot.y.toFloat())
    }

    private fun outline(c: Canvas, members: IntArray, t: Transform, f: RenderFrame, peer: Peer) {
        peerPaint.color = AppConfig.Palette.Seats[peer.seat % AppConfig.Palette.Seats.size].toArgb()
        peerPaint.strokeWidth = 2.5f / f.camera.scale
        c.save()
        c.translate(t.x.toFloat(), t.y.toFloat())
        c.rotate(t.degrees)
        for (p in members) c.drawPath(sprites.paths[p], peerPaint)
        c.restore()
    }
}

/** Cuts the sprites within [budgetBytes], and keeps the photo at no more than 2048 px for peek, ghost and reveal. */
class SkiaBoardPainters(private val budgetBytes: Long) : BoardPainters {

    override suspend fun build(cut: PuzzleCut, image: ImageBitmap, onProgress: (Float) -> Unit): BoardPainter {
        val source = Image.makeFromBitmap(image.asSkiaBitmap())
        val sprites = SkiaPieceSprites.build(cut, source, budgetBytes, onProgress)
        return SkiaBoardPainter(cut, sprites, scaleDown(source, 2048))
    }

    private fun scaleDown(src: Image, maxEdge: Int): Image {
        val edge = max(src.width, src.height)
        if (edge <= maxEdge) return src
        val k = maxEdge.toFloat() / edge
        val w = (src.width * k).toInt().coerceAtLeast(1)
        val h = (src.height * k).toInt().coerceAtLeast(1)
        val s = Surface.makeRasterN32Premul(w, h)
        s.canvas.drawImageRect(src, Rect.makeWH(src.width.toFloat(), src.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), SamplingMode.LINEAR, null, true)
        return s.makeImageSnapshot()
    }
}
