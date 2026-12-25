package io.paritytech.polkadotapp.feature_scan_impl.presentation.scanning.compose

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.camera.core.SurfaceRequest
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Close
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import io.paritytech.polkadotapp.common.R as RCommon

private val LabelOffsetFromCenter = 210.dp
private const val WindowFraction = 0.72f
private val WindowRadius = 32.dp
private val CornerLength = 36.dp
private val CornerStroke = 4.dp

@Composable
private fun ScannerMask(modifier: Modifier) {
    val accent = PolkadotTheme.colors.bg.accent
    Canvas(modifier = modifier) {
        val side = minOf(size.width, size.height) * WindowFraction
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val radius = WindowRadius.toPx()
        val window = RoundRect(left, top, left + side, top + side, CornerRadius(radius))
        val scrim = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, size.width, size.height))
            addRoundRect(window)
        }
        drawPath(scrim, Color.Black.copy(alpha = 0.6f))

        val len = CornerLength.toPx()
        val stroke = Stroke(width = CornerStroke.toPx(), cap = StrokeCap.Round)
        val right = left + side
        val bottom = top + side
        listOf(
            Path().apply { moveTo(left, top + len); lineTo(left, top + radius); quadraticTo(left, top, left + radius, top); lineTo(left + len, top) },
            Path().apply { moveTo(right - len, top); lineTo(right - radius, top); quadraticTo(right, top, right, top + radius); lineTo(right, top + len) },
            Path().apply { moveTo(right, bottom - len); lineTo(right, bottom - radius); quadraticTo(right, bottom, right - radius, bottom); lineTo(right - len, bottom) },
            Path().apply { moveTo(left + len, bottom); lineTo(left + radius, bottom); quadraticTo(left, bottom, left, bottom - radius); lineTo(left, bottom - len) },
        ).forEach { drawPath(it, accent, style = stroke) }
    }
}

@Composable
internal fun QrScannerScreen(
    surfaceRequestFlow: StateFlow<SurfaceRequest?>,
    invalidCodeEvent: SharedFlow<Unit>,
    cameraPermissionDeniedFlow: StateFlow<Boolean>,
    bindToCamera: suspend (LifecycleOwner) -> Unit,
    onInvalidCodeAlertClosed: () -> Unit,
    onPermissionAlertClosed: () -> Unit,
    onCloseClick: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        QrViewfinder(
            modifier = Modifier.fillMaxSize(),
            surfaceRequestFlow = surfaceRequestFlow,
            invalidCodeEvent = invalidCodeEvent,
            cameraPermissionDeniedFlow = cameraPermissionDeniedFlow,
            cameraActive = true,
            bindToCamera = bindToCamera,
            onInvalidCodeAlertClosed = onInvalidCodeAlertClosed,
            onPermissionAlertClosed = onPermissionAlertClosed,
            implementationMode = ImplementationMode.EXTERNAL,
            permissionMissingHint = null,
        )

        ScannerMask(modifier = Modifier.fillMaxSize())

        NovaText(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = LabelOffsetFromCenter)
                .padding(horizontal = PolkadotTheme.spacings.extraLargeIncreased),
            text = stringResource(RCommon.string.scan_point_camera_at_qr_code),
            color = PolkadotTheme.colors.fg.staticWhite,
            style = PolkadotTheme.typography.title.medium,
            textAlign = TextAlign.Center
        )

        IconButton(
            modifier = Modifier
                .systemBarsPadding()
                .padding(
                    horizontal = PolkadotTheme.spacings.small,
                    vertical = PolkadotTheme.spacings.smallIncreased
                ),
            onClick = onCloseClick
        ) {
            NovaIcon(
                imageVector = NovaIcons.Close,
                tint = PolkadotTheme.colors.fg.staticWhite
            )
        }
    }
}
