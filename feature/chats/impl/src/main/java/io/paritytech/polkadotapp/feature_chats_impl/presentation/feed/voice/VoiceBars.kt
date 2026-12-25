package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.sqrt
import kotlin.time.Duration

private val BAR_WIDTH = 2.5.dp

/** @param progress how much of the bars to paint in [color], the rest in [restColor]. */
@Composable
internal fun VoiceBars(
    modifier: Modifier,
    bars: ImmutableList<Float>,
    slots: Int,
    progress: () -> Float,
    color: Color,
    restColor: Color,
) {
    Canvas(modifier) {
        val barWidth = BAR_WIDTH.toPx()
        val step = size.width / slots
        val playedUpTo = size.width * progress()

        // New bars enter from the right while recording.
        val firstSlot = slots - bars.size.coerceAtMost(slots)
        bars.takeLast(slots).forEachIndexed { index, level ->
            val x = step * (firstSlot + index + 0.5f)
            // Quiet speech would look flat on a linear scale.
            val height = (sqrt(level.coerceIn(0f, 1f)) * (size.height - barWidth)).coerceAtLeast(1f)
            drawLine(
                color = if (x <= playedUpTo) color else restColor,
                start = Offset(x, (size.height - height) / 2),
                end = Offset(x, (size.height + height) / 2),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

internal fun Duration.asVoiceTime(): String = toComponents { minutes, seconds, _ -> "$minutes:${seconds.toString().padStart(2, '0')}" }
