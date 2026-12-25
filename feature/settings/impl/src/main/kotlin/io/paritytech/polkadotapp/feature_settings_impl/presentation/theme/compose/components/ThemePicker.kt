package io.paritytech.polkadotapp.feature_settings_impl.presentation.theme.compose.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.design.theme.sayLoColors
import io.paritytech.polkadotapp.designsystem.colors.PolkadotColorsPalette
import io.paritytech.polkadotapp.designsystem.themes.PolkadotAppTheme
import io.paritytech.polkadotapp.feature_settings_impl.presentation.theme.displayName
import kotlinx.collections.immutable.ImmutableList

private val CardRadius = 24.dp
private val PreviewRadius = 16.dp
private val RadioSize = 22.dp

@Composable
internal fun ThemePicker(
    themes: ImmutableList<PolkadotAppTheme>,
    selectedTheme: PolkadotAppTheme,
    onThemeSelected: (PolkadotAppTheme, Offset) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large),
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.medium)
    ) {
        themes.fastForEach { theme ->
            ThemeCard(
                modifier = Modifier.weight(1f),
                theme = theme,
                isSelected = theme == selectedTheme,
                onThemeSelected = onThemeSelected
            )
        }
    }
}

@Composable
private fun ThemeCard(
    modifier: Modifier,
    theme: PolkadotAppTheme,
    isSelected: Boolean,
    onThemeSelected: (PolkadotAppTheme, Offset) -> Unit
) {
    val palette = remember(theme) { theme.sayLoColors() }
    var centerInRoot by remember { mutableStateOf(Offset.Zero) }
    val borderColor by animateColorAsState(
        if (isSelected) PolkadotTheme.colors.bg.accent else PolkadotTheme.colors.stroke.primary,
        label = "themeCardBorder"
    )
    val borderWidth by animateDpAsState(if (isSelected) 2.dp else 1.dp, label = "themeCardBorderWidth")

    Column(
        modifier = modifier
            .onGloballyPositioned { centerInRoot = it.boundsInRoot().center }
            .clip(RoundedCornerShape(CardRadius))
            .background(PolkadotTheme.colors.bg.surface.container)
            .border(borderWidth, borderColor, RoundedCornerShape(CardRadius))
            .clickable(role = Role.RadioButton) { onThemeSelected(theme, centerInRoot) }
            .padding(PolkadotTheme.spacings.small)
    ) {
        ThemePreview(palette)

        VerticalSpacer { small }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.extraTiny),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NovaText(
                modifier = Modifier.weight(1f),
                text = theme.displayName(),
                style = PolkadotTheme.typography.title.small,
                color = PolkadotTheme.colors.fg.primary,
                maxLines = 1
            )
            Radio(isSelected)
        }
    }
}

@Composable
private fun ThemePreview(palette: PolkadotColorsPalette) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.95f)
            .clip(RoundedCornerShape(PreviewRadius))
            .background(palette.bg.surface.main)
            .border(1.dp, palette.stroke.primary, RoundedCornerShape(PreviewRadius))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(palette.bg.accent))
            Box(
                Modifier
                    .padding(start = 6.dp)
                    .size(width = 42.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(palette.fg.primary.copy(alpha = 0.7f))
            )
        }
        VerticalSpacer { extraTiny }
        Bubble(palette.bg.surface.container, widthFraction = 0.62f, alignEnd = false)
        Bubble(palette.bg.accent, widthFraction = 0.5f, alignEnd = true)
        Bubble(palette.bg.surface.container, widthFraction = 0.42f, alignEnd = false)
        Bubble(palette.bg.accent, widthFraction = 0.66f, alignEnd = true)
    }
}

@Composable
private fun Bubble(color: Color, widthFraction: Float, alignEnd: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        Box(
            Modifier
                .fillMaxWidth(widthFraction)
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(color)
        )
    }
}

@Composable
private fun Radio(isSelected: Boolean) {
    val accent = PolkadotTheme.colors.bg.accent
    Box(
        modifier = Modifier
            .size(RadioSize)
            .clip(CircleShape)
            .border(2.dp, if (isSelected) accent else PolkadotTheme.colors.stroke.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
        }
    }
}
