package io.paritytech.polkadotapp.common.presentation.keyboard

import android.net.Uri
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import timber.log.Timber

private val ACCEPTED_TYPES = arrayOf("image/gif", "image/webp", "image/png", "image/jpeg")

/** A GIF, sticker or picture chosen inside the keyboard. It can be read until [release] is called. */
class KeyboardImage(private val content: InputContentInfoCompat) {
    val uri: Uri = content.contentUri

    val mimeType: String = ACCEPTED_TYPES.first(content.description::hasMimeType)

    fun release() = content.releasePermission()
}

/** Lets the keyboard offer its GIFs and stickers for the text field inside [content]; does nothing if [onImage] is null. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReceiveKeyboardImages(onImage: ((KeyboardImage) -> Unit)?, content: @Composable () -> Unit) {
    val currentOnImage by rememberUpdatedState(onImage)
    val isEnabled = onImage != null

    val interceptor = remember(isEnabled) {
        PlatformTextInputInterceptor { request, nextHandler ->
            val imageRequest = object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                    val connection = request.createInputConnection(outAttributes)
                    if (!isEnabled) return connection

                    EditorInfoCompat.setContentMimeTypes(outAttributes, ACCEPTED_TYPES)
                    return InputConnectionCompat.createWrapper(connection, outAttributes) { info, flags, _ ->
                        receive(info, flags) { currentOnImage?.invoke(it) }
                    }
                }
            }
            nextHandler.startInputMethod(imageRequest)
        }
    }

    InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

private fun receive(info: InputContentInfoCompat, flags: Int, onImage: (KeyboardImage) -> Unit): Boolean =
    runCancellableCatching {
        if (flags and InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0) info.requestPermission()
        onImage(KeyboardImage(info))
    }
        .onFailure { Timber.w(it, "The keyboard image could not be read") }
        .isSuccess
