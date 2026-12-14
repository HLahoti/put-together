package com.example.puttogether.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.puttogether.config.AppConfig
import com.example.puttogether.data.GlassMode
import com.example.puttogether.haptics.HapticEvent
import com.example.puttogether.haptics.Haptics
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

/**
 * How glass is drawn on this device. Chosen once from the setting and what
 * the device can do; every glass component reads it from [LocalGlassTier].
 * Ordered best first.
 */
enum class GlassTier {
    /** Blur, refraction and vibrancy (Android 13+). */
    LIQUID,

    /** Blur and vibrancy (Android 12). */
    FROSTED,

    /** Translucent gradient and rim, no blur (older phones, or "Reduce transparency"). */
    TINTED,
}

/** The tier the setting asks for, but no better than [best], the most this device can draw. */
fun glassTierFor(mode: GlassMode, best: GlassTier): GlassTier {
    val wanted = when (mode) {
        GlassMode.SOLID -> GlassTier.TINTED
        GlassMode.FROSTED -> GlassTier.FROSTED
        GlassMode.AUTO -> GlassTier.LIQUID
    }
    return if (wanted.ordinal < best.ordinal) best else wanted
}

val LocalGlassTier = compositionLocalOf { GlassTier.TINTED }
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }
val LocalHaptics = staticCompositionLocalOf<Haptics> { Haptics.None }

object GlassShapes {
    val Pill: Shape = Capsule()
    val Card: Shape = RoundedRectangle(AppConfig.Glass.CARD_RADIUS)
    val Small: Shape = RoundedRectangle(16.dp)
}

/**
 * A screen with glass. [background] is what the glass blurs and bends (the
 * board, the photo, the library grid); [content] floats on top of it.
 * Glass must never sit inside [background].
 */
@Composable
fun GlassHost(
    modifier: Modifier = Modifier,
    background: @Composable (Modifier) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    Box(modifier.fillMaxSize()) {
        background(Modifier.fillMaxSize().layerBackdrop(backdrop))
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

/** Draws this element as glass in [shape], according to the current tier. */
@Composable
fun Modifier.glass(shape: Shape, strong: Boolean = false): Modifier {
    val tier = LocalGlassTier.current
    val backdrop = LocalGlassBackdrop.current
    if (tier == GlassTier.TINTED || backdrop == null) {
        return this
            .clip(shape)
            .background(Brush.verticalGradient(listOf(AppConfig.Glass.SOLID_TOP, AppConfig.Glass.SOLID_BOTTOM)))
            .border(1.dp, AppConfig.Glass.SOLID_BORDER, shape)
    }
    val tint = if (strong) AppConfig.Glass.TINT_STRONG else AppConfig.Glass.TINT
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(AppConfig.Glass.BLUR.toPx())
            if (tier == GlassTier.LIQUID) lens(AppConfig.Glass.LENS_HEIGHT.toPx(), AppConfig.Glass.LENS_AMOUNT.toPx())
        },
        onDrawSurface = { drawRect(tint) },
    )
}

/** A glass panel with light content colour. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = GlassShapes.Card,
    strong: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(shape, strong)) {
        CompositionLocalProvider(LocalContentColor provides AppConfig.Palette.OnGlass) { content() }
    }
}

/** A glass card holding a column of controls. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(modifier, GlassShapes.Card, strong = true) {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

/** A horizontal glass capsule, for toolbars. */
@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    GlassSurface(modifier.heightIn(min = AppConfig.Glass.PILL_HEIGHT), GlassShapes.Pill) {
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp).align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/** A round icon button. Used on its own it is glass; inside a [GlassPill] pass glass = false. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glass: Boolean = true,
    enabled: Boolean = true,
    size: Dp = 48.dp,
) {
    val haptics = LocalHaptics.current
    val inner = Modifier
        .size(size)
        .clip(GlassShapes.Pill)
        .clickable(
            enabled = enabled,
            role = Role.Button,
            onClickLabel = contentDescription,
            interactionSource = remember { MutableInteractionSource() },
            indication = androidx.compose.material3.ripple(),
        ) {
            haptics.play(HapticEvent.TAP)
            onClick()
        }
    val content = @Composable {
        Box(inner.alpha(if (enabled) 1f else 0.4f), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription, tint = AppConfig.Palette.OnGlass, modifier = Modifier.size(22.dp))
        }
    }
    if (glass) {
        GlassSurface(modifier.size(size), GlassShapes.Pill) { content() }
    } else {
        Box(modifier) { content() }
    }
}

/** A text button inside a pill or card. [accent] fills it with the accent colour. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Boolean = false,
    enabled: Boolean = true,
) {
    val haptics = LocalHaptics.current
    val shape = GlassShapes.Pill
    val fg = if (accent) AppConfig.Palette.OnAccent else AppConfig.Palette.OnGlass
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(if (accent) Modifier.background(AppConfig.Palette.Accent) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.play(HapticEvent.TAP)
                onClick()
            }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/**
 * One option in a mode switch (Offline / Together). The selected option is
 * where you are, not something to press, so it gets a quiet highlight rather
 * than the accent colour that marks actions.
 */
@Composable
fun GlassTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val haptics = LocalHaptics.current
    val fg = if (selected) AppConfig.Palette.OnGlass else AppConfig.Palette.OnGlassDim
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(GlassShapes.Pill)
            .then(if (selected) Modifier.background(AppConfig.Palette.OnGlass.copy(alpha = 0.16f)) else Modifier)
            .selectable(selected = selected, role = Role.Tab) {
                if (!selected) {
                    haptics.play(HapticEvent.TAP)
                    onClick()
                }
            }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** A selectable chip. */
@Composable
fun GlassChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHaptics.current
    Box(
        modifier
            .heightIn(min = 34.dp)
            .clip(GlassShapes.Pill)
            .background(if (selected) AppConfig.Palette.Accent else AppConfig.Palette.OnGlass.copy(alpha = 0.08f))
            .clickable(role = Role.RadioButton) {
                haptics.play(HapticEvent.TAP)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) AppConfig.Palette.OnAccent else AppConfig.Palette.OnGlass,
        )
    }
}

/**
 * A row of buttons, right-aligned like a dialog's actions. When they don't all
 * fit (narrow phones, large system text), they move onto a new line rather
 * than being squeezed until their labels are cut off.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionRow(
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
    content: @Composable () -> Unit,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, alignment),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** A set of chips that wraps onto more lines instead of clipping. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

/** A labelled slider with the value shown on the right. */
@Composable
fun GlassSlider(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = AppConfig.Palette.OnGlassDim)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(
                thumbColor = AppConfig.Palette.OnGlass,
                activeTrackColor = AppConfig.Palette.Accent,
                inactiveTrackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.16f),
                activeTickColor = AppConfig.Palette.OnAccent.copy(alpha = 0.4f),
                inactiveTickColor = AppConfig.Palette.OnGlass.copy(alpha = 0.3f),
            ),
        )
    }
}

/** A row with a label and a switch. */
@Composable
fun GlassSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
    val haptics = LocalHaptics.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(GlassShapes.Small)
            .clickable(role = Role.Switch) {
                haptics.play(HapticEvent.TAP)
                onCheckedChange(!checked)
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = AppConfig.Palette.OnGlass)
            if (hint != null) Text(hint, style = MaterialTheme.typography.labelMedium, color = AppConfig.Palette.OnGlassDim)
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.play(HapticEvent.TAP)
                onCheckedChange(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = AppConfig.Palette.OnAccent,
                checkedTrackColor = AppConfig.Palette.Accent,
                uncheckedThumbColor = AppConfig.Palette.OnGlassDim,
                uncheckedTrackColor = AppConfig.Palette.OnGlass.copy(alpha = 0.12f),
                uncheckedBorderColor = AppConfig.Palette.OnGlass.copy(alpha = 0.2f),
            ),
        )
    }
}

/** A single-line text field on glass. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
) {
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        visualTransformation = visualTransformation,
        textStyle = textStyle.copy(color = AppConfig.Palette.OnGlass),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(AppConfig.Palette.Accent),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(GlassShapes.Small)
                    .background(AppConfig.Palette.OnGlass.copy(alpha = 0.08f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Text(placeholder, style = textStyle, color = AppConfig.Palette.OnGlassFaint)
                inner()
            }
        },
    )
}

/** Section label inside a card. */
@Composable
fun GlassLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = AppConfig.Palette.OnGlassFaint, modifier = modifier)
}
