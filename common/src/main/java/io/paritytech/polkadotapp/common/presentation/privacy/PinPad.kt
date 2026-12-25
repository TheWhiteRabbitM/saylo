package io.paritytech.polkadotapp.common.presentation.privacy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

const val SAYLO_PIN_LENGTH = 6

/** Dots for the digits typed so far; shakes whenever [errorCount] grows. */
@Composable
fun PinDots(
    modifier: Modifier,
    length: Int,
    errorCount: Int,
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorCount) {
        if (errorCount == 0) return@LaunchedEffect
        for (offset in listOf(18f, -16f, 12f, -8f, 4f, 0f)) {
            shake.animateTo(offset, spring(stiffness = Spring.StiffnessHigh))
        }
    }
    Row(
        modifier = modifier.graphicsLayer { translationX = shake.value },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        repeat(SAYLO_PIN_LENGTH) { index ->
            val filled = index < length
            val color by animateColorAsState(
                if (filled) PolkadotTheme.colors.fg.link else PolkadotTheme.colors.stroke.primary,
                label = "pinDot",
            )
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/** 3×4 numeric keypad; the bottom-left key is optional (biometrics), the bottom-right deletes. */
@Composable
fun PinKeypad(
    modifier: Modifier,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    deleteIcon: ImageVector,
    deleteDescription: String,
    extraKey: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        listOf("123", "456", "789").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { digit -> DigitKey(digit, onDigit) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Box(modifier = Modifier.size(KeySize), contentAlignment = Alignment.Center) { extraKey?.invoke() }
            DigitKey('0', onDigit)
            Box(
                modifier = Modifier
                    .size(KeySize)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete)
                    .semantics { contentDescription = deleteDescription },
                contentAlignment = Alignment.Center,
            ) {
                Icon(imageVector = deleteIcon, contentDescription = null, tint = PolkadotTheme.colors.fg.primary)
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Char, onDigit: (Char) -> Unit) {
    Box(
        modifier = Modifier
            .size(KeySize)
            .clip(CircleShape)
            .background(PolkadotTheme.colors.bg.surface.container)
            .clickable { onDigit(digit) },
        contentAlignment = Alignment.Center,
    ) {
        NovaText(
            text = digit.toString(),
            style = PolkadotTheme.typography.title.medium,
            color = PolkadotTheme.colors.fg.primary,
        )
    }
}

private val KeySize = 72.dp
