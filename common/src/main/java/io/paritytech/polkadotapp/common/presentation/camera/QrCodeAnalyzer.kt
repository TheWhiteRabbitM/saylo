package io.paritytech.polkadotapp.common.presentation.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

class QrCodeAnalyzer(private val listener: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val decoder = QrCodeDecoder()
    private var luma = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use {
            val plane = image.planes.firstOrNull() ?: return
            val size = plane.rowStride * image.height
            if (luma.size != size) luma = ByteArray(size)

            // The last row may come without its padding.
            plane.buffer.rewind()
            plane.buffer.get(luma, 0, minOf(size, plane.buffer.remaining()))

            decoder.decode(luma, plane.rowStride, image.width, image.height)?.let(listener)
        }
    }
}
