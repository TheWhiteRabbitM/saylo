package io.paritytech.polkadotapp.design.components.badge

import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.HeartSolid
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

@Composable
fun IconBadge(
    modifier: Modifier = Modifier,
    icon: ImageVector
) {
    PolkadotSurface(
        modifier = modifier,
        shape = PolkadotTheme.shapes.full,
        color = PolkadotTheme.colors.bg.accent.copy(alpha = 0.16f)
    ) {
        Box(modifier = Modifier.size(BadgeHeight), contentAlignment = Alignment.Center) {
            NovaIcon(
                modifier = Modifier.size(12.dp),
                imageVector = icon,
                tint = PolkadotTheme.colors.bg.accent
            )
        }
    }
}

@Composable
fun NumberBadge(
    modifier: Modifier = Modifier,
    number: Int
) {
    PolkadotSurface(
        modifier = modifier,
        shape = PolkadotTheme.shapes.full,
        color = PolkadotTheme.colors.bg.accent
    ) {
        Box(
            modifier = Modifier
                .height(BadgeHeight)
                .widthIn(min = BadgeHeight)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            // primaryInverted keeps the count readable on the light night-theme accent, where white falls to ~3:1.
            NovaText(
                text = if (number > MAX_BADGE_NUMBER) "$MAX_BADGE_NUMBER+" else number.toString(),
                style = PolkadotTheme.typography.caption.medium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
                ),
                color = PolkadotTheme.colors.fg.primaryInverted,
                maxLines = 1
            )
        }
    }
}

@Preview(backgroundColor = 0xFF191919, showBackground = true)
@Composable
private fun NumberBadgePreview() {
    PolkadotTheme {
        Row(
            modifier = Modifier.padding(PolkadotTheme.spacings.medium),
            horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NumberBadge(number = 1)
            NumberBadge(number = 12)
            NumberBadge(number = 999)
            IconBadge(icon = NovaIcons.HeartSolid)
        }
    }
}

private val BadgeHeight = 20.dp
private const val MAX_BADGE_NUMBER = 99
