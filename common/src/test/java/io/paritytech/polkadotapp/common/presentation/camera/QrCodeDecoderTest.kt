package io.paritytech.polkadotapp.common.presentation.camera

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class QrCodeDecoderTest {
    private val decoder = QrCodeDecoder()

    @Test
    fun `reads a code at any rotation`() {
        for (degrees in listOf(0, 17, 45, 90, 133, 180, 270)) {
            assertEquals("at $degrees degrees", LINK, frame(LINK, degrees = degrees).read())
        }
    }

    @Test
    fun `reads a noisy, low contrast code`() {
        assertEquals(LINK, frame(LINK, degrees = 8, dark = 90, light = 170, noise = 18).read())
    }

    @Test
    fun `reads light modules on a dark background`() {
        assertEquals(LINK, frame(LINK, dark = 235, light = 20).read())
    }

    @Test
    fun `reads a long payload`() {
        val payload = "https://example.org/pair#" + "0123456789abcdef".repeat(40)
        assertEquals(payload, frame(payload, codeSize = 900).read())
    }

    @Test
    fun `reads a code with a logo over its centre`() {
        assertEquals(LINK, frame(LINK, logo = 0.18).read())
    }

    @Test
    fun `reads a small code far from the camera`() {
        assertEquals(LINK, frame(LINK, codeSize = 170).read())
    }

    @Test
    fun `reads both code styles the app draws`() {
        for (dot in listOf(1.0, 0.6)) {
            for (degrees in listOf(0, 3, 12, 25, 90, 100, 180, 270)) {
                for (size in listOf(300, 640)) {
                    assertEquals("dot $dot, $degrees degrees, $size px", LINK, frame(LINK, degrees = degrees, codeSize = size, dot = dot).read())
                }
            }
            assertEquals("dark theme, dot $dot", LINK, frame(LINK, dark = 235, light = 20, dot = dot).read())
        }
    }

    @Test
    fun `keeps accents and symbols`() {
        assertEquals("Perché no? 👋", frame("Perché no? 👋").read())
    }

    @Test
    fun `finds nothing in an empty frame`() {
        assertNull(Frame(ByteArray(STRIDE * HEIGHT) { 128.toByte() }).read())
    }

    private class Frame(val luma: ByteArray)

    private fun Frame.read() = decoder.decode(luma, STRIDE, WIDTH, HEIGHT)

    private fun frame(
        text: String,
        degrees: Int = 0,
        dark: Int = 25,
        light: Int = 230,
        noise: Int = 0,
        codeSize: Int = 640,
        logo: Double = 0.0,
        dot: Double? = null,
    ): Frame {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to if (logo > 0) ErrorCorrectionLevel.H else ErrorCorrectionLevel.L,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 0,
        )
        val code: BitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        val random = Random(7)
        val angle = Math.toRadians(degrees.toDouble())
        val luma = ByteArray(STRIDE * HEIGHT)

        for (y in 0 until HEIGHT) for (x in 0 until WIDTH) {
            // A camera pixel averages the light that falls on it, so sample several points in each one.
            val darkSamples = SAMPLES.count { (sampleX, sampleY) ->
                val dx = x + sampleX - WIDTH / 2.0
                val dy = y + sampleY - HEIGHT / 2.0
                val u = (dx * cos(angle) + dy * sin(angle)) / codeSize + 0.5
                val v = (dy * cos(angle) - dx * sin(angle)) / codeSize + 0.5
                val isInside = u in 0.0..<1.0 && v in 0.0..<1.0
                val isLogo = u in 0.5 - logo / 2..<0.5 + logo / 2 && v in 0.5 - logo / 2..<0.5 + logo / 2
                isInside && !isLogo && code.isDark(u * code.width, v * code.height, dot)
            }
            val value = light + (dark - light) * darkSamples / SAMPLES.size.toDouble() + random.nextDouble(-1.0, 1.0) * noise
            luma[y * STRIDE + x] = value.roundToInt().coerceIn(0, 255).toByte()
        }
        return Frame(luma)
    }

    private fun BitMatrix.isDark(x: Double, y: Double, dot: Double?): Boolean {
        if (dot == null) return get(x.toInt(), y.toInt())

        for ((centerX, centerY) in listOf(3.5 to 3.5, width - 3.5 to 3.5, 3.5 to height - 3.5)) {
            if (abs(x - centerX) < 4 && abs(y - centerY) < 4) {
                // The shared ID image has small dots and square corners, the one on screen is all circles.
                if (dot < 1) return get(x.toInt(), y.toInt())
                val distance = hypot(x - centerX, y - centerY)
                return distance < 1.5 || distance in 2.5..<3.5
            }
        }
        return get(x.toInt(), y.toInt()) && hypot(x % 1 - 0.5, y % 1 - 0.5) < dot / 2
    }

    private companion object {
        const val WIDTH = 1920
        const val HEIGHT = 1080
        const val STRIDE = 1984
        val SAMPLES = listOf(0.25 to 0.25, 0.75 to 0.25, 0.25 to 0.75, 0.75 to 0.75)
        const val LINK = "https://example.org/u/quietfox.01"
    }
}
