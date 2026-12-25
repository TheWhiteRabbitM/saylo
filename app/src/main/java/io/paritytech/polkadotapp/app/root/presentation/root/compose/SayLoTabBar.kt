package io.paritytech.polkadotapp.app.root.presentation.root.compose

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

private val BarHeight = 64.dp
private val BarInset = 6.dp
private val BarElevation = 14.dp
private const val TabAnimationMillis = 220
private val TabIconSize = 22.dp
private val WarningDotSize = 11.dp
private val LabelMinFontSize = 9.sp

class SayLoTabItem(
    val key: Any,
    val icon: ImageVector,
    val title: String,
    val selected: Boolean,
    val warning: Boolean,
    val onClick: () -> Unit,
)

/**
 * SayLo floating bottom bar: a capsule that hovers over the content, with one pill that slides to the selected
 * item. It pads itself for the system navigation bar.
 */
@Composable
fun SayLoTabBar(
    modifier: Modifier,
    items: List<SayLoTabItem>,
) {
    val colors = PolkadotTheme.colors
    val selectedIndex = items.indexOfFirst { it.selected }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = PolkadotTheme.spacings.medium, vertical = PolkadotTheme.spacings.small),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .shadow(elevation = BarElevation, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(colors.bg.surface.container.copy(alpha = 0.97f))
                .border(1.dp, colors.stroke.primary.copy(alpha = 0.6f), CircleShape)
                .padding(BarInset),
        ) {
            val itemWidth = maxWidth / items.size.coerceAtLeast(1)
            val pillOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex.coerceAtLeast(0),
                animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                label = "tabPillOffset",
            )
            val pillAlpha by animateFloatAsState(
                targetValue = if (selectedIndex >= 0) 1f else 0f,
                animationSpec = tween(TabAnimationMillis),
                label = "tabPillAlpha",
            )

            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colors.bg.accent.copy(alpha = 0.14f * pillAlpha)),
            )

            Row(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item -> TabItem(item) }
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(item: SayLoTabItem) {
    val colors = PolkadotTheme.colors
    val tint by animateColorAsState(
        targetValue = if (item.selected) colors.fg.link else colors.fg.secondary,
        animationSpec = tween(TabAnimationMillis),
        label = "tabTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (item.selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tabIconScale",
    )

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = item.onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                modifier = Modifier
                    .size(TabIconSize)
                    .scale(iconScale),
                imageVector = item.icon,
                contentDescription = null,
                tint = tint,
            )
            if (item.warning) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-2).dp)
                        .size(WarningDotSize)
                        .border(1.5.dp, colors.bg.surface.container, CircleShape)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(colors.bg.status.warning),
                )
            }
        }
        val labelStyle = if (item.selected) PolkadotTheme.typography.label.smallEmphasized else PolkadotTheme.typography.label.small
        BasicText(
            modifier = Modifier.padding(horizontal = 2.dp),
            text = item.title,
            style = labelStyle,
            color = { tint },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = LabelMinFontSize, maxFontSize = labelStyle.fontSize, stepSize = 0.5.sp),
        )
    }
}
