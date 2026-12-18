package com.example.puttogether.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.PuzzleRecord
import com.example.puttogether.data.UserSettings
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.image.SampleArt
import com.example.puttogether.ui.brand.AppLogo
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.LocalHaptics
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.play.formatElapsed
import com.example.puttogether.ui.privacy.PhotoConsentNotice
import com.example.puttogether.ui.update.UpdateCard
import com.example.puttogether.update.UpdateChecker
import com.example.puttogether.ui.privacy.rememberPhotoConsent
import com.example.puttogether.ui.theme.TableBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    library: PuzzleLibrary,
    settings: UserSettings,
    onOpen: (String) -> Unit,
    /** Opens the platform's photo picker; the picked photo goes to the new-puzzle screen. */
    onAddPhoto: () -> Unit,
    onSample: (Int) -> Unit,
    onTogether: () -> Unit,
    onSettings: () -> Unit,
    /** Show the "Android app" button: true in the browser, where the app is news. */
    offerAndroidApp: Boolean = false,
    /** Tells the player about new versions (Android); null where there are none to get (browsers). */
    updates: UpdateChecker? = null,
    /**
     * A picture shared from another app (Android): opened on the new-puzzle
     * screen as soon as this screen shows (after the photo notice, the first time).
     */
    openSharedPhoto: (() -> Unit)? = null,
) {
    val puzzles by library.puzzles.collectAsState()
    val table by settings.table.collectAsState()
    val scope = rememberCoroutineScope()
    var menuFor by remember { mutableStateOf<PuzzleRecord?>(null) }
    var androidCard by remember { mutableStateOf(false) }
    val photoConsent = rememberPhotoConsent(settings)
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    // Saved, so coming back from the new puzzle doesn't open the shared picture again.
    var sharedOpened by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val open = openSharedPhoto ?: return@LaunchedEffect
        if (sharedOpened) return@LaunchedEffect
        sharedOpened = true
        photoConsent.run(open)
    }

    GlassHost(
        background = { mod ->
            Box(mod) {
                TableBackground(table, Modifier.fillMaxSize())
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp,
                        top = insets.calculateTopPadding() + 76.dp,
                        bottom = insets.calculateBottomPadding() + 100.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (puzzles.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "Make a puzzle from one of your photos, or try a sample.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppConfig.Palette.OnGlassDim,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    }
                    item(key = "add-photo") {
                        AddPhotoTile(onClick = { menuFor = null; androidCard = false; photoConsent.run(onAddPhoto) })
                    }
                    items(puzzles, key = { it.id }) { record ->
                        PuzzleTile(library, record, onClick = { onOpen(record.id) }, onLongClick = { androidCard = false; menuFor = record })
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "SAMPLES",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppConfig.Palette.OnGlassFaint,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                    items(SampleArt.samples, key = { "sample-${it.id}" }) { sample ->
                        SampleTile(sample, onClick = { onSample(sample.id) })
                    }
                }
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Below this width the title and buttons only fit with the Android button as a bare icon.
            val compact = maxWidth < 520.dp
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    AppLogo,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text("Put Together", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
                Spacer(Modifier.weight(1f))
                if (offerAndroidApp) {
                    AndroidAppButton(compact, onClick = { menuFor = null; androidCard = true })
                    Spacer(Modifier.width(8.dp))
                }
                GlassIconButton(Icons.Rounded.Settings, "Settings", onSettings)
            }
        }

        // Where you are: your own puzzles (Offline) or rooms with friends (Together).
        ModeSwitch(
            AppMode.OFFLINE,
            onOffline = {},
            onTogether = onTogether,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
        )

        // A new version: just above the mode switch, out of the way of the puzzles.
        val offer = updates?.offer?.collectAsState()?.value
        AnimatedVisibility(
            offer != null && photoConsent.pending == null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 80.dp),
        ) {
            val release = offer ?: return@AnimatedVisibility
            UpdateCard(release, onLater = { updates?.later(release) }, onUpdate = { updates?.started(release) })
        }

        PhotoConsentNotice(photoConsent, Modifier.align(Alignment.Center))

        AnimatedVisibility(androidCard, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            AndroidAppCard(onClose = { androidCard = false })
        }

        AnimatedVisibility(menuFor != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
            val record = menuFor ?: return@AnimatedVisibility
            GlassCard(Modifier.widthIn(max = 340.dp).padding(24.dp)) {
                Text("${record.spec.pieceCount} pieces", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                ActionRow(Modifier.fillMaxWidth()) {
                    PillButton("Delete", onClick = {
                        scope.launch { library.delete(record.id) }
                        menuFor = null
                    })
                    PillButton("Start over", onClick = {
                        scope.launch { library.resetBoard(record.id) }
                        menuFor = null
                    })
                    PillButton("Close", onClick = { menuFor = null }, accent = true)
                }
            }
        }
    }
}

/** The way to make a puzzle from your own photo: always the first tile in the library. */
@Composable
private fun AddPhotoTile(onClick: () -> Unit) {
    val haptics = LocalHaptics.current
    Column(
        Modifier
            .clip(GlassShapes.Small)
            .clickable(role = Role.Button, onClickLabel = "Choose a photo") {
                haptics.play(HapticEvent.TAP)
                onClick()
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(GlassShapes.Small)
                .background(AppConfig.Palette.Accent.copy(alpha = 0.12f))
                .border(1.5.dp, AppConfig.Palette.Accent.copy(alpha = 0.55f), GlassShapes.Small),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.AddPhotoAlternate, null, tint = AppConfig.Palette.Accent, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(10.dp))
                Text("Add a photo", style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "New puzzle",
            style = MaterialTheme.typography.labelLarge,
            color = AppConfig.Palette.OnGlass,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PuzzleTile(library: PuzzleLibrary, record: PuzzleRecord, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptics = LocalHaptics.current
    val thumb by produceState<ImageBitmap?>(null, record.id) { value = library.thumbnail(record.id) }
    Column(
        Modifier
            .clip(GlassShapes.Small)
            .combinedClickable(
                onClick = { haptics.play(HapticEvent.TAP); onClick() },
                onLongClick = { haptics.play(HapticEvent.PICK_UP); onLongClick() },
            )
            .semantics { contentDescription = "Puzzle, ${record.spec.pieceCount} pieces, ${(record.progress * 100).toInt()} percent done" },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(GlassShapes.Small)
                .background(AppConfig.Palette.OnGlass.copy(alpha = 0.06f)),
        ) {
            thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${record.spec.pieceCount}",
                style = MaterialTheme.typography.labelLarge,
                color = AppConfig.Palette.OnGlass,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    record.solved -> "Done · ${formatElapsed(record.elapsedMs)}"
                    record.progress > 0f -> "${(record.progress * 100).toInt()}%"
                    else -> "New"
                },
                style = MaterialTheme.typography.labelMedium,
                color = AppConfig.Palette.OnGlassDim,
            )
        }
        if (!record.solved && record.progress > 0f) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { record.progress },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(3.dp).clip(GlassShapes.Pill),
                color = AppConfig.Palette.Accent,
                trackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.12f),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
    }
}

@Composable
private fun SampleTile(sample: SampleArt.Sample, onClick: () -> Unit) {
    val haptics = LocalHaptics.current
    val thumb by produceState<ImageBitmap?>(null, sample.id) {
        value = withContext(Dispatchers.Default) { SampleArt.render(sample.id, 480, 360) }
    }
    Column(
        Modifier
            .clip(GlassShapes.Small)
            .combinedClickableCompat { haptics.play(HapticEvent.TAP); onClick() },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(GlassShapes.Small)
                .background(AppConfig.Palette.OnGlass.copy(alpha = 0.06f)),
        ) {
            thumb?.let { Image(it, sample.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            sample.title,
            style = MaterialTheme.typography.labelLarge,
            color = AppConfig.Palette.OnGlass,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier = combinedClickable(onClick = onClick)
