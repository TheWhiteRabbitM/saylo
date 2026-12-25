@file:OptIn(ExperimentalTextApi::class)

package io.paritytech.polkadotapp.design.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.paritytech.polkadotapp.design.R
import io.paritytech.polkadotapp.designsystem.typography.PolkadotDefaultTypography
import io.paritytech.polkadotapp.designsystem.typography.PolkadotFontFamilies
import io.paritytech.polkadotapp.designsystem.typography.PolkadotTypography

object SayLoFontFamilies {
    val jakarta = FontFamily(
        jakartaWeight(FontWeight.Light),
        jakartaWeight(FontWeight.Normal),
        jakartaWeight(FontWeight.Medium),
        jakartaWeight(FontWeight.SemiBold),
        jakartaWeight(FontWeight.Bold),
        jakartaWeight(FontWeight.ExtraBold)
    )

    private fun jakartaWeight(weight: FontWeight) = Font(
        R.font.plus_jakarta_sans_variable,
        weight,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
    )
}

/**
 * SayLo type scale: one family (Plus Jakarta Sans, the SkayGo brand font) for every role, with the
 * Polkadot sizes kept so layouts do not reflow. Display and headline go one step heavier with tighter
 * tracking; monospace (addresses, codes) stays Martian Mono.
 */
class SayLoTypography(base: PolkadotTypography = PolkadotDefaultTypography()) : PolkadotTypography() {
    override val display = base.display.run {
        copy(small = small.heading(), medium = medium.heading(), large = large.heading(), extraLarge = extraLarge.heading())
    }
    override val headline = base.headline.run {
        copy(small = small.heading(), medium = medium.heading(), large = large.heading())
    }
    override val title = base.title.run {
        copy(
            tiny = tiny.sayLo(),
            small = small.sayLo(),
            medium = medium.sayLo(),
            large = large.sayLo(),
            extraLarge = extraLarge.sayLo(),
            mediumEmphasized = mediumEmphasized.sayLo(),
            smallEmphasized = smallEmphasized.sayLo(),
            tinyEmphasized = tinyEmphasized.sayLo()
        )
    }
    override val body = base.body.run {
        copy(
            small = small.sayLo(),
            medium = medium.sayLo(),
            large = large.sayLo(),
            largeEmphasized = largeEmphasized.sayLo(),
            mediumEmphasized = mediumEmphasized.sayLo(),
            smallEmphasized = smallEmphasized.sayLo()
        )
    }
    override val paragraph = base.paragraph.run {
        copy(small = small.sayLo(), medium = medium.sayLo(), large = large.sayLo())
    }
    override val label = base.label.run {
        copy(
            small = small.sayLo(),
            medium = medium.sayLo(),
            mediumEmphasized = mediumEmphasized.sayLo(),
            smallEmphasized = smallEmphasized.sayLo()
        )
    }
    override val emoji = base.emoji
    override val code = base.code
    override val caption = base.caption.run {
        copy(small = small.sayLo(), medium = medium.sayLo())
    }
    override val smallCaps = base.smallCaps.run {
        copy(headlineMedium = headlineMedium.heading(), displaySmall = displaySmall.heading())
    }
}

private fun TextStyle.sayLo(): TextStyle {
    if (fontFamily == PolkadotFontFamilies.martianMono || fontFamily == PolkadotFontFamilies.cashLogo) return this
    return copy(fontFamily = SayLoFontFamilies.jakarta)
}

private fun TextStyle.heading(): TextStyle {
    val heavier = if ((fontWeight ?: FontWeight.Normal) >= FontWeight.Bold) FontWeight.ExtraBold else FontWeight.Bold
    val tracking = if (letterSpacing.isSp && letterSpacing.value < 0f) letterSpacing else (-0.2).sp
    return sayLo().copy(fontWeight = heavier, letterSpacing = tracking)
}
