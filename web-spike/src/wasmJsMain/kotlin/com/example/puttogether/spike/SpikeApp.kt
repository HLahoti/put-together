package com.example.puttogether.spike

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.puttogether.core.cut.CutGenerators
import com.example.puttogether.core.cut.GridSizer
import com.example.puttogether.core.model.CutSpec
import com.example.puttogether.core.model.PuzzleSpec
import kotlinx.coroutines.delay
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.TimeSource

private val Ink = Color(0xFFEDE8DF)
private val Dim = Color(0xFFB9B3A8)
private val Good = Color(0xFF8FD694)
private val Bad = Color(0xFFFF8A80)
private val Accent = Color(0xFFE9A55B)

private const val ASPECT = 4.0 / 3

@Composable
fun SpikeApp(startupMs: Int, userAgent: String) {
    val density = LocalDensity.current.density
    var count by remember { mutableIntStateOf(queryInt("pieces") ?: 500) }
    var seed by remember { mutableLongStateOf(1L) }
    var board by remember { mutableStateOf<SpikeBoard?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var timings by remember { mutableStateOf("") }
    var benchRunning by remember { mutableStateOf(false) }
    var benchResult by remember { mutableStateOf<String?>(null) }
    var stats by remember { mutableStateOf<FrameMeter.Stats?>(null) }
    var collapsed by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(Report(startupMs = startupMs)) }
    val determinism = remember { Determinism.check() }
    val autoBench = remember { "bench" in pageQuery() }
    val image = remember { SampleImage.make(1600, 1200) }

    LaunchedEffect(Unit) { report = report.copy(determinismOk = determinism.ok) }

    LaunchedEffect(count, seed) {
        board = null
        progress = 0f
        benchResult = null
        delay(32) // let the progress line paint first
        val began = TimeSource.Monotonic.markNow()
        val grid = GridSizer.grid(count, ASPECT)
        val spec = PuzzleSpec(
            imageHash = "spike", aspect = ASPECT, rows = grid.rows, cols = grid.cols,
            cut = CutSpec(seed = seed, variation = 0.5), layoutSeed = seed,
        )
        val cut = CutGenerators.default().generate(spec)
        val cutMs = began.elapsedNow().inWholeMilliseconds
        val spriteStart = TimeSource.Monotonic.markNow()
        val atlas = SpriteAtlas.build(cut, image, 64L shl 20) { progress = it }
        val spriteMs = spriteStart.elapsedNow().inWholeMilliseconds
        board = SpikeBoard(spec, cut, atlas, density)
        timings = "Cut ${cutMs} ms · sprites ${spriteMs} ms (${atlas.pageCount} pages, " +
            "${atlas.pxPerUnit.roundToInt()} px/cell, ${atlas.bytes shr 20} MB)"
        report = report.copy(
            pieces = spec.pieceCount, cutMs = cutMs, spriteMs = spriteMs, bench = null,
            readyMs = report.readyMs ?: msSinceNavigation().toInt(),
        )
        if (autoBench) {
            delay(500)
            benchRunning = true
        }
    }

    LaunchedEffect(report) { publishReport(report.toJson()) }

    // Refresh the frame-rate line a few times a second.
    LaunchedEffect(board) {
        while (true) {
            stats = board?.meter?.lastSecond()
            board?.let { b ->
                val target = b.loosePieceOnScreen()?.let { listOf(it.x.roundToInt(), it.y.roundToInt()) }
                val press = b.lastPress?.let { listOf(it.x.roundToInt(), it.y.roundToInt()) }
                val next = report.copy(drags = b.drags, snaps = b.snaps, presses = b.presses, lastPress = press, target = target)
                if (next != report) report = next
            }
            delay(250)
        }
    }

    // Benchmark: 8 s of full-board redraws with the camera and one group moving.
    LaunchedEffect(benchRunning) {
        val b = board
        if (!benchRunning || b == null) return@LaunchedEffect
        b.fit()
        val startFrames = b.meter.frames
        val start = b.meter.now()
        while (b.meter.now() - start < 8000) {
            withFrameNanos { }
            b.benchStep((b.meter.now() - start) / 1000)
        }
        val gaps = b.meter.gapsSince(startFrames).sorted()
        b.endBench()
        benchRunning = false
        if (gaps.isNotEmpty()) {
            val fps = gaps.size / (gaps.sum() / 1000)
            val p95 = gaps[(gaps.size * 0.95).toInt().coerceAtMost(gaps.lastIndex)]
            benchResult = "Benchmark: ${fps.roundToInt()} fps average · 95% of frames ≤ ${p95.roundToInt()} ms · worst ${gaps.last().roundToInt()} ms"
            report = report.copy(bench = Bench(fps, p95, gaps.last(), gaps.size))
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF2E3236))) {
        board?.let { BoardCanvas(it) }

        Column(
            Modifier.padding(10.dp).widthIn(max = 460.dp).clip(RoundedCornerShape(14.dp))
                .background(Color(0xD91C1F22)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val s = stats
            val fpsLine = if (s == null) "Frame rate: drag a piece or run the benchmark"
            else "Frame rate: ${s.fps} fps · slowest frame ${s.worstGapMs.roundToInt()} ms · draw ${(s.avgDrawMs * 10).roundToInt() / 10.0} ms"
            BasicText(
                if (collapsed) "▸ Put Together web test · ${s?.fps?.let { "$it fps" } ?: ""}" else "▾ Put Together web test",
                Modifier.clickable { collapsed = !collapsed },
                style = TextStyle(Ink, 15.sp, FontWeight.SemiBold),
            )
            if (!collapsed) {
                Line(
                    if (determinism.ok) "✓ Pieces and layout identical to Android" else
                        "✗ MISMATCH: ${determinism.cutsMatch}/${determinism.cutsTotal} cuts, layout ${if (determinism.scatterMatches) "ok" else "differs"}",
                    if (determinism.ok) Good else Bad,
                )
                val b = board
                if (b == null) Line("Cutting $count pieces… ${(progress * 100).roundToInt()}%", Accent)
                else Line("${b.spec.pieceCount} pieces (${b.spec.cols} × ${b.spec.rows}) · ${b.groupsLeft} groups left · ${b.snaps} snaps", Ink)
                Line(timings.ifEmpty { " " }, Dim)
                Line("App started ${startupMs} ms after opening the page" + (report.readyMs?.let { " · playable at $it ms" } ?: ""), Dim)
                Line(fpsLine, Ink)
                benchResult?.let { Line(it, Accent) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (n in listOf(100, 250, 500, 1000)) Chip("$n", selected = n == count) { if (!benchRunning) count = n }
                    Chip("New cut") { if (!benchRunning) seed++ }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(if (benchRunning) "Benchmark running…" else "Run benchmark", selected = benchRunning) {
                        if (board != null && !benchRunning) benchRunning = true
                    }
                    Chip("Fit") { board?.fit() }
                }
                Line(userAgent, Dim, 10)
            }
        }
    }
}

@Composable
private fun BoardCanvas(b: SpikeBoard) {
    Canvas(
        Modifier.fillMaxSize()
            .pointerInput(b) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    b.notePress(down.position)
                    val piece = b.pieceAt(down.position)
                    if (piece >= 0) {
                        b.startDrag(piece, down.position)
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            b.moveDrag(c.position)
                            c.consume()
                        }
                        b.endDrag()
                    } else {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.changes.none { it.pressed }) break
                            val zoom = e.calculateZoom()
                            val pan = e.calculatePan()
                            val centroid = e.calculateCentroid(useCurrent = true)
                            if (zoom != 1f && centroid != Offset.Unspecified) b.zoomAt(zoom, centroid)
                            if (pan != Offset.Zero) b.pan(pan)
                            e.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            .pointerInput(b) {
                // Mouse wheel / trackpad zoom.
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type != PointerEventType.Scroll) continue
                        val c = e.changes.first()
                        b.zoomAt(1.1f.pow(-c.scrollDelta.y.coerceIn(-3f, 3f)), c.position)
                        c.consume()
                    }
                }
            },
    ) {
        b.frame // redraw whenever the board says so
        b.setViewport(size.width, size.height)
        drawIntoCanvas { b.draw(it.nativeCanvas) }
    }
}

@Composable
private fun Line(text: String, color: Color, size: Int = 13) {
    BasicText(text, style = TextStyle(color, size.sp))
}

@Composable
private fun Chip(label: String, selected: Boolean = false, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier.clip(RoundedCornerShape(50)).background(if (selected) Accent else Color(0x33FFFFFF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        style = TextStyle(if (selected) Color(0xFF1C1F22) else Ink, 13.sp, FontWeight.Medium),
    )
}

private data class Bench(val fps: Double, val p95Ms: Double, val worstMs: Double, val frames: Int)

private data class Report(
    val startupMs: Int,
    val determinismOk: Boolean? = null,
    val pieces: Int? = null,
    val cutMs: Long? = null,
    val spriteMs: Long? = null,
    val bench: Bench? = null,
    /** When the first board was ready to play, ms after the page started loading. */
    val readyMs: Int? = null,
    val drags: Int = 0,
    val snaps: Int = 0,
    val presses: Int = 0,
    /** Board px (the canvas's own pixels). */
    val lastPress: List<Int>? = null,
    val target: List<Int>? = null,
) {
    fun toJson(): String {
        val b = bench?.let { """{"fps":${it.fps},"p95Ms":${it.p95Ms},"worstMs":${it.worstMs},"frames":${it.frames}}""" } ?: "null"
        return """{"startupMs":$startupMs,"determinismOk":$determinismOk,"pieces":$pieces,"cutMs":$cutMs,"spriteMs":$spriteMs,"readyMs":$readyMs,"drags":$drags,"snaps":$snaps,"presses":$presses,"lastPress":${lastPress ?: "null"},"target":${target ?: "null"},"bench":$b}"""
    }
}

/** An integer query parameter, e.g. ?pieces=1000. */
private fun queryInt(name: String): Int? =
    Regex("[?&]$name=(\\d+)").find(pageQuery())?.groupValues?.get(1)?.toIntOrNull()
