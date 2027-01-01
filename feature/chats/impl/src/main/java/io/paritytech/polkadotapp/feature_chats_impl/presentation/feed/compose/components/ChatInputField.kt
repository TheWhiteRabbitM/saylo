package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components

import io.paritytech.polkadotapp.common.R as RCommon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import io.paritytech.polkadotapp.common.presentation.keyboard.KeyboardImage
import io.paritytech.polkadotapp.common.presentation.keyboard.ReceiveKeyboardImages
import io.paritytech.polkadotapp.common.presentation.privacy.IncognitoKeyboard
import io.paritytech.polkadotapp.design.components.icon.vectors.Send
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import io.paritytech.polkadotapp.design.utils.SayLoMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import io.paritytech.polkadotapp.common.R
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButtonSize
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.ArrowUp
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.ChatTestTags
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.input.VoiceStartButton

/** Long-press on the send button: opens the special send options (view once, schedule). */
internal val LocalSendLongPress = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Sends the GIFs and stickers picked in the keyboard; null where pictures cannot be sent. */
internal val LocalKeyboardImageReceiver = compositionLocalOf<((KeyboardImage) -> Unit)?> { null }

/** What the empty input says; it names the place where the message will end up. */
internal val LocalMessagePlaceholder = staticCompositionLocalOf { R.string.chat_details_input_field_placeholder }

@Composable
internal fun ChatInputField(
    modifier: Modifier,
    text: String,
    characterLimit: Int?,
    onTextChanged: (String) -> Unit,
    onSendAction: () -> Unit,
    onVoiceStart: (() -> Unit)?,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            MessageTextField(text = text, onTextChanged = onTextChanged, onImage = LocalKeyboardImageReceiver.current)

            if (characterLimit != null) {
                CharacterCounter(
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = PolkadotTheme.spacings.small, bottom = PolkadotTheme.spacings.small),
                    count = text.length,
                    limit = characterLimit,
                )
            }
        }

        val action = when {
            text.isNotEmpty() -> InputAction.Send
            onVoiceStart != null -> InputAction.Voice
            else -> InputAction.None
        }

        AnimatedContent(
            modifier = Modifier.align(Alignment.Bottom),
            targetState = action,
            transitionSpec = {
                (scaleIn(SayLoMotion.lively(), initialScale = 0.5f) + fadeIn()) togetherWith
                    (scaleOut(targetScale = 0.5f) + fadeOut()) using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.Center,
            label = "inputAction",
        ) { shownAction ->
            when (shownAction) {
                InputAction.None -> Unit

                InputAction.Voice -> VoiceStartButton(onClick = { onVoiceStart?.invoke() })

                InputAction.Send -> {
                    val onSendLongPress = LocalSendLongPress.current
                    val haptics = LocalHapticFeedback.current
                    Box(
                        modifier = Modifier
                            .padding(PolkadotTheme.spacings.small)
                            .testTag(ChatTestTags.CHAT_SEND_BUTTON)
                            .size(36.dp)
                            .clip(PolkadotTheme.shapes.full)
                            .background(PolkadotTheme.colors.bg.action.primary)
                            .combinedClickable(
                                role = Role.Button,
                                onClickLabel = stringResource(RCommon.string.common_send),
                                onLongClickLabel = onSendLongPress?.let { stringResource(RCommon.string.schedule_send_title) },
                                onClick = onSendAction,
                                onLongClick = onSendLongPress?.let { action ->
                                    {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        action()
                                    }
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            modifier = Modifier.size(18.dp),
                            imageVector = NovaIcons.Send,
                            contentDescription = stringResource(RCommon.string.common_send),
                            tint = PolkadotTheme.colors.fg.staticWhite,
                        )
                    }
                }
            }
        }
    }
}

private enum class InputAction { None, Voice, Send }

@Composable
private fun MessageTextField(
    text: String,
    onTextChanged: (String) -> Unit,
    onImage: ((KeyboardImage) -> Unit)?,
) {
    ReceiveKeyboardImages(onImage = onImage) {
        IncognitoKeyboard {
            PolkadotInputField(
                modifier = Modifier
                    .testTag(ChatTestTags.CHAT_MESSAGE_INPUT)
                    .fillMaxWidth()
                    .padding(
                        start = PolkadotTheme.spacings.mediumIncreased,
                        top = PolkadotTheme.spacings.extraMedium,
                        bottom = PolkadotTheme.spacings.extraMedium,
                    ),
                value = text,
                onValueChange = onTextChanged,
                singleLine = false,
                maxLines = 6,
                textStyle = PolkadotTheme.typography.paragraph.large,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    autoCorrectEnabled = true
                ),
                placeholder = {
                    NovaText(stringResource(LocalMessagePlaceholder.current))
                },
                contentPadding = PaddingValues(PolkadotTheme.spacings.zero),
            )
        }
    }
}

@Composable
private fun CharacterCounter(
    modifier: Modifier,
    count: Int,
    limit: Int,
) {
    NovaText(
        modifier = modifier,
        text = stringResource(R.string.chat_input_character_counter, count, limit),
        style = PolkadotTheme.typography.caption.medium,
        color = PolkadotTheme.colors.fg.tertiary,
    )
}

@Preview
@Composable
private fun InputFieldPreview() {
    PolkadotTheme {
        var t by remember { mutableStateOf("sdas") }
        ChatInputField(
            modifier = Modifier.fillMaxWidth(),
            text = t,
            characterLimit = null,
            onTextChanged = { t = it },
            onSendAction = {},
            onVoiceStart = {}
        )
    }
}

@Preview
@Composable
private fun InputFieldWithCharacterCounterPreview() {
    PolkadotTheme {
        var t by remember { mutableStateOf("Hi! I'd like to add you as a contact") }
        ChatInputField(
            modifier = Modifier.fillMaxWidth(),
            text = t,
            characterLimit = 1000,
            onTextChanged = { t = it },
            onSendAction = {},
            onVoiceStart = {}
        )
    }
}
