package io.paritytech.polkadotapp.design.components.brand

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

/** The SayLo speech lock (shackle + bubble-shaped body with the keyhole cut out), single colour, tinted by the caller. */
val SayLoMark: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "SayLoMark",
        defaultWidth = 56.dp,
        defaultHeight = 72.dp,
        viewportWidth = 56f,
        viewportHeight = 72f
    ).addGroup(translationX = -26f, translationY = -20f)
        .addPath(
            pathData = addPathNodes("M41,50 L41,38 A13,13 0 0 1 67,38 L67,50"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 8f,
            strokeLineCap = StrokeCap.Butt
        )
        .addPath(
            pathData = addPathNodes(
                "M39,46 L69,46 A9,9 0 0 1 78,55 L78,67 A9,9 0 0 1 69,76 L50,76 L35,88 L37,75.77 A9,9 0 0 1 30,67 " +
                    "L30,55 A9,9 0 0 1 39,46 Z M50.8,69 L52.2,62.23 A4.6,4.6 0 1 1 55.8,62.23 L57.2,69 Z"
            ),
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd
        )
        .clearGroup()
        .build()
}

/** Mark plus the "SayLo" word, for places that used to show the Polkadot wordmark. */
@Composable
fun SayLoLogo(
    modifier: Modifier = Modifier,
    markHeight: Dp = 32.dp,
    tint: Color = PolkadotTheme.colors.fg.primary,
    markTint: Color = PolkadotTheme.colors.bg.accent,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(markHeight / 4)
    ) {
        Icon(
            modifier = Modifier.size(width = markHeight * 56f / 72f, height = markHeight),
            imageVector = SayLoMark,
            contentDescription = null,
            tint = markTint
        )
        NovaText(
            text = "SayLo",
            color = tint,
            style = PolkadotTheme.typography.headline.small.copy(fontSize = (markHeight.value * 0.8f).sp)
        )
    }
}
