package com.example.puttogether.ui.create

import android.graphics.Paint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.model.CutStyle
import com.example.puttogether.data.UserSettings
import com.example.puttogether.ui.glass.ChipRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassChip
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassSlider
import com.example.puttogether.ui.glass.GlassSwitchRow
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.theme.TableBackground
import kotlin.math.min

@Composable
fun CreateScreen(
    vm: CreateViewModel,
    settings: UserSettings,
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    /** Label for the main button: "Start" solo, "Host room" for Together. */
    actionLabel: String = "Start",
) {
    val table by settings.table.collectAsState()
    val density = LocalDensity.current
    // Height of the controls card, so the preview sits above it whatever the text size.
    var controlsHeight by remember { mutableStateOf(300.dp) }
    GlassHost(
        background = { mod ->
            Box(mod) {
                TableBackground(table, Modifier.fillMaxSize())
                CropPreview(
                    vm,
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 64.dp, bottom = controlsHeight + 24.dp),
                )
            }
        },
    ) {
        Row(
            Modifier.statusBarsPadding().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            Text("New puzzle", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
        }

        val error = vm.error
        if (vm.picture == null && error == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = AppConfig.Palette.Accent)
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp)
                .widthIn(max = 560.dp)
                .onSizeChanged { controlsHeight = with(density) { it.height.toDp() } },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (error != null) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(error, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlass)
                    if (vm.picture == null) PillButton("Back", onClick = onBack) else PillButton("OK", onClick = vm::clearError)
                }
            }
            if (vm.picture != null) Controls(vm, onCreated, actionLabel)
        }
    }
}

@Composable
private fun Controls(vm: CreateViewModel, onCreated: (String) -> Unit, actionLabel: String) {
    var more by rememberSaveable { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AspectChoice.entries.forEach { a ->
                GlassChip(a.label, vm.aspect == a, onClick = { vm.chooseAspect(a) })
            }
        }
        val grid = vm.grid
        GlassSlider(
            label = "Pieces",
            valueText = "${grid.pieces}  ·  ${grid.cols} × ${grid.rows}",
            value = vm.countIndex.toFloat(),
            onValueChange = { vm.countIndex = it.toInt().coerceIn(0, vm.counts.lastIndex) },
            valueRange = 0f..vm.counts.lastIndex.toFloat(),
            steps = (vm.counts.size - 2).coerceAtLeast(0),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ChipRow(Modifier.weight(1f)) {
                GlassChip("Classic", vm.style == CutStyle.CLASSIC, onClick = { vm.style = CutStyle.CLASSIC })
                GlassChip("Gentle", vm.style == CutStyle.GENTLE, onClick = { vm.style = CutStyle.GENTLE })
                GlassChip("Square", vm.style == CutStyle.SQUARE, onClick = { vm.style = CutStyle.SQUARE })
            }
            GlassIconButton(Icons.Rounded.Casino, "New shapes", vm::reroll, glass = false, size = 40.dp)
        }
        AnimatedVisibility(vm.style != CutStyle.SQUARE) {
            GlassSlider(
                label = "Shape variation",
                valueText = vm.variationLabel(),
                value = vm.variation,
                onValueChange = { vm.variation = it },
            )
        }
        AnimatedVisibility(more) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassLabel("Play")
                GlassSwitchRow("Rotate pieces", vm.rotation, { vm.rotation = it }, hint = "Tap a piece to turn it")
                GlassSwitchRow("Start in the tray", vm.startInTray, { vm.startInTray = it }, hint = "Pull pieces out one at a time")
                GlassSwitchRow("Frame", vm.frame, { vm.frame = it }, hint = "Pieces lock in place when they're in the right spot")
            }
        }
        // Start is measured first, so on a tight row it's "More" that wraps, never Start.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            PillButton(
                if (more) "Less" else "More",
                onClick = { more = !more },
                icon = if (more) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                modifier = Modifier.weight(1f, fill = false),
            )
            PillButton(
                if (vm.creating) "Saving…" else actionLabel,
                onClick = { vm.create(onCreated) },
                accent = true,
                enabled = !vm.creating,
            )
        }
    }
}

/** The cropped picture with every piece outlined. Drag to move the crop, pinch to zoom it. */
@Composable
private fun CropPreview(vm: CreateViewModel, modifier: Modifier) {
    val picture = vm.picture ?: return
    val image = remember(picture) { picture.asImageBitmap() }
    val linePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.argb(170, 255, 255, 255)
        }
    }
    var frameSize by remember { mutableStateOf(Size.Zero) }
    Canvas(
        modifier
            .padding(horizontal = 16.dp)
            .semantics { contentDescription = "Crop preview. Drag to move, pinch to zoom." }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (frameSize.width > 0f) vm.moveCrop(pan.x / frameSize.width, pan.y / frameSize.height, zoom)
                }
            },
    ) {
        // Fit the crop's shape into the available space.
        val a = vm.cropAspect().toFloat()
        val w = min(size.width, size.height * a)
        val h = w / a
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        frameSize = Size(w, h)
        val r = vm.cropRect()
        drawImage(
            image,
            srcOffset = IntOffset(r.left, r.top),
            srcSize = IntSize(r.width().coerceAtLeast(1), r.height().coerceAtLeast(1)),
            dstOffset = IntOffset(left.toInt(), top.toInt()),
            dstSize = IntSize(w.toInt(), h.toInt()),
        )
        val preview = vm.preview ?: return@Canvas
        val k = w / preview.width
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            nc.save()
            nc.translate(left, top)
            nc.scale(k, k)
            linePaint.strokeWidth = 1.3f / k
            nc.drawPath(preview.path, linePaint)
            nc.restore()
        }
    }
}
