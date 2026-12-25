package io.paritytech.polkadotapp.common.presentation.privacy

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SayLoPrivacyEntryPoint {
    fun sayLoPrivacy(): SayLoPrivacy
}

@Composable
fun rememberSayLoPrivacy(): SayLoPrivacy {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        EntryPointAccessors.fromApplication(context, SayLoPrivacyEntryPoint::class.java).sayLoPrivacy()
    }
}

/** Asks the keyboard not to learn from or suggest based on what is typed inside [content], when enabled in settings. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun IncognitoKeyboard(content: @Composable () -> Unit) {
    val privacy = rememberSayLoPrivacy()
    val settings by privacy.settings.collectAsStateWithLifecycle()

    if (!settings.incognitoKeyboard) {
        content()
    } else {
        InterceptPlatformTextInput(
            interceptor = { request, nextHandler ->
                val incognitoRequest = object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                        return request.createInputConnection(outAttributes).also {
                            outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        }
                    }
                }
                nextHandler.startInputMethod(incognitoRequest)
            },
            content = content,
        )
    }
}
