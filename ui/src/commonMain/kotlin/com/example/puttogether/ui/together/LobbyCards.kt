package com.example.puttogether.ui.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.core.online.RoomCodes
import com.example.puttogether.data.UserSettings
import com.example.puttogether.ui.glass.GlassCard
import com.example.puttogether.ui.glass.GlassLabel
import com.example.puttogether.ui.glass.GlassTextField
import com.example.puttogether.ui.glass.PillButton
import com.example.puttogether.ui.theme.LocalAppFonts

// Lobby pieces shared by the Android lobby and the browser's join page.

/** The player's name, shown to others in a room. */
@Composable
fun NameCard(settings: UserSettings, modifier: Modifier = Modifier) {
    val name by settings.playerName.collectAsState()
    GlassCard(modifier) {
        GlassLabel("Your name")
        GlassTextField(
            value = name,
            onValueChange = settings::setPlayerName,
            placeholder = "Player",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )
    }
}

/** A room code box and a Join button. */
@Composable
fun JoinCard(code: String, onCodeChange: (String) -> Unit, onJoin: () -> Unit, modifier: Modifier = Modifier) {
    GlassCard(modifier) {
        GlassLabel("Join a friend")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(
                value = code,
                // Kept as typed and only shown in capitals (join() normalizes it): a field
                // that rewrites what the keyboard just typed can fight the keyboard over it,
                // which scrambled letters in a browser.
                onValueChange = { onCodeChange(it.filter { c -> c.isLetterOrDigit() }.take(RoomCodes.LENGTH)) },
                visualTransformation = UppercaseTransformation,
                placeholder = "CODE",
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onJoin() }),
                textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = LocalAppFonts.current.code, letterSpacing = 4.sp),
            )
            PillButton("Join", onClick = onJoin, accent = true, enabled = code.length == RoomCodes.LENGTH)
        }
    }
}

/** While joining or hosting: progress and Cancel; after a failure: the message and OK. */
@Composable
fun BoxScope.TogetherBusyOverlay(vm: TogetherViewModel) {
    val busy = vm.busy
    val error = vm.error
    if (busy == null && error == null) return
    Box(Modifier.matchParentSize().background(AppConfig.Glass.TINT), contentAlignment = Alignment.Center) {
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

/** Shows text in capitals; same length, so the cursor maps one to one. */
private object UppercaseTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString) = TransformedText(AnnotatedString(text.text.uppercase()), OffsetMapping.Identity)
}
