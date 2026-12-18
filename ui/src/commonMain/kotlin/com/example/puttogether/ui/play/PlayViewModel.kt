package com.example.puttogether.ui.play

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.board.BoardOp
import com.example.puttogether.core.board.ScatterLayout
import com.example.puttogether.core.board.SnapEngine
import com.example.puttogether.core.model.Box
import com.example.puttogether.core.model.Point
import com.example.puttogether.core.model.Transform
import com.example.puttogether.core.online.OnlineError
import com.example.puttogether.core.session.Peer
import com.example.puttogether.core.session.PuzzleSession
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.haptics.Haptics
import com.example.puttogether.platform.isOutOfMemory
import com.example.puttogether.platform.nanoTime
import com.example.puttogether.platform.realtimeMillis
import com.example.puttogether.platform.uptimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * The play screen's brain. Owns the camera, the gesture state machine and
 * animations; turns gestures into [BoardOp]s through [SnapEngine]; and sends
 * them to whichever [PuzzleSession] the [PuzzleOpener] produced, so solo and
 * Together share all of this.
 */
class PlayViewModel(
    private val opener: PuzzleOpener,
    private val settings: UserSettings,
    private val haptics: Haptics,
    private val painters: BoardPainters,
    private val appScope: CoroutineScope,
) : ViewModel() {

    sealed interface Phase {
        data class Loading(val progress: Float) : Phase
        data class Failed(val message: String) : Phase
        data object Ready : Phase
    }

    var phase by mutableStateOf<Phase>(Phase.Loading(0f))
        private set

    lateinit var session: PuzzleSession
        private set

    /** The photo at display size, for peek. */
    var photo: ImageBitmap? by mutableStateOf(null)
        private set

    private lateinit var opened: OpenedPuzzle
    private lateinit var painter: BoardPainter
    private lateinit var snap: SnapEngine
    private lateinit var table: Box

    // ── View state read by the canvas (reading it in draw makes Compose redraw) ──
    var camera by mutableStateOf(Camera.ZERO)
        private set
    var drag by mutableStateOf<Drag?>(null)
        private set
    var frameTick by mutableLongStateOf(0L)
        private set
    var boardTick by mutableLongStateOf(0L)
        private set
    var animating by mutableStateOf(false)
        private set

    // ── Chrome state ──
    var trayPieces by mutableStateOf<List<Int>>(emptyList())
        private set
    var trayOpen by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
        private set
    var solved by mutableStateOf(false)
        private set
    var showCompletion by mutableStateOf(false)
    var peers by mutableStateOf<List<Peer>>(emptyList())
        private set
    var elapsedShownMs by mutableLongStateOf(0L)
        private set

    /**
     * The board is hidden and the clock stopped. Every unfinished puzzle opens
     * paused, so the clock waits while friends join or the player gets ready.
     * In a room the pause is the table's: anyone pausing or continuing does
     * it for everyone.
     */
    var paused by mutableStateOf(true)
        private set

    /** In a room, who paused it when it was someone else; null otherwise. */
    var pausedBy by mutableStateOf<String?>(null)
        private set

    /** In a room, where pausing is shared, rather than solo play. */
    val sharedPause: Boolean get() = ready && session.sharedPause != null
    val canRestart: Boolean get() = ::opened.isInitialized && opened.canRestart
    val canKeepCopy: Boolean get() = ::opened.isInitialized && opened.keepCopy != null

    /** Null until "Keep a copy" is used; then whether it worked. */
    var copied by mutableStateOf<Boolean?>(null)
        private set

    private var reveal = 0f
    private var revealStart = 0L

    // ── Viewport ──
    private var viewW = 0f
    private var viewH = 0f
    private var topInset = 0f
    private var bottomInset = 0f
    private var density = 1f
    private var viewportSet = false

    /** Tray area in board coordinates, for dropping pieces back into it. */
    var trayBounds: Rect = Rect.Zero

    // ── Animation bookkeeping ──
    private val settles = ArrayList<Settle>()
    private var settleOf = IntArray(0)
    private var order = IntArray(0)
    private var orderVersion = -1L
    private var lastFrame = 0L
    private var cameraFrom: Camera? = null
    private var cameraTo: Camera? = null
    private var cameraStart = 0L

    /** Last transform drawn for each piece, to glide other players' moves. */
    private var lastX = DoubleArray(0)
    private var lastY = DoubleArray(0)
    private var lastR = IntArray(0)
    private val peerDragFrom = HashMap<Int, Transform>()

    private var borderDone = false
    private var lastDragSent = 0L

    // ── Saving and timing ──
    private var saveJob: Job? = null
    private var discarded = false
    private var elapsedBase = 0L
    private var resumedAt = 0L

    /** Whether the screen is in front; the clock never runs behind other apps or tabs. */
    private var inFront = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        try {
            val o = opener.open()
            phase = Phase.Loading(0.15f)
            val built = withContext(Dispatchers.Default) {
                painters.build(o.session.cut, o.image) { p ->
                    phase = Phase.Loading(0.15f + 0.85f * p)
                }
            }
            opened = o
            session = o.session
            painter = built
            photo = built.photo
            snap = SnapEngine(o.session.cut)
            table = ScatterLayout.table(o.session.cut)
            elapsedBase = o.elapsedMs
            val n = o.session.cut.pieceCount
            settleOf = IntArray(n) { -1 }
            lastX = DoubleArray(n)
            lastY = DoubleArray(n)
            lastR = IntArray(n)
            syncLast(null)
            val b = session.board
            borderDone = isBorderDone()
            solved = b.isSolved(session.spec.frame)
            if (solved) {
                reveal = 1f
                paused = false
            }
            progress = b.progress()
            trayPieces = computeTray()
            trayOpen = trayPieces.isNotEmpty()
            phase = Phase.Ready
            if (viewportSet) camera = fitCamera()
            updateClock()
            viewModelScope.launch { session.version.collect { onBoardChanged() } }
            viewModelScope.launch { session.peers.collect { onPeers(it) } }
            session.sharedPause?.let { table ->
                viewModelScope.launch { table.collect { p -> if (p != null) onTablePause(p.paused, p.byName) } }
            }
            viewModelScope.launch {
                while (true) {
                    elapsedShownMs = elapsed()
                    delay(1000)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlayException) {
            phase = Phase.Failed(e.message ?: "Couldn't open this puzzle.")
        } catch (e: OnlineError) {
            phase = Phase.Failed(e.message ?: "Couldn't open this room.")
        } catch (e: Exception) {
            phase = Phase.Failed("Couldn't open this puzzle.")
        } catch (e: Throwable) {
            if (!e.isOutOfMemory()) throw e
            phase = Phase.Failed("This puzzle is too large for this phone. Try fewer pieces.")
        }
    }

    private val ready: Boolean get() = phase == Phase.Ready

    // ─────────────────────────────────────────────────────────────────────
    // Viewport and camera
    // ─────────────────────────────────────────────────────────────────────

    fun setViewport(w: Float, h: Float, top: Float, bottom: Float, density: Float) {
        val changed = w != viewW || h != viewH
        viewW = w; viewH = h; topInset = top; bottomInset = bottom; this.density = density
        if (ready && (!viewportSet || changed)) camera = fitCamera()
        viewportSet = true
    }

    private fun fitCamera(): Camera {
        val b = session.board
        var box = session.cut.frame
        for (g in b.groups()) {
            if (b.isInTray(g)) continue
            box = box.union(groupBounds(g, b.transform(g)))
        }
        return clamp(Camera.fit(box, viewW, viewH, topInset, bottomInset))
    }

    private fun groupBounds(g: Int, t: Transform): Box {
        var l = Double.MAX_VALUE
        var tp = Double.MAX_VALUE
        var r = -Double.MAX_VALUE
        var bt = -Double.MAX_VALUE
        for (p in session.board.members(g)) {
            val pb = session.cut[p].bounds
            val a = t.apply(pb.left, pb.top)
            val c = t.apply(pb.right, pb.bottom)
            l = min(l, min(a.x, c.x)); r = max(r, max(a.x, c.x))
            tp = min(tp, min(a.y, c.y)); bt = max(bt, max(a.y, c.y))
        }
        return Box(l, tp, r, bt)
    }

    private val minScale: Float
        get() = Camera.fit(table, viewW, viewH, topInset, bottomInset).scale * 0.9f

    private val maxScale: Float
        get() {
            val cell = max(session.cut.width / session.cut.cols, session.cut.height / session.cut.rows).toFloat()
            return max(minScale * 1.5f, min(viewW, viewH) * AppConfig.Board.MAX_ZOOM_CELL_SHARE / cell)
        }

    /** Keeps the zoom in range and at least part of the table on screen. */
    private fun clamp(c: Camera): Camera {
        if (viewW <= 0f) return c
        var cam = c
        val s = cam.scale.coerceIn(minScale, maxScale)
        if (s != cam.scale) cam = cam.zoomed(s / cam.scale, Offset(viewW / 2, viewH / 2))
        val sx = cam.scale
        val minOx = viewW * 0.25f - table.right.toFloat() * sx
        val maxOx = viewW * 0.75f - table.left.toFloat() * sx
        val minOy = viewH * 0.25f - table.bottom.toFloat() * sx
        val maxOy = viewH * 0.75f - table.top.toFloat() * sx
        return Camera(sx, cam.ox.coerceIn(min(minOx, maxOx), max(minOx, maxOx)), cam.oy.coerceIn(min(minOy, maxOy), max(minOy, maxOy)))
    }

    fun pan(delta: Offset) {
        if (!ready) return
        cameraTo = null
        camera = clamp(camera.panned(delta))
    }

    fun zoom(factor: Float, focus: Offset) {
        if (!ready) return
        if (settings.zoomLocked.value) return zoomRefused(factor)
        cameraTo = null
        camera = clamp(camera.zoomed(factor, focus))
    }

    fun doubleTap(at: Offset) {
        if (!ready) return
        if (settings.zoomLocked.value) return zoomRefused(AppConfig.Board.DOUBLE_TAP_ZOOM)
        val fit = fitCamera()
        val target = if (camera.scale < fit.scale * 1.6f) {
            clamp(camera.zoomed(AppConfig.Board.DOUBLE_TAP_ZOOM, at))
        } else {
            fit
        }
        animateCamera(target)
    }

    /** Locks or unlocks the zoom (pinches, wheel, double tap), remembered across puzzles. */
    fun toggleZoomLock() = settings.setZoomLocked(!settings.zoomLocked.value)

    /** Goes up each time the zoom lock stops a real zoom attempt; the lock button pulses on it. */
    var zoomRefusals by mutableIntStateOf(0)
        private set
    private var refusedZoom = 1f
    private var refusedAt = 0L
    private var pulsedAt = 0L

    /**
     * Two-finger pans wobble the zoom a little, so a pinch only counts once the
     * zoom it asked for adds up to [AppConfig.Board.ZOOM_LOCK_NOTICE] within one
     * gesture; and the button pulses at most every [AppConfig.Board.ZOOM_LOCK_PULSE_GAP_MS].
     */
    private fun zoomRefused(factor: Float) {
        val now = nanoTime()
        if (now - refusedAt > 400_000_000L) refusedZoom = 1f
        refusedAt = now
        refusedZoom *= factor
        if (abs(ln(refusedZoom)) < ln(AppConfig.Board.ZOOM_LOCK_NOTICE)) return
        refusedZoom = 1f
        if (now - pulsedAt < AppConfig.Board.ZOOM_LOCK_PULSE_GAP_MS * 1_000_000L) return
        pulsedAt = now
        zoomRefusals++
    }

    /** Still works while the zoom is locked: it's a deliberate press. */
    fun fitAll() {
        if (ready) animateCamera(fitCamera())
    }

    private fun animateCamera(target: Camera) {
        cameraFrom = camera
        cameraTo = target
        cameraStart = nanoTime()
        updateAnimating()
    }

    // ─────────────────────────────────────────────────────────────────────
    // Drawing
    // ─────────────────────────────────────────────────────────────────────

    fun draw(canvas: Canvas) {
        if (!ready) return
        ensureOrder()
        painter.draw(
            canvas,
            RenderFrame(
                board = session.board,
                order = order,
                camera = camera,
                drag = drag,
                settles = settles,
                settleOf = settleOf,
                now = nanoTime(),
                reveal = reveal,
                peers = peersForDrawing(),
                frame = session.spec.frame,
            ),
        )
    }

    /** Draws one piece into a tray tile, scaled to fit [size] px. */
    fun drawTrayPiece(canvas: Canvas, piece: Int, size: Float) {
        if (!ready) return
        val t = session.board.transform(session.board.groupOf(piece))
        painter.drawTrayPiece(canvas, piece, t.degrees, size)
    }

    /** Groups bottom to top: locked pieces first, then by when they were last moved. */
    private fun ensureOrder() {
        val v = session.version.value
        if (v == orderVersion && order.isNotEmpty()) return
        orderVersion = v
        val b = session.board
        order = b.groups().sortedWith(compareBy({ !b.isLocked(it) }, { b.z(it) })).toIntArray()
    }

    fun onFrame(now: Long) {
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.05f)
        lastFrame = now
        // Pan when a held piece nears the screen edge.
        drag?.let { d -> edgePan(d, dt) }
        // Camera animation.
        val to = cameraTo
        val from = cameraFrom
        if (to != null && from != null) {
            val t = ((now - cameraStart) / 1e6f / 300f).coerceIn(0f, 1f)
            camera = Camera.lerp(from, to, easeOut(t))
            if (t >= 1f) cameraTo = null
        }
        // Settles.
        if (settles.isNotEmpty() && settles.removeAll { it.done(now) }) rebuildSettleOf()
        // Finished-photo reveal.
        if (solved && reveal < 1f) {
            reveal = ((now - revealStart) / 1e6f / AppConfig.Motion.REVEAL_MS).coerceIn(0f, 1f)
            if (reveal >= 1f) showCompletion = true
        }
        frameTick = now
        updateAnimating()
    }

    private fun updateAnimating() {
        val a = drag != null || cameraTo != null || settles.isNotEmpty() || (solved && reveal < 1f)
        if (a != animating) {
            animating = a
            if (!a) lastFrame = 0L
        }
    }

    private fun edgePan(d: Drag, dt: Float) {
        if (dt <= 0f) return
        val zone = AppConfig.Board.EDGE_PAN_ZONE.value * density
        val speed = AppConfig.Board.EDGE_PAN_SPEED_DP * density
        val slack = 12f * density
        // Pan only while the finger heads for an edge: picking up a piece that
        // already sits near one must not move the view.
        fun push(pos: Float, start: Float, lo: Float, hi: Float): Float = when {
            pos < lo + zone && pos < start - slack -> ((lo + zone - pos) / zone).coerceIn(0f, 1f)
            pos > hi - zone && pos > start + slack -> -((pos - (hi - zone)) / zone).coerceIn(0f, 1f)
            else -> 0f
        }
        val vx = push(d.pointer.x, d.startPointer.x, 0f, viewW)
        val vy = push(d.pointer.y, d.startPointer.y, topInset * 0.5f, viewH - bottomInset * 0.5f)
        if (vx == 0f && vy == 0f) return
        val before = camera
        camera = clamp(camera.panned(Offset(vx * speed * dt, vy * speed * dt)))
        if (camera != before) moveDrag(d.pointer)
    }

    // ─────────────────────────────────────────────────────────────────────
    // Gestures
    // ─────────────────────────────────────────────────────────────────────

    /** The loose piece under [screen], or -1. Small pieces get a forgiving radius. */
    fun pieceAt(screen: Offset): Int {
        if (!ready) return -1
        ensureOrder()
        val b = session.board
        val cut = session.cut
        val w = camera.toWorld(screen)
        for (i in order.indices.reversed()) {
            val g = order[i]
            if (b.groupOf(g) != g || b.isInTray(g)) continue
            val local = b.transform(g).invert(w.x, w.y)
            for (p in b.members(g)) {
                if (!cut[p].bounds.contains(local.x, local.y)) continue
                if (cut[p].contains(local.x, local.y)) return if (b.isLocked(g)) nearestLoose(w) else p
            }
        }
        return nearestLoose(w)
    }

    private fun nearestLoose(w: Point): Int {
        val b = session.board
        val r = AppConfig.Board.MIN_HIT_RADIUS.value * density / camera.scale
        var best = -1
        var bestD = (r * r).toDouble()
        for (g in order) {
            if (b.groupOf(g) != g || b.isInTray(g) || b.isLocked(g)) continue
            val t = b.transform(g)
            for (p in b.members(g)) {
                val c = t.apply(session.cut[p].center)
                val dx = c.x - w.x
                val dy = c.y - w.y
                val d = dx * dx + dy * dy
                if (d < bestD) { bestD = d; best = p }
            }
        }
        return best
    }

    fun startDrag(piece: Int, pointer: Offset): Boolean {
        if (!ready || paused || drag != null) return false
        val b = session.board
        val g = b.groupOf(piece)
        if (b.isLocked(g)) return false
        if (heldByOthers(g)) {
            haptics.play(HapticEvent.DENIED)
            return false
        }
        clearSettles(b.members(g))
        val t = b.transform(g)
        drag = Drag(g, piece, camera.toWorld(pointer), t, t, pointer, pointer, nanoTime())
        session.hold(piece)
        haptics.play(HapticEvent.PICK_UP)
        updateAnimating()
        return true
    }

    /** Starts dragging a piece out of the tray; [pointer] is in board coordinates. */
    fun startTrayDrag(piece: Int, pointer: Offset): Boolean {
        if (!ready || paused || drag != null) return false
        val b = session.board
        val g = b.groupOf(piece)
        if (!b.isInTray(g)) return false
        if (heldByOthers(g)) {
            haptics.play(HapticEvent.DENIED)
            return false
        }
        val world = camera.toWorld(pointer)
        val t = Transform.placing(session.cut[piece].center, world, b.transform(g).rot)
        drag = Drag(g, piece, world, t, t, pointer, pointer, nanoTime(), fromTray = true)
        session.hold(piece)
        haptics.play(HapticEvent.PICK_UP)
        updateAnimating()
        return true
    }

    fun moveDrag(pointer: Offset) {
        val d = drag ?: return
        val w = camera.toWorld(pointer)
        val current = d.startT.moved(w.x - d.startWorld.x, w.y - d.startWorld.y)
        drag = d.copy(current = current, pointer = pointer)
        val hz = AppConfig.Online.LIVE_DRAG_HZ
        if (hz > 0) {
            val now = uptimeMillis()
            if (now - lastDragSent >= 1000 / hz) {
                lastDragSent = now
                session.dragTo(current)
            }
        }
    }

    fun endDrag() {
        val d = drag ?: return
        drag = null
        val b = session.board
        val g = b.groupOf(d.piece)
        if (trayOpen && trayBounds.contains(d.pointer) && b.members(g).size == 1 && !b.isLocked(g)) {
            if (!d.fromTray) {
                submitLocal(BoardOp.ToTray(d.piece))
                haptics.play(HapticEvent.TAP)
            }
        } else {
            val dropped = keepOnTable(d.piece, d.current)
            val op = snap.drop(b, d.piece, dropped, tolerance(), session.spec.frame)
            commit(op, from = dropped, pivot = session.cut[d.piece].center, durationMs = AppConfig.Motion.SNAP_MS)
        }
        // Let go only after the move is sent. In a room, others then get the
        // move before the release, so the piece never falls back to where it
        // started before gliding to where it was dropped.
        session.dragTo(null)
        session.hold(null)
        updateAnimating()
    }

    fun cancelDrag() {
        if (drag == null) return
        drag = null
        session.dragTo(null)
        session.hold(null)
        updateAnimating()
    }

    /** A tap on a piece turns it a quarter, when the puzzle has rotation on. */
    fun tapPiece(piece: Int) {
        if (!ready || paused || !session.spec.rotation || drag != null) return
        val b = session.board
        val g = b.groupOf(piece)
        if (b.isLocked(g) || b.isInTray(g)) return
        if (heldByOthers(g)) {
            haptics.play(HapticEvent.DENIED)
            return
        }
        val t = b.transform(g)
        val pivot = session.cut[piece].center
        val turned = t.rotatedAbout(pivot, 1)
        val op = snap.drop(b, piece, turned, tolerance(), session.spec.frame)
        // Animate the turn from where the group is now.
        commit(op, from = t, pivot = pivot, durationMs = AppConfig.Motion.TURN_MS, quietIfAlone = true)
        updateAnimating()
    }

    /**
     * Applies a drop: animates every group that moves into place, sends the op,
     * and plays the matching haptic.
     */
    private fun commit(op: BoardOp.Drop, from: Transform, pivot: Point, durationMs: Int, quietIfAlone: Boolean = false) {
        val b = session.board
        val dropped = b.groupOf(op.piece)
        val wasLocked = b.isLocked(dropped)
        val involved = LinkedHashSet<Int>().apply {
            add(dropped)
            op.with.forEach { add(b.groupOf(it)) }
        }
        val now = nanoTime()
        for (g in involved) {
            val start = if (g == dropped) from else b.transform(g)
            if (start != op.t) {
                val members = b.members(g)
                settles += Settle(members.copyOf(), start, op.t, if (g == dropped) pivot else session.cut[members[0]].center, now, durationMs)
            }
        }
        rebuildSettleOf()
        submitLocal(op)
        when {
            op.lock && !wasLocked -> haptics.play(HapticEvent.LOCK)
            op.with.size >= 2 -> haptics.play(HapticEvent.MULTI_SNAP)
            op.with.size == 1 -> haptics.play(HapticEvent.SNAP)
            quietIfAlone -> haptics.play(HapticEvent.TAP)
        }
    }

    /** Peers whose move has landed, with the live-drag position to stop drawing. */
    private val settledDrags = HashMap<String, Transform?>()

    private fun peersForDrawing(): List<Peer> =
        if (settledDrags.isEmpty()) peers
        else peers.map { p -> if (settledDrags.containsKey(p.id) && settledDrags[p.id] == p.drag) p.copy(drag = null) else p }

    /** True while this player's own op is being applied. */
    private var applyingLocal = false

    /**
     * Sends this player's own op. The session may report the change before
     * submit() returns (the board listener runs immediately on the main
     * thread), so the op is flagged as local for the duration: its pieces must
     * not get the glide meant for other players' moves.
     */
    private fun submitLocal(op: BoardOp) {
        applyingLocal = true
        try {
            session.submit(op)
        } finally {
            applyingLocal = false
        }
        // If the change is reported later instead, it finds these pieces already where they are.
        val b = session.board
        val piece = when (op) {
            is BoardOp.Drop -> op.piece
            is BoardOp.ToTray -> op.piece
        }
        syncLast(b.members(b.groupOf(piece)))
    }

    /** Keeps a dropped group's held piece on the table. */
    private fun keepOnTable(piece: Int, t: Transform): Transform {
        val c = t.apply(session.cut[piece].center)
        val x = c.x.coerceIn(table.left, table.right)
        val y = c.y.coerceIn(table.top, table.bottom)
        return if (x == c.x && y == c.y) t else t.moved(x - c.x, y - c.y)
    }

    /** How close counts as a fit, in puzzle units, at the current zoom. */
    private fun tolerance(): Double {
        val px = AppConfig.Board.SNAP_TOLERANCE.value * density * settings.snapStrength.value
        return (px / camera.scale).toDouble().coerceIn(0.06, 0.3)
    }

    private fun heldByOthers(group: Int): Boolean {
        val b = session.board
        return peers.any { p -> p.holding?.let { b.groupOf(it) == group } == true }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Board changes
    // ─────────────────────────────────────────────────────────────────────

    private fun onBoardChanged() {
        val b = session.board
        // Another player's change may have merged or locked the group being held.
        drag?.let { d ->
            val g = b.groupOf(d.piece)
            if (b.isLocked(g)) {
                cancelDrag()
                haptics.play(HapticEvent.DENIED)
            } else if (g != d.group) {
                drag = d.copy(group = g)
            }
        }
        glideRemoteMoves()
        trayPieces = computeTray()
        progress = b.progress()
        boardTick++
        if (!borderDone && isBorderDone()) {
            borderDone = true
            viewModelScope.launch {
                delay(140)
                haptics.play(HapticEvent.BORDER_DONE)
            }
        }
        if (!solved && b.isSolved(session.spec.frame)) {
            solved = true
            paused = false
            updateClock()
            revealStart = nanoTime()
            haptics.play(HapticEvent.COMPLETE)
            updateAnimating()
        }
        scheduleSave()
    }

    /** Pieces that moved without this player doing it glide instead of jumping. */
    private fun glideRemoteMoves() {
        // This player's own move: it was already shown under the finger and
        // animated by commit(), so just record where everything is now.
        if (applyingLocal) {
            syncLast(null)
            return
        }
        val b = session.board
        val n = b.pieceCount
        val moved = HashMap<Int, MutableList<Int>>()
        val fromOf = HashMap<Int, Transform>()
        var count = 0
        for (p in 0 until n) {
            val g = b.groupOf(p)
            if (b.isInTray(g)) continue
            val t = b.transform(g)
            if (t.x == lastX[p] && t.y == lastY[p] && t.rot == lastR[p]) continue
            if (drag?.group == g) continue
            val from = peerDragFrom.remove(p) ?: Transform(lastX[p], lastY[p], lastR[p])
            moved.getOrPut(g) { ArrayList() } += p
            fromOf[p] = from
            count++
        }
        syncLast(null)
        // A peer's move has landed: stop drawing their group at their last live-drag
        // position (it can be a little stale) until they send a new one.
        for (p in peers) {
            val held = p.holding ?: continue
            if (p.drag != null && b.groupOf(held) in moved) settledDrags[p.id] = p.drag
        }
        if (count == 0 || count > 200) return
        val now = nanoTime()
        for ((g, pieces) in moved) {
            val to = b.transform(g)
            // Pieces that shared a transform glide together.
            pieces.groupBy { fromOf.getValue(it) }.forEach { (from, ps) ->
                settles += Settle(ps.toIntArray(), from, to, session.cut[ps[0]].center, now, AppConfig.Motion.REMOTE_GLIDE_MS)
            }
        }
        rebuildSettleOf()
        updateAnimating()
    }

    private fun onPeers(list: List<Peer>) {
        val before = peers
        peers = list
        // A new live-drag position (or none) means the peer has moved on from the landed move.
        settledDrags.entries.removeAll { (id, drag) -> list.none { it.id == id && it.drag == drag } }
        val b = session.board
        for (p in list) {
            val drag = p.drag ?: continue
            val held = p.holding ?: continue
            for (m in b.members(b.groupOf(held))) peerDragFrom[m] = drag
        }
        if (list.size > before.size && before.isNotEmpty()) haptics.play(HapticEvent.PLAYER_JOINED)
        frameTick++
    }

    private fun syncLast(pieces: IntArray?) {
        val b = session.board
        fun one(p: Int) {
            val t = b.transform(b.groupOf(p))
            lastX[p] = t.x; lastY[p] = t.y; lastR[p] = t.rot
        }
        if (pieces == null) for (p in 0 until b.pieceCount) one(p) else pieces.forEach(::one)
    }

    private fun clearSettles(pieces: IntArray) {
        val set = pieces.toHashSet()
        if (settles.removeAll { s -> s.pieces.any { it in set } }) rebuildSettleOf()
    }

    private fun rebuildSettleOf() {
        settleOf.fill(-1)
        settles.forEachIndexed { i, s -> s.pieces.forEach { settleOf[it] = i } }
    }

    private fun computeTray(): List<Int> {
        val b = session.board
        return b.groups().filter { b.isInTray(it) }.flatMap { b.members(it).asList() }
    }

    private fun isBorderDone(): Boolean {
        val b = session.board
        val edges = session.cut.edgePieces
        if (edges.isEmpty()) return false
        val g0 = b.groupOf(edges[0])
        return edges.all { b.groupOf(it) == g0 } || edges.all { b.isLocked(b.groupOf(it)) }
    }

    fun toggleTray() {
        trayOpen = !trayOpen
    }

    // ─────────────────────────────────────────────────────────────────────
    // Saving, timing, lifecycle
    // ─────────────────────────────────────────────────────────────────────

    private fun elapsed(): Long =
        elapsedBase + if (resumedAt > 0) realtimeMillis() - resumedAt else 0L

    /** Runs the clock only while the puzzle is open, in front, unfinished and not paused. */
    private fun updateClock() {
        val run = ready && inFront && !solved && !paused
        if (run && resumedAt == 0L) {
            resumedAt = realtimeMillis()
        } else if (!run && resumedAt > 0L) {
            elapsedBase = elapsed()
            resumedAt = 0L
        }
        elapsedShownMs = elapsed()
    }

    /** Hides the board and stops the clock; in a room, for everyone. */
    fun pause() {
        if (!ready || solved || paused) return
        if (drag != null) endDrag()
        paused = true
        pausedBy = null
        updateClock()
        session.setPaused(true)
        scheduleSave()
    }

    /** Shows the board again and restarts the clock; in a room, for everyone. */
    fun resume() {
        if (!paused) return
        paused = false
        pausedBy = null
        updateClock()
        if (ready) session.setPaused(false)
    }

    /** The room was paused or continued, by anyone (this player's own changes echo back too). */
    private fun onTablePause(on: Boolean, by: String?) {
        if (solved) return
        if (on && drag != null) endDrag()
        paused = on
        pausedBy = if (on) by else null
        updateClock()
    }

    /**
     * The window lost focus: another app or window is in front, or the
     * notification shade is down. Solo play pauses; a room plays on, since
     * pausing there would stop everyone.
     */
    fun onFocusLost() {
        if (ready && !sharedPause) pause()
    }

    fun onResume() {
        inFront = true
        updateClock()
    }

    fun onPause() {
        inFront = false
        // Leaving the screen (another app, tab or screen) pauses solo play, so
        // the board isn't sitting there with the clock about to run on return.
        // A room plays on for the others; this player's clock just stops.
        if (ready && !solved && !sharedPause) paused = true
        updateClock()
        if (ready && !discarded) {
            saveJob?.cancel()
            viewModelScope.launch { opened.save(elapsedBase) }
        }
    }

    private fun scheduleSave() {
        if (discarded) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1500)
            opened.save(elapsed())
        }
    }

    /** Saves the room's puzzle, as it stands, to the library. */
    fun keepCopy() {
        val keep = if (::opened.isInitialized) opened.keepCopy else null
        if (keep == null || copied == true) return
        viewModelScope.launch {
            copied = runCatching { keep() }.isSuccess
            haptics.play(if (copied == true) HapticEvent.SNAP else HapticEvent.DENIED)
        }
    }

    /** Forgets progress; then [onDone] reopens the puzzle fresh. */
    fun restart(onDone: () -> Unit) {
        if (!ready) return
        discarded = true
        saveJob?.cancel()
        viewModelScope.launch {
            opened.reset()
            onDone()
        }
    }

    override fun onCleared() {
        if (!::opened.isInitialized) return
        saveJob?.cancel()
        val o = opened
        val elapsed = elapsed()
        if (!discarded) appScope.launch(Dispatchers.Main) { o.save(elapsed) }
        o.session.close()
        // Bitmaps are left to the GC: a frame may still be drawing with them.
    }
}
