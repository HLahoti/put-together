package com.example.puttogether.ui.together

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.data.PuzzleLibrary
import com.example.puttogether.data.PuzzleRecord
import com.example.puttogether.data.UserSettings
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassIconButton
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassTextField
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.theme.TableBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LobbyScreen(
    vm: TogetherViewModel,
    library: PuzzleLibrary,
    settings: UserSettings,
    /** Host this library puzzle as soon as the screen opens (after creating one). */
    hostId: String?,
    onBack: () -> Unit,
    onNewPhoto: (android.net.Uri) -> Unit,
    onRoom: (String) -> Unit,
) {
    val table by settings.table.collectAsState()
    val name by settings.playerName.collectAsState()
    val puzzles by library.puzzles.collectAsState()
    var code by rememberSaveable { mutableStateOf("") }
    var started by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onNewPhoto(uri)
    }

    LaunchedEffect(hostId) {
        if (hostId != null && !started) {
            started = true
            vm.hostById(hostId, onRoom)
        }
    }

    GlassHost(background = { mod -> TableBackground(table, mod) }) {
        Column(
            Modifier
                .fillMaxSize()
                // Bars outside the scroll, so content never slides under the status bar.
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                Text("Together", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
            }
            val cardMod = Modifier.fillMaxWidth().widthIn(max = 560.dp)

            if (!vm.online.isConfigured) {
                GlassCard(cardMod) {
                    Text("Rooms aren't set up yet", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                    Text(
                        "Together needs a free Firebase project. Add its google-services.json to the app folder and rebuild; SETUP.md has the steps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppConfig.Palette.OnGlassDim,
                    )
                }
                return@Column
            }

            GlassCard(cardMod) {
                GlassLabel("Your name")
                GlassTextField(
                    value = name,
                    onValueChange = settings::setPlayerName,
                    placeholder = "Player",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                )
            }

            GlassCard(cardMod) {
                GlassLabel("Join a friend")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassTextField(
                        value = code,
                        onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(RoomCodes.LENGTH) },
                        placeholder = "CODE",
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { vm.join(code, onRoom) }),
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
                    )
                    PillButton("Join", onClick = { vm.join(code, onRoom) }, accent = true, enabled = code.length == RoomCodes.LENGTH)
                }
            }

            GlassCard(cardMod) {
                GlassLabel("Host a puzzle")
                val hostable = puzzles
                if (hostable.isEmpty()) {
                    Text("Make a puzzle first, or pick a photo.", style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(hostable, key = { it.id }) { record ->
                            HostTile(library, record) { vm.host(record, onRoom) }
                        }
                    }
                }
                PillButton(
                    "New from a photo",
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    icon = Icons.Rounded.AddPhotoAlternate,
                )
                Text(
                    "The picture is shared with people in the room and deleted when the room closes. Rooms take up to ${AppConfig.Pieces.MAX_ONLINE} pieces and ${AppConfig.Online.MAX_PLAYERS} players.",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppConfig.Palette.OnGlassFaint,
                )
            }
        }

        val busy = vm.busy
        val error = vm.error
        if (busy != null || error != null) {
            Box(Modifier.fillMaxSize().background(AppConfig.Glass.TINT), contentAlignment = Alignment.Center) {
                GlassCard(Modifier.widthIn(max = 340.dp).padding(24.dp)) {
                    if (busy != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            CircularProgressIndicator(
                                progress = { vm.progress.coerceIn(0.03f, 1f) },
                                modifier = Modifier.size(28.dp),
                                color = AppConfig.Palette.Accent,
                                trackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.15f),
                                strokeWidth = 3.dp,
                            )
                            Text(busy, style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                        }
                        PillButton("Cancel", onClick = vm::cancel)
                    } else if (error != null) {
                        Text(error, style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass, textAlign = TextAlign.Start)
                        PillButton("OK", onClick = vm::clearError, accent = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun HostTile(library: PuzzleLibrary, record: PuzzleRecord, onClick: () -> Unit) {
    val tooBig = record.spec.pieceCount > AppConfig.Pieces.MAX_ONLINE
    val thumb by produceState<ImageBitmap?>(null, record.id) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(library.thumbnailFile(record.id).path)?.asImageBitmap() }
    }
    Column(
        Modifier
            .clip(GlassShapes.Small)
            .alpha(if (tooBig) 0.4f else 1f)
            .clickable(enabled = !tooBig, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(96.dp).clip(GlassShapes.Small).background(AppConfig.Palette.OnGlass.copy(alpha = 0.06f))) {
            thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.size(4.dp))
        Text(
            if (tooBig) "Too many" else "${record.spec.pieceCount}",
            style = MaterialTheme.typography.labelMedium,
            color = AppConfig.Palette.OnGlassDim,
        )
    }
}
