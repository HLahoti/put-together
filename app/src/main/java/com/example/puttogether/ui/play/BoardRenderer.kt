package com.example.puttogether.ui.play

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.board.BoardView
import com.example.puttogether.core.model.PuzzleCut
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.session.Peer
import com.example.puttogether.render.PieceSprites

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
    val edgesOnly: Boolean,
    val reveal: Float,
    val peers: List<Peer>,
    val frame: Boolean,
)

/**
 * Draws the board onto a native canvas: frame, ghost photo, locked pieces,
 * loose groups in stacking order, the held group on top, and the finished
 * photo fading in at the end. No allocation per frame.
 */
class BoardRenderer(
    private val cut: PuzzleCut,
    private val sprites: PieceSprites,
    private val image: Bitmap,
) {
    private val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        alpha = (AppConfig.Board.FILTERED_ALPHA * 255).toInt()
    }
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = android.graphics.Color.BLACK }
    private val ghostPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val frameFill = Paint().apply { color = AppConfig.Board.FRAME_FILL.toArgb() }
    private val peerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val frameRect = RectF(0f, 0f, cut.width.toFloat(), cut.height.toFloat())

    fun draw(c: Canvas, f: RenderFrame) {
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
            ghostPaint.alpha = (f.ghostAlpha * 255).toInt()
            c.drawBitmap(image, null, frameRect, ghostPaint)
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
            val dim = f.edgesOnly && members.size == 1 && !locked && !cut[members[0]].isEdge
            if (!locked) {
                shadowPaint.alpha = (AppConfig.Board.SHADOW_ALPHA * 255 * if (dim) AppConfig.Board.FILTERED_ALPHA else 1f).toInt()
                drawPieces(c, members, t, f, shadow = true, offset = AppConfig.Board.SHADOW_OFFSET)
            }
            drawPieces(c, members, t, f, shadow = false, paint = if (dim) dimPaint else spritePaint)
            if (peer != null) outline(c, members, t, f, peer)
        }

        f.drag?.let { d -> drawHeld(c, d, f) }

        if (f.reveal > 0f) {
            val t = f.board.transform(0)
            ghostPaint.alpha = (f.reveal * 255).toInt()
            c.save()
            c.translate(t.x.toFloat(), t.y.toFloat())
            c.rotate(t.degrees)
            c.drawBitmap(image, null, frameRect, ghostPaint)
            c.restore()
        }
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
        shadowPaint.alpha = ((AppConfig.Board.SHADOW_ALPHA + (AppConfig.Board.LIFTED_SHADOW_ALPHA - AppConfig.Board.SHADOW_ALPHA) * lift) * 255).toInt()
        drawWhole(c, members, d.current, shadow = true, offset = off)
        drawWhole(c, members, d.current, shadow = false, paint = spritePaint)
        c.restore()
    }

    /** Draws a group's pieces, sending any that are mid-settle through their own transform. */
    private fun drawPieces(
        c: Canvas,
        members: IntArray,
        t: Transform,
        f: RenderFrame,
        shadow: Boolean,
        offset: Float = 0f,
        paint: Paint = spritePaint,
    ) {
        var anySettling = false
        for (p in members) if (f.settleOf[p] >= 0) { anySettling = true; break }
        if (!anySettling) {
            drawWhole(c, members, t, shadow, offset, paint)
            return
        }
        // Pieces at rest.
        c.save()
        if (shadow) c.translate(offset, offset)
        c.translate(t.x.toFloat(), t.y.toFloat())
        c.rotate(t.degrees)
        for (p in members) if (f.settleOf[p] < 0) piece(c, p, shadow, paint)
        c.restore()
        // Pieces settling, each through its settle's interpolated transform.
        for (p in members) {
            val si = f.settleOf[p]
            if (si < 0) continue
            val s = f.settles[si]
            c.save()
            if (shadow) c.translate(offset, offset)
            applySettle(c, s, f.now)
            piece(c, p, shadow, paint)
            c.restore()
        }
    }

    private fun drawWhole(c: Canvas, members: IntArray, t: Transform, shadow: Boolean, offset: Float = 0f, paint: Paint = spritePaint) {
        c.save()
        if (shadow) c.translate(offset, offset)
        c.translate(t.x.toFloat(), t.y.toFloat())
        c.rotate(t.degrees)
        for (p in members) piece(c, p, shadow, paint)
        c.restore()
    }

    private fun piece(c: Canvas, p: Int, shadow: Boolean, paint: Paint) {
        if (shadow) sprites.drawShadow(c, p, shadowPaint) else sprites.draw(c, p, paint)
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
