package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.dust

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private val GRAIN_SIZE = 2.dp
private val DRIFT = 72.dp
private const val DURATION_MS = 1_100
private const val MAX_GRAINS = 5_000
private const val MAX_CLOUDS = 6

/** Turns a message into dust when it leaves the chat, but not when it is only scrolled away. */
@Stable
internal class MessageDust(
    private val scope: CoroutineScope,
    private val graphicsContext: GraphicsContext,
    private val grainSize: Int,
) {
    var presentIds: Set<ChatMessageId> = emptySet()
    var origin = Offset.Zero
    val clouds = mutableStateListOf<DustCloud>()

    @Composable
    fun track(id: ChatMessageId): Modifier {
        val snapshot = remember(id) { Snapshot(graphicsContext.createGraphicsLayer()) }

        DisposableEffect(snapshot) {
            onDispose {
                val isGone = id !in presentIds && presentIds.isNotEmpty()
                if (isGone && clouds.size < MAX_CLOUDS && ValueAnimator.areAnimatorsEnabled()) {
                    scatter(snapshot)
                } else {
                    graphicsContext.releaseGraphicsLayer(snapshot.layer)
                }
            }
        }

        return Modifier
            .onGloballyPositioned { snapshot.position = it.positionInRoot() }
            .drawWithContent {
                snapshot.layer.record { this@drawWithContent.drawContent() }
                drawLayer(snapshot.layer)
            }
    }

    private fun scatter(snapshot: Snapshot) {
        val topLeft = snapshot.position - origin

        scope.launch {
            try {
                val cloud = runCancellableCatching { createCloud(snapshot.layer, topLeft) }
                    .logFailure("MessageDust")
                    .getOrNull() ?: return@launch

                clouds.add(cloud)
                try {
                    cloud.progress.animateTo(1f, tween(DURATION_MS, easing = LinearEasing))
                } finally {
                    clouds.remove(cloud)
                }
            } finally {
                graphicsContext.releaseGraphicsLayer(snapshot.layer)
            }
        }
    }

    private suspend fun createCloud(layer: GraphicsLayer, topLeft: Offset): DustCloud {
        val picture = layer.toImageBitmap().asAndroidBitmap()

        return withContext(Dispatchers.Default) {
            val readable = picture.copy(Bitmap.Config.ARGB_8888, false)
            val pixels = IntArray(readable.width * readable.height)
            readable.getPixels(pixels, 0, readable.width, 0, 0, readable.width, readable.height)

            val (grains, size) = cutIntoGrains(pixels, readable.width, readable.height, grainSize, MAX_GRAINS, Random)
            DustCloud(topLeft, grains, size.toFloat())
        }
    }

    private class Snapshot(val layer: GraphicsLayer) {
        var position = Offset.Zero
    }
}

@Composable
internal fun rememberMessageDust(): MessageDust {
    val scope = rememberCoroutineScope()
    val graphicsContext = LocalGraphicsContext.current
    val grainSize = with(LocalDensity.current) { GRAIN_SIZE.roundToPx() }
    return remember(graphicsContext, grainSize) { MessageDust(scope, graphicsContext, grainSize) }
}

@Composable
internal fun MessageDustOverlay(dust: MessageDust) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { dust.origin = it.positionInRoot() }
    ) {
        val drift = DRIFT.toPx()

        dust.clouds.forEach { cloud ->
            val progress = cloud.progress.value

            cloud.grains.forEach { grain ->
                val travelled = grain.travelled(progress)
                if (travelled < 1f) {
                    val distance = travelled * travelled * drift
                    val size = cloud.grainSize * (1f - travelled / 2)
                    drawRect(
                        color = Color(grain.color),
                        topLeft = cloud.origin + Offset(grain.x + grain.driftX * distance, grain.y + grain.driftY * distance),
                        size = Size(size, size),
                        alpha = 1f - travelled,
                    )
                }
            }
        }
    }
}
