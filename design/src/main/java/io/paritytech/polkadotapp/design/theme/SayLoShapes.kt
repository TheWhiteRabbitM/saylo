package io.paritytech.polkadotapp.design.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.designsystem.radii.PolkadotRadii
import io.paritytech.polkadotapp.designsystem.shapes.PolkadotShapes

/**
 * SayLo radius scale, after the SkayGo rule "controls 8, cards 16, sheets 24+": the small steps are
 * unchanged so controls keep their shape, while cards, bubbles and sheets get softer.
 */
class SayLoRadii : PolkadotRadii() {
    override val zero: Dp = 0.dp
    override val extraTiny: Dp = 2.dp
    override val tiny: Dp = 4.dp
    override val extraSmall: Dp = 6.dp
    override val small: Dp = 8.dp
    override val smallIncreased: Dp = 10.dp
    override val extraMedium: Dp = 14.dp
    override val medium: Dp = 16.dp
    override val mediumIncreased: Dp = 18.dp
    override val large: Dp = 28.dp
    override val extraLarge: Dp = 36.dp
}

class SayLoShapes(radii: PolkadotRadii) : PolkadotShapes() {
    override val zero: Shape = RoundedCornerShape(radii.zero)
    override val extraTiny: Shape = RoundedCornerShape(radii.extraTiny)
    override val tiny: Shape = RoundedCornerShape(radii.tiny)
    override val extraSmall: Shape = RoundedCornerShape(radii.extraSmall)
    override val small: Shape = RoundedCornerShape(radii.small)
    override val smallIncreased: Shape = RoundedCornerShape(radii.smallIncreased)
    override val extraMedium: Shape = RoundedCornerShape(radii.extraMedium)
    override val medium: Shape = RoundedCornerShape(radii.medium)
    override val mediumIncreased: Shape = RoundedCornerShape(radii.mediumIncreased)
    override val large: Shape = RoundedCornerShape(radii.large)
    override val extraLarge: Shape = RoundedCornerShape(radii.extraLarge)
    override val full: Shape = CircleShape
}
