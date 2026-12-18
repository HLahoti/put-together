package com.example.puttogether.ui.together

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import com.example.puttogether.image.PictureCodec
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassHost
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassShapes
import com.example.puttogether.ui.glass.GlassTextField
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.home.AppMode
import com.example.puttogether.ui.home.ModeSwitch
import com.example.puttogether.ui.privacy.PhotoConsentNotice
import com.example.puttogether.ui.privacy.rememberPhotoConsent
import com.example.puttogether.ui.theme.TableBackground

@Composable
fun LobbyScreen(
    vm: TogetherViewModel,
    library: PuzzleLibrary,
    codec: PictureCodec,
    settings: UserSettings,
    /** Host this library puzzle as soon as the screen opens (after creating one). */
    hostId: String?,
    /** A code from a room link: filled in, and joined straight away if the player has a name. */
    joinCode: String? = null,
    /** What to do when rooms aren't set up in this build (which config file to add). */
    setupHint: String,
    /** Back to the home screen: the Offline side of the mode switch, and the system back button. */
    onBack: () -> Unit,
    /** Opens the platform's photo picker, for a new puzzle to host. */
    onNewPhoto: () -> Unit,
    onRoom: (String) -> Unit,
    /**
     * A picture shared from another app (Android), to host: opened on the
     * new-puzzle screen as soon as the lobby shows (after the photo notice, the first time).
     */
    openSharedPhoto: (() -> Unit)? = null,
) {
    val table by settings.table.collectAsState()
    val puzzles by library.puzzles.collectAsState()
    var code by rememberSaveable { mutableStateOf(joinCode.orEmpty()) }
    var started by rememberSaveable { mutableStateOf(false) }
    val photoConsent = rememberPhotoConsent(settings)

    LaunchedEffect(hostId, joinCode) {
        if (started || !vm.online.isConfigured) return@LaunchedEffect
        if (hostId != null) {
            started = true
            vm.hostById(library, codec, hostId, onRoom)
        } else if (joinCode != null && settings.playerName.value.isNotBlank()) {
            // A room link from someone who has been here before: no need to ask anything.
            started = true
            vm.join(joinCode, onRoom)
        } else if (openSharedPhoto != null) {
            started = true
            photoConsent.run(openSharedPhoto)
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
                .padding(horizontal = 16.dp, vertical = 10.dp)
                // Room for the mode switch, so the last card can scroll clear of it.
                .padding(bottom = 76.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Same height as the home screen's title bar, so the title sits in the same place.
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Together", style = MaterialTheme.typography.headlineSmall, color = AppConfig.Palette.OnGlass)
            }
            val cardMod = Modifier.fillMaxWidth().widthIn(max = 560.dp)

            if (!vm.online.isConfigured) {
                GlassCard(cardMod) {
                    Text("Rooms aren't set up yet", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
                    Text(
                        setupHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppConfig.Palette.OnGlassDim,
                    )
                }
                return@Column
            }

            NameCard(settings, cardMod)

            JoinCard(code, onCodeChange = { code = it }, onJoin = { vm.join(code, onRoom) }, modifier = cardMod)

            GlassCard(cardMod) {
                GlassLabel("Host a puzzle")
                val hostable = puzzles
                if (hostable.isEmpty()) {
                    Text("Make a puzzle first, or pick a photo.", style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(hostable, key = { it.id }) { record ->
                            HostTile(library, record) {
                                val host = { vm.host(library, codec, record, onRoom) }
                                // Samples are ours; anything else is someone's picture, sent when hosted.
                                if (record.source == "sample") host() else photoConsent.run(host)
                            }
                        }
                    }
                }
                PillButton(
                    "New from a photo",
                    onClick = { photoConsent.run(onNewPhoto) },
                    icon = Icons.Rounded.AddPhotoAlternate,
                )
                Text(
                    "The picture is shared with people in the room and deleted when the room closes. Rooms take up to ${AppConfig.Pieces.MAX_ONLINE} pieces and ${AppConfig.Online.MAX_PLAYERS} players.",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppConfig.Palette.OnGlassFaint,
                )
            }
        }

        // Hidden while the keyboard is up (typing a name or code), where it would cover the fields.
        val keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        if (!keyboardUp) {
            ModeSwitch(
                AppMode.TOGETHER,
                onOffline = onBack,
                onTogether = {},
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            )
        }

        TogetherBusyOverlay(vm)
        PhotoConsentNotice(photoConsent, Modifier.align(Alignment.Center))
    }
}

@Composable
private fun HostTile(library: PuzzleLibrary, record: PuzzleRecord, onClick: () -> Unit) {
    val tooBig = record.spec.pieceCount > AppConfig.Pieces.MAX_ONLINE
    val thumb by produceState<ImageBitmap?>(null, record.id) { value = library.thumbnail(record.id) }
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
