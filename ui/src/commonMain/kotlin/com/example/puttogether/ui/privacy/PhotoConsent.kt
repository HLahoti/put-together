package com.example.puttogether.ui.privacy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.UserSettings
import com.example.puttogether.platform.PlatformBackHandler
import com.example.puttogether.ui.glass.ActionRow
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.PillButton

/**
 * Asks once, before the player's first photo, whether their photos may be sent
 * to the rooms backend when they host. Wrap anything that brings in a photo,
 * or sends one, in [run]: it goes ahead at once if the player has agreed, and
 * otherwise shows [PhotoConsentNotice] first and goes ahead only on "I agree".
 */
@Stable
class PhotoConsent(private val settings: UserSettings) {

    /** What runs once the player agrees; non-null while the notice is showing. */
    var pending: (() -> Unit)? by mutableStateOf(null)
        private set

    fun run(action: () -> Unit) {
        if (settings.photoConsent.value) action() else pending = action
    }

    /**
     * Runs [action] straight away, called from the "I agree" click itself: the
     * browser opens its file picker only from inside a click.
     */
    fun agree() {
        settings.setPhotoConsent(true)
        val action = pending
        pending = null
        action?.invoke()
    }

    fun cancel() {
        pending = null
    }
}

@Composable
fun rememberPhotoConsent(settings: UserSettings): PhotoConsent = remember(settings) { PhotoConsent(settings) }

/** The notice itself, shown while [consent] is waiting for an answer. Place it centred over the screen. */
@Composable
fun PhotoConsentNotice(consent: PhotoConsent, modifier: Modifier = Modifier) {
    PlatformBackHandler(enabled = consent.pending != null) { consent.cancel() }
    AnimatedVisibility(consent.pending != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        GlassCard(Modifier.widthIn(max = 380.dp).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PrivacyTip, null, tint = AppConfig.Palette.Accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text("Your photos and privacy", style = MaterialTheme.typography.titleMedium, color = AppConfig.Palette.OnGlass)
            }
            Text(PhotoConsentText.STAYS, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
            Text(PhotoConsentText.SENT, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlassDim)
            Text(PhotoConsentText.QUESTION, style = MaterialTheme.typography.bodyMedium, color = AppConfig.Palette.OnGlass)
            ActionRow(Modifier) {
                PillButton("Cancel", onClick = consent::cancel)
                PillButton("I agree", onClick = consent::agree, accent = true)
            }
        }
    }
}

/** The notice's wording, in one place so it can be reviewed (and quoted in the docs). */
object PhotoConsentText {
    const val STAYS = "When you play on your own, your photos stay on this device."

    const val SENT = "When you host a room, the puzzle's picture is sent to Put Together's server " +
        "(Google Firebase) so the people in your room can play it. It's only used for playing that " +
        "puzzle together, never for anything else, and it's deleted when the room closes."

    const val QUESTION = "Do you agree to your photos being sent to the server for multiplayer rooms?"
}
