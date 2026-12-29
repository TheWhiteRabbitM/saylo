package io.paritytech.polkadotapp.design.components.icon.vectors

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcons

val NovaIcons.Pin: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Pin",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color(0xFFFFFFFF))) {
            moveTo(16f, 9f)
            verticalLineTo(4f)
            horizontalLineTo(17f)
            curveTo(17.55f, 4f, 18f, 3.55f, 18f, 3f)
            curveTo(18f, 2.45f, 17.55f, 2f, 17f, 2f)
            horizontalLineTo(7f)
            curveTo(6.45f, 2f, 6f, 2.45f, 6f, 3f)
            curveTo(6f, 3.55f, 6.45f, 4f, 7f, 4f)
            horizontalLineTo(8f)
            verticalLineTo(9f)
            curveTo(8f, 10.66f, 6.66f, 12f, 5f, 12f)
            verticalLineTo(14f)
            horizontalLineTo(10.97f)
            verticalLineTo(21f)
            lineTo(11.97f, 22f)
            lineTo(12.97f, 21f)
            verticalLineTo(14f)
            horizontalLineTo(19f)
            verticalLineTo(12f)
            curveTo(17.34f, 12f, 16f, 10.66f, 16f, 9f)
            close()
        }
    }.build()
}
