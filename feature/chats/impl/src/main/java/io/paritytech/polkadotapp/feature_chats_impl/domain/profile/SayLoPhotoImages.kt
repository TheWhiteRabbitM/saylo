package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SAYLO_PHOTO_MAX_BYTES
import java.io.ByteArrayOutputStream
import javax.inject.Inject

private const val MAX_SIDE = 512
private const val WEBP = "image/webp"
private val SIDES = listOf(160, 128, 96, 64)
private val QUALITIES = listOf(80, 65, 50, 35, 20)

class SayLoPhotoImages @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** The bytes come from somebody else: a tiny file can declare a huge image, which would take all the memory. */
    fun isPhoto(bytes: ByteArray): Boolean {
        if (bytes.size !in 1..SAYLO_PHOTO_MAX_BYTES) return false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outMimeType == WEBP && bounds.outWidth in 1..MAX_SIDE && bounds.outHeight in 1..MAX_SIDE
    }

    fun shrink(image: Uri): ByteArray {
        val square = decodeSquare(image, SIDES.first())
        val attempts = SIDES.asSequence().flatMap { side ->
            val scaled = Bitmap.createScaledBitmap(square, side, side, true)
            QUALITIES.asSequence().map { scaled.toWebp(it) }
        }
        return checkNotNull(attempts.firstOrNull { it.size <= SAYLO_PHOTO_MAX_BYTES }) { "The photo cannot be made small enough" }
    }

    private fun decodeSquare(image: Uri, side: Int): Bitmap {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, image)) { decoder, info, _ ->
            val scale = side.toDouble() / minOf(info.size.width, info.size.height)
            val width = maxOf(side, (info.size.width * scale).toInt())
            val height = maxOf(side, (info.size.height * scale).toInt())
            val left = (width - side) / 2
            val top = (height - side) / 2

            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
            decoder.crop = Rect(left, top, left + side, top + side)
        }
    }

    private fun Bitmap.toWebp(quality: Int): ByteArray {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        return ByteArrayOutputStream().also { compress(format, quality, it) }.toByteArray()
    }
}
