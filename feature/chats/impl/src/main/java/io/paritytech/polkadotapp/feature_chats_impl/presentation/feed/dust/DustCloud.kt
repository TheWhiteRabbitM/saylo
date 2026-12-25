package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.dust

import androidx.compose.animation.core.Animatable
import androidx.compose.ui.geometry.Offset
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

internal class DustGrain(
    val x: Float,
    val y: Float,
    val color: Int,
    val driftX: Float,
    val driftY: Float,
    val delay: Float,
)

internal class DustCloud(val origin: Offset, val grains: List<DustGrain>, val grainSize: Float) {
    val progress = Animatable(0f)
}

private const val VISIBLE_ALPHA = 16
private const val SWEEP = 0.45f
private const val DELAY_JITTER = 0.1f

/** How far a grain is on its own way, from 0 to 1, while the wind crosses the message from left to right. */
internal fun DustGrain.travelled(progress: Float): Float =
    ((progress - delay) / (1f - SWEEP - DELAY_JITTER)).coerceIn(0f, 1f)

/** Cuts a picture into at most [maxGrains] coloured grains and leaves out the empty parts. */
internal fun cutIntoGrains(
    pixels: IntArray,
    width: Int,
    height: Int,
    grainSize: Int,
    maxGrains: Int,
    random: Random,
): Pair<List<DustGrain>, Int> {
    val area = width.toFloat() * height
    val size = maxOf(grainSize, ceil(sqrt(area / maxGrains)).toInt())

    val grains = buildList {
        for (y in 0..height - size step size) {
            for (x in 0..width - size step size) {
                val color = pixels[(y + size / 2) * width + x + size / 2]
                if (color ushr 24 < VISIBLE_ALPHA) continue

                add(
                    DustGrain(
                        x = x.toFloat(),
                        y = y.toFloat(),
                        color = color,
                        driftX = random.nextDouble(0.2, 1.0).toFloat(),
                        driftY = random.nextDouble(-1.0, 0.25).toFloat(),
                        delay = SWEEP * x / width + random.nextFloat() * DELAY_JITTER,
                    )
                )
            }
        }
    }
    return grains to size
}
