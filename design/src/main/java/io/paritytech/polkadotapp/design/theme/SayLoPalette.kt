package io.paritytech.polkadotapp.design.theme

import androidx.compose.ui.graphics.Color
import io.paritytech.polkadotapp.designsystem.colors.PolkadotColorsPalette
import io.paritytech.polkadotapp.designsystem.themes.PolkadotAppTheme

/**
 * SayLo brand colours. Following the SkayGo system: one accent (SayLo blue), one family of cool greys
 * (navy diluted toward white) and status colours only for status. Cyan stays in the logo.
 */
object SayLoColors {
    val Ink = Color(0xFF0B0F1E)
    val Navy900 = Color(0xFF141A30)
    val Navy850 = Color(0xFF1B2240)
    val Navy800 = Color(0xFF252D4E)
    val Navy700 = Color(0xFF36406A)
    val Slate600 = Color(0xFF4A5478)
    val Slate500 = Color(0xFF5C6789)
    val Slate400 = Color(0xFF8E99BB)
    val Slate300 = Color(0xFFB8C2DE)
    val Slate200 = Color(0xFFC5CFEA)
    val Slate150 = Color(0xFFDCE3F5)
    val Slate100 = Color(0xFFE3E9F7)
    val Mist = Color(0xFFEEF2FF)
    val Snow = Color(0xFFF5F8FF)
    val Blue = Color(0xFF5B8CFF)
    val BlueHover = Color(0xFF4A7BF7)
    val BlueLight = Color(0xFF78A9FF)
    val BlueDeep = Color(0xFF1E40D8)
    val BlueDeepHover = Color(0xFF1A36B8)
    val Cyan = Color(0xFF22C3E6)
}

fun PolkadotAppTheme.sayLoColors(): PolkadotColorsPalette {
    val base = colors()
    return when (this) {
        PolkadotAppTheme.BerlinNight -> SayLoNightPalette(base)
        PolkadotAppTheme.BerlinDay -> SayLoDayPalette(base)
        else -> base
    }
}

private class SayLoNightPalette(base: PolkadotColorsPalette) : PolkadotColorsPalette() {
    override val avatar = base.avatar
    override val bg = base.bg.copy(
        accent = SayLoColors.Blue,
        action = base.bg.action.copy(
            active = SayLoColors.Navy700,
            disabled = SayLoColors.Navy800,
            primary = SayLoColors.Blue,
            primaryHover = SayLoColors.BlueHover,
            primaryInverted = SayLoColors.Ink,
            primaryInvertedHover = SayLoColors.Navy850,
            secondary = SayLoColors.Navy700,
            secondaryHover = SayLoColors.Navy800,
            secondaryInverted = SayLoColors.Slate150,
            secondaryInvertedHover = SayLoColors.Slate200,
            tertiary = SayLoColors.Navy800,
            tertiaryHover = SayLoColors.Navy700,
            tertiaryInverted = SayLoColors.Mist,
            tertiaryInvertedHover = SayLoColors.Slate150
        ),
        illustration = base.bg.illustration.copy(
            dark = SayLoColors.Slate150,
            darkMuted = SayLoColors.Slate600,
            light = SayLoColors.Navy900,
            lightMuted = SayLoColors.Slate600
        ),
        selection = base.bg.selection.copy(
            containerActive = SayLoColors.Navy800,
            containerActiveInverted = SayLoColors.Slate100,
            containerHover = SayLoColors.Navy850,
            containerHoverInverted = SayLoColors.Snow
        ),
        surface = base.bg.surface.copy(
            container = SayLoColors.Navy900,
            containerInverted = SayLoColors.Snow,
            main = SayLoColors.Ink,
            nested = SayLoColors.Navy850,
            nestedInverted = SayLoColors.Slate100,
            overlay = SayLoColors.Ink.copy(alpha = 0.64f)
        )
    )
    override val fg = base.fg.copy(
        disabled = SayLoColors.Slate600,
        link = SayLoColors.Blue,
        linkHover = SayLoColors.BlueLight,
        primary = SayLoColors.Mist,
        primaryInverted = SayLoColors.Ink,
        secondary = SayLoColors.Slate300,
        secondaryHover = SayLoColors.Slate150,
        secondaryInverted = SayLoColors.Slate600,
        secondaryInvertedHover = SayLoColors.Ink,
        tertiary = SayLoColors.Slate400,
        tertiaryInverted = SayLoColors.Slate500
    )
    override val focus = base.focus.copy(ring = SayLoColors.Blue.copy(alpha = 0.4f))
    override val gradient = base.gradient.copy(
        navigationOverlayEnd = SayLoColors.Ink.copy(alpha = 0f),
        navigationOverlayStart = SayLoColors.Ink.copy(alpha = 0.8f)
    )
    override val shadow = base.shadow.copy(
        medium = Color(0xFF02040C).copy(alpha = 0.56f),
        soft = Color(0xFF02040C).copy(alpha = 0.32f)
    )
    override val stroke = base.stroke.copy(
        cutout = SayLoColors.Ink,
        primary = SayLoColors.Navy850,
        primaryInverted = SayLoColors.Slate150,
        secondary = SayLoColors.Navy700,
        tertiary = SayLoColors.Slate400
    )
}

private class SayLoDayPalette(base: PolkadotColorsPalette) : PolkadotColorsPalette() {
    override val avatar = base.avatar
    override val bg = base.bg.copy(
        accent = SayLoColors.BlueDeep,
        action = base.bg.action.copy(
            primary = SayLoColors.BlueDeep,
            primaryHover = SayLoColors.BlueDeepHover,
            primaryInverted = SayLoColors.Snow,
            secondary = SayLoColors.Slate100,
            secondaryHover = SayLoColors.Slate150,
            tertiary = SayLoColors.Mist,
            tertiaryHover = SayLoColors.Slate100
        ),
        selection = base.bg.selection.copy(
            containerActive = SayLoColors.Slate100,
            containerHover = SayLoColors.Mist
        ),
        surface = base.bg.surface.copy(
            container = SayLoColors.Mist,
            main = SayLoColors.Snow,
            nested = SayLoColors.Slate100,
            containerInverted = SayLoColors.Ink,
            nestedInverted = SayLoColors.Navy850
        )
    )
    override val fg = base.fg.copy(
        link = SayLoColors.BlueDeep,
        linkHover = SayLoColors.BlueDeepHover,
        primary = SayLoColors.Ink,
        secondary = SayLoColors.Slate600,
        tertiary = SayLoColors.Slate500
    )
    override val focus = base.focus.copy(ring = SayLoColors.BlueDeep.copy(alpha = 0.24f))
    override val gradient = base.gradient
    override val shadow = base.shadow
    override val stroke = base.stroke.copy(
        primary = SayLoColors.Slate100,
        secondary = SayLoColors.Slate150
    )
}
