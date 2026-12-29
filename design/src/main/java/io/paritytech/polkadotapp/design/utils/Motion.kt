package io.paritytech.polkadotapp.design.utils

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

private const val PRESSED_SCALE = 0.96f

/** The app's shared springs, so everything that moves feels like the same material. */
object SayLoMotion {
    /** Settles without overshooting: panels, menus, messages. */
    fun <T> smooth(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 420f)

    /** Overshoots slightly: small things that pop up, such as reactions and counters. */
    fun <T> lively(): SpringSpec<T> = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
}

/** Shrinks slightly while pressed. */
@Composable
fun Modifier.pressScale(interactionSource: InteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = if (pressed) PRESSED_SCALE else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "pressScale",
    )

    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Plays a one-time entrance when the element is first composed with [animate] set. The element takes its
 * full space from the first frame: only its layer moves.
 */
@Composable
fun Modifier.entrance(
    animate: Boolean,
    fromScale: Float,
    origin: TransformOrigin = TransformOrigin.Center,
    fromBelow: Dp = 0.dp,
    spec: SpringSpec<Float> = SayLoMotion.smooth(),
): Modifier {
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, spec) }

    return graphicsLayer {
        val scale = lerp(fromScale, 1f, progress.value)
        scaleX = scale
        scaleY = scale
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = fromBelow.toPx() * (1f - progress.value)
        transformOrigin = origin
    }
}

/** False on the first composition, true afterwards: tells what was already there from what has just arrived. */
@Composable
fun rememberSettled(): State<Boolean> {
    val settled = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { settled.value = true }
    return settled
}
