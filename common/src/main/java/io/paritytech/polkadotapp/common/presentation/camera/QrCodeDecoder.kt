package io.paritytech.polkadotapp.common.presentation.camera

import com.google.zxing.Binarizer
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Finds a QR code in the brightness plane of a camera frame, at any rotation. */
class QrCodeDecoder {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    /** [rowStride] is the distance between two rows in [luma]; it can be larger than [width]. */
    fun decode(luma: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        val source = PlanarYUVLuminanceSource(luma, rowStride, height, 0, 0, width, height, false)

        // In dim light the sensor noise looks like contrast: averaging pixels removes most of it.
        val smoothed = halved(luma, rowStride, width, height)

        return decode(HybridBinarizer(source))
            ?: decode(HybridBinarizer(smoothed))
            ?: decode(GlobalHistogramBinarizer(smoothed))
            // Dark themes draw light modules on a dark background.
            ?: decode(HybridBinarizer(source.invert()))
    }

    private fun halved(luma: ByteArray, rowStride: Int, width: Int, height: Int): LuminanceSource {
        val halfWidth = width / 2
        val halfHeight = height / 2
        val half = ByteArray(halfWidth * halfHeight)

        for (y in 0 until halfHeight) {
            val row = y * 2 * rowStride
            for (x in 0 until halfWidth) {
                val top = row + x * 2
                val bottom = top + rowStride
                val sum = luma.level(top) + luma.level(top + 1) + luma.level(bottom) + luma.level(bottom + 1)
                half[y * halfWidth + x] = (sum / 4).toByte()
            }
        }

        return PlanarYUVLuminanceSource(half, halfWidth, halfHeight, 0, 0, halfWidth, halfHeight, false)
    }

    private fun ByteArray.level(index: Int) = get(index).toInt() and 0xFF

    private fun decode(binarizer: Binarizer): String? = try {
        reader.decode(BinaryBitmap(binarizer), hints).text
    } catch (_: ReaderException) {
        null
    }
}
