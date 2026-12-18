package com.example.puttogether.ui.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassPill
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.ui.glass.GlassSurface
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.platform.canBlur
import com.example.puttogether.ui.theme.TableBackground
import com.example.puttogether.ui.theme.colors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Where the board sits on screen, shared by the tray so drags can cross between them. */
private class BoardAnchor {
    var coords: LayoutCoordinates? = null
}

@Composable
fun PlayScreen(
    vm: PlayViewModel,
    settings: UserSettings,
    onBack: () -> Unit,
    onRestarted: () -> Unit,
    /** Extra chrome for Together (players, room code); null in solo. */
    roomBar: (@Composable () -> Unit)? = null,
    /** A dialog is on top (such as leaving a room): the Paused card steps aside, and taps don't continue. */
    covered: Boolean = false,
) {
    val table by settings.table.collectAsState()
    val anchor = remember { BoardAnchor() }

    LifecycleResumeEffect(vm) {
        vm.onResume()
        onPauseOrDispose { vm.onPause() }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(vm, windowFocused) {
        if (!windowFocused) vm.onFocusLost()
    }

    GlassHost(
        background = { mod ->
            Box(mod) {
                TableBackground(table, Modifier.fillMaxSize())
                if (vm.phase == PlayViewModel.Phase.Ready) {
                    val blur by animateDpAsState(if (vm.paused && canBlur) AppConfig.Motion.PAUSE_BLUR else 0.dp, label = "pauseBlur")
                    val full = if (canBlur) AppConfig.Motion.PAUSE_VEIL_ALPHA else AppConfig.Motion.PAUSE_VEIL_ALPHA_NO_BLUR
                    val veil by animateFloatAsState(if (vm.paused) full else 0f, label = "pauseVeil")
                    BoardCanvas(vm, anchor, Modifier.blur(blur))
                    // Drawn here, behind the chrome, so the glass panels see the veiled board.
                    if (veil > 0f) {
                        if (canBlur) Box(Modifier.fillMaxSize().background(table.colors().first.copy(alpha = veil)))
                        else TableBackground(table, Modifier.fillMaxSize().alpha(veil))
                    }
                }
            }
        },
    ) {
        when (val phase = vm.phase) {
            is PlayViewModel.Phase.Loading -> LoadingCard(phase.progress, onBack)
            is PlayViewModel.Phase.Failed -> FailedCard(phase.message, onBack)
            PlayViewModel.Phase.Ready -> PlayChrome(vm, settings, anchor, onBack, onRestarted, roomBar, covered)
        }
    }
}

@Composable
private fun BoardCanvas(vm: PlayViewModel, anchor: BoardAnchor, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    // System bars only: a keyboard still closing from the previous screen must not shrink the fit.
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val slop = LocalViewConfiguration.current.touchSlop
    val doubleTapRadius = with(density) { 40.dp.toPx() }
    val topPx = with(density) { insets.calculateTopPadding().toPx() + 72.dp.toPx() }
    val bottomPx = with(density) { insets.calculateBottomPadding().toPx() + 84.dp.toPx() }

    if (vm.animating) {
        LaunchedEffect(Unit) {
            while (isActive) withFrameNanos { vm.onFrame(it) }
        }
    }

    Canvas(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { anchor.coords = it }
            .onSizeChanged { vm.setViewport(it.width.toFloat(), it.height.toFloat(), topPx, bottomPx, density.density) }
            .semantics { contentDescription = "Puzzle board" }
            .boardGestures(vm, slop, doubleTapRadius)
            .wheelZoom(vm) { factor, at -> vm.zoom(factor, at) },
    ) {
        // Reading these makes the canvas redraw when they change.
        vm.frameTick; vm.boardTick; vm.camera; vm.drag; vm.peers
        drawIntoCanvas { vm.draw(it) }
    }
}

/**
 * One finger on a loose piece drags it; one finger elsewhere pans; two fingers
 * pinch and pan. A tap on a piece turns it (when rotation is on); a double tap
 * on the table zooms in, or back out to fit.
 */
private fun Modifier.boardGestures(vm: PlayViewModel, slop: Float, doubleTapRadius: Float): Modifier =
    pointerInput(vm) {
        var lastTapAt = 0L
        var lastTapPos = Offset.Zero
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            val piece = vm.pieceAt(start)
            var dragging = false
            var transforming = false
            var moved = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val primary = event.changes.firstOrNull { it.id == down.id }
                    if (dragging) {
                        // The lift can land a little past the last move; drop where the finger left.
                        if (primary != null) {
                            vm.moveDrag(primary.position)
                            primary.consume()
                        }
                        if (primary == null || !primary.pressed) break
                        continue
                    }
                    if (event.changes.none { it.pressed }) break
                    if (event.changes.count { it.pressed } >= 2) transforming = true
                    if (transforming) {
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (zoom != 1f && centroid.isSpecified()) vm.zoom(zoom, centroid)
                        if (pan != Offset.Zero) vm.pan(pan)
                        moved = true
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    if (primary == null || !primary.pressed) break
                    if (!moved && (primary.position - start).getDistance() > slop) {
                        moved = true
                        if (piece >= 0 && vm.startDrag(piece, start)) {
                            dragging = true
                            vm.moveDrag(primary.position)
                        }
                    }
                    if (moved && !dragging) vm.pan(primary.position - primary.previousPosition)
                    primary.consume()
                }
            } catch (e: CancellationException) {
                if (dragging) vm.endDrag()
                throw e
            }
            if (dragging) {
                vm.endDrag()
            } else if (!moved && !transforming) {
                val now = down.uptimeMillis
                if (piece >= 0) {
                    vm.tapPiece(piece)
                    lastTapAt = 0L
                } else if (now - lastTapAt < 300 && (start - lastTapPos).getDistance() < doubleTapRadius) {
                    vm.doubleTap(start)
                    lastTapAt = 0L
                } else {
                    lastTapAt = now
                    lastTapPos = start
                }
            }
        }
    }

private fun Offset.isSpecified() = x.isFinite() && y.isFinite()

@Composable
private fun PlayChrome(
    vm: PlayViewModel,
    settings: UserSettings,
    anchor: BoardAnchor,
    onBack: () -> Unit,
    onRestarted: () -> Unit,
    roomBar: (@Composable () -> Unit)?,
    covered: Boolean,
) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val dim by animateFloatAsState(if (vm.drag != null) AppConfig.Motion.CHROME_DIM_ALPHA else 1f, label = "chrome")
    val showTimer by settings.showTimer.collectAsState()
    val zoomLocked by settings.zoomLocked.collectAsState()
    var peeking by remember { mutableStateOf(false) }
    // "Zoom locked" / "Zoom unlocked" after the lock button is pressed; each press restarts the timer.
    var toastShown by remember { mutableStateOf(false) }
    var toastLocked by remember { mutableStateOf(false) }
    var toastPresses by remember { mutableIntStateOf(0) }
    LaunchedEffect(toastPresses) {
        if (toastPresses == 0) return@LaunchedEffect
        delay(AppConfig.Motion.ZOOM_LOCK_TOAST_MS)
        toastShown = false
    }
    if (vm.paused) peeking = false

    Box(Modifier.fillMaxSize().padding(insets)) {
        // Paused: the whole game area is one big "continue" button. It sits
        // under the top bar and room bar, so those still work.
        if (vm.paused) PausedLayer(vm.pausedBy, vm.sharedPause, covered, vm::resume)

        // Top: back and progress.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).alpha(dim),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Spacer(Modifier.weight(1f))
            ProgressPill(
                vm.progress,
                if (showTimer) vm.elapsedShownMs else null,
                vm.solved,
                vm.paused,
                onPauseToggle = { if (vm.paused) vm.resume() else vm.pause() },
            )
            Spacer(Modifier.weight(1f))
            // Balances the back button so the progress pill stays centred.
            Spacer(Modifier.size(48.dp))
        }
        if (roomBar != null) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 68.dp).alpha(dim)) { roomBar() }
        }

        // Bottom: tray and tools, put away while paused so no pieces show.
        AnimatedVisibility(
            !vm.paused,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { Column(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                toastShown,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = fadeOut(),
            ) {
                ZoomLockToast(toastLocked)
            }
            AnimatedVisibility(
                vm.trayOpen,
                enter = slideInVertically { it / 2 } + fadeIn(),
                exit = slideOutVertically { it / 2 } + fadeOut(),
            ) {
                Tray(vm, anchor)
            }
            GlassPill(Modifier.alpha(dim)) {
                ToolButton(Icons.Rounded.Inventory2, if (vm.trayOpen) "Hide tray" else "Show tray", vm.trayOpen, badge = vm.trayPieces.size) { vm.toggleTray() }
                PeekButton(peeking, onPeek = { peeking = it })
                ToolButton(Icons.Rounded.FitScreen, "Fit to screen", false) { vm.fitAll() }
                ZoomLockButton(zoomLocked, vm.zoomRefusals) {
                    vm.toggleZoomLock()
                    toastLocked = settings.zoomLocked.value
                    toastShown = true
                    toastPresses++
                }
            }
        } }

        AnimatedVisibility(peeking, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            vm.photo?.let { image ->
                GlassSurface(Modifier.padding(24.dp), GlassShapes.Card, strong = true) {
                    Image(
                        image,
                        contentDescription = "The finished picture",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.padding(12.dp).clip(GlassShapes.Small),
                    )
                }
            }
        }

        AnimatedVisibility(vm.showCompletion, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            CompletionCard(vm, onBack, onRestarted)
        }
    }
}

/** Covers the game area while paused; a press anywhere on it continues. */
@Composable
private fun PausedLayer(by: String?, forEveryone: Boolean, covered: Boolean, onContinue: () -> Unit) {
    val haptics = LocalHaptics.current
    val title = if (by != null) "Paused by $by" else "Paused"
    val hint = if (forEveryone) "Tap anywhere to continue for everyone" else "Tap anywhere to continue"
    // Read inside the long-lived gesture loop, so it sees the latest value.
    val isCovered by rememberUpdatedState(covered)
    Box(
        Modifier
            .fillMaxSize()
            .semantics {
                if (!covered) {
                    contentDescription = "$title. $hint"
                    onClick("Continue") { onContinue(); true }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    // Swallow the whole press (drags and pinches too), then continue.
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    // Under a dialog, a tap beside it just does nothing.
                    if (!isCovered) {
                        haptics.play(HapticEvent.TAP)
                        onContinue()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(!covered, enter = fadeIn(), exit = fadeOut()) {
            GlassCard(Modifier.widthIn(max = 300.dp).padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Pause, null, tint = AppConfig.Palette.OnGlass, modifier = Modifier.size(26.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
                }
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
            }
        }
    }
}

@Composable
private fun ProgressPill(
    progress: Float,
    elapsedMs: Long?,
    solved: Boolean,
    paused: Boolean,
    onPauseToggle: () -> Unit,
) {
    GlassSurface(Modifier.height(40.dp), GlassShapes.Pill) {
        Row(
            Modifier.align(Alignment.Center).padding(start = if (solved) 16.dp else 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!solved) {
                GlassIconButton(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (paused) "Continue" else "Pause",
                    onPauseToggle,
                    glass = false,
                    size = 32.dp,
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.width(64.dp).height(4.dp).clip(CircleShape),
                color = AppConfig.Palette.Accent,
                trackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.15f),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
            Text(
                if (solved) "Done" else "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = AppConfig.Palette.OnGlass,
            )
            if (elapsedMs != null) {
                Text(formatElapsed(elapsedMs), style = MaterialTheme.typography.labelMedium, color = AppConfig.Palette.OnGlassDim)
            }
        }
    }
}

/** Shows the finished picture for as long as it's held. Lives in the bottom bar. */
@Composable
private fun PeekButton(peeking: Boolean, onPeek: (Boolean) -> Unit) {
    val haptics = LocalHaptics.current
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (peeking) AppConfig.Palette.Accent.copy(alpha = 0.22f) else AppConfig.Palette.OnGlass.copy(alpha = 0f))
            .semantics { contentDescription = "Hold to see the picture" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    haptics.play(HapticEvent.TAP)
                    onPeek(true)
                    tryAwaitRelease()
                    onPeek(false)
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Visibility, null, tint = AppConfig.Palette.OnGlass, modifier = Modifier.size(22.dp))
    }
}

/**
 * Locks the zoom (pinches, wheel, double tap). Pulses whenever the lock stops
 * a zoom attempt ([refusals] goes up), so a board that won't zoom points at why.
 */
@Composable
private fun ZoomLockButton(locked: Boolean, refusals: Int, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    // Starts at the current count, so coming back to the screen doesn't pulse for old refusals.
    var seen by remember { mutableIntStateOf(refusals) }
    LaunchedEffect(refusals) {
        if (refusals == seen) return@LaunchedEffect
        seen = refusals
        scale.animateTo(1.3f, tween(110))
        scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
    }
    ToolButton(
        if (locked) ZoomLockIcons.Locked else ZoomLockIcons.Unlocked,
        if (locked) "Unlock zoom" else "Lock zoom",
        locked,
        modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        onClick = onClick,
    )
}

/** Says what the lock button just did; sits above the tray and bottom bar for a moment. */
@Composable
private fun ZoomLockToast(locked: Boolean) {
    GlassSurface(Modifier.height(36.dp).semantics { liveRegion = LiveRegionMode.Polite }, GlassShapes.Pill) {
        Row(
            Modifier.align(Alignment.Center).padding(start = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                if (locked) ZoomLockIcons.Locked else ZoomLockIcons.Unlocked,
                null,
                tint = AppConfig.Palette.OnGlass,
                modifier = Modifier.size(18.dp),
            )
            Text(
                if (locked) "Zoom locked" else "Zoom unlocked",
                style = MaterialTheme.typography.labelLarge,
                color = AppConfig.Palette.OnGlass,
            )
        }
    }
}

@Composable
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    onClick: () -> Unit,
) {
    Box(modifier) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (selected) AppConfig.Palette.Accent.copy(alpha = 0.22f) else AppConfig.Palette.OnGlass.copy(alpha = 0f)),
        ) {
            GlassIconButton(icon, label, onClick, glass = false, size = 44.dp)
        }
        if (badge > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 0.dp)
                    .clip(CircleShape)
                    .background(AppConfig.Palette.Accent)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    if (badge > 999) "999+" else badge.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize * 0.8f),
                    color = AppConfig.Palette.OnAccent,
                )
            }
        }
    }
}

/**
 * Pieces waiting off the table. Swipe sideways to browse; drag a piece up to
 * place it; drop a single loose piece here to put it away.
 */
@Composable
private fun Tray(vm: PlayViewModel, anchor: BoardAnchor) {
    val pieces = vm.trayPieces
    val slop = LocalViewConfiguration.current.touchSlop
    GlassSurface(
        Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .height(88.dp)
            .onGloballyPositioned { tray ->
                anchor.coords?.let { board -> vm.trayBounds = board.localBoundingBoxOf(tray, clipBounds = false) }
            },
        GlassShapes.Card,
    ) {
        if (pieces.isEmpty()) {
            Text(
                "Drop a piece here to put it away",
                style = MaterialTheme.typography.labelMedium,
                color = AppConfig.Palette.OnGlassDim,
                modifier = Modifier.align(Alignment.Center),
                textAlign = TextAlign.Center,
            )
        } else {
            LazyRow(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(pieces, key = { it }) { piece -> TrayTile(vm, anchor, piece, slop) }
            }
        }
    }
}

@Composable
private fun TrayTile(vm: PlayViewModel, anchor: BoardAnchor, piece: Int, slop: Float) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Canvas(
        Modifier
            .size(68.dp)
            .onGloballyPositioned { coords = it }
            .semantics { contentDescription = "Piece in tray" }
            .pointerInput(piece) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var pulling = false
                    fun toBoard(p: Offset): Offset {
                        val board = anchor.coords ?: return p
                        val tile = coords ?: return p
                        return board.localPositionOf(tile, p)
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                if (pulling) vm.moveDrag(toBoard(ch.position))
                                break
                            }
                            if (!pulling) {
                                val d = ch.position - down.position
                                if (d.getDistance() > slop) {
                                    // Up (or mostly vertical) pulls the piece out; sideways scrolls the tray.
                                    if (kotlin.math.abs(d.y) > kotlin.math.abs(d.x) && vm.startTrayDrag(piece, toBoard(ch.position))) {
                                        pulling = true
                                    } else {
                                        break
                                    }
                                }
                            }
                            if (pulling) {
                                vm.moveDrag(toBoard(ch.position))
                                ch.consume()
                            }
                        }
                    } catch (e: CancellationException) {
                        if (pulling) vm.endDrag()
                        throw e
                    }
                    if (pulling) vm.endDrag()
                }
            },
    ) {
        vm.boardTick
        drawIntoCanvas { vm.drawTrayPiece(it, piece, size.minDimension) }
    }
}

@Composable
private fun CompletionCard(vm: PlayViewModel, onBack: () -> Unit, onRestarted: () -> Unit) {
    GlassCard(Modifier.widthIn(max = 360.dp).padding(24.dp)) {
        Text("Finished", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
        Text(
            "${vm.session.cut.pieceCount} pieces · ${formatElapsed(vm.elapsedShownMs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = AppConfig.Palette.OnGlassDim,
        )
        if (vm.canKeepCopy) {
            PillButton(
                when (vm.copied) {
                    true -> "Saved to your library"
                    false -> "Couldn't save. Try again"
                    null -> "Keep a copy"
                },
                onClick = vm::keepCopy,
                enabled = vm.copied != true,
            )
        }
        ActionRow(Modifier.fillMaxWidth()) {
            PillButton("Admire", onClick = { vm.showCompletion = false })
            if (vm.canRestart) PillButton("Again", onClick = { vm.restart(onRestarted) })
            PillButton("Done", onClick = onBack, accent = true)
        }
    }
}

@Composable
private fun LoadingCard(progress: Float, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.widthIn(max = 320.dp).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0.02f, 1f) },
                    modifier = Modifier.size(28.dp),
                    color = AppConfig.Palette.Accent,
                    trackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.15f),
                    strokeWidth = 3.dp,
                )
                Text("Cutting pieces…", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
            }
            PillButton("Cancel", onClick = onBack)
        }
    }
}

@Composable
private fun FailedCard(message: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.widthIn(max = 340.dp).padding(24.dp)) {
            Text(message, style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
            PillButton("Back", onClick = onBack, accent = true)
        }
    }
}

fun formatElapsed(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(sec)}" else "$m:${two(sec)}"
}
