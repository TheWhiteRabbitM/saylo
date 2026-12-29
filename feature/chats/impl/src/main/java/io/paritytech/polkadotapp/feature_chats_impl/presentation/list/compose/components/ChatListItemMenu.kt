@file:OptIn(ExperimentalMaterial3Api::class)

package io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components

import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.paritytech.polkadotapp.design.components.bottomsheet.NovaModalBottomSheet
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Pin
import io.paritytech.polkadotapp.design.components.menu.NovaMenuOption
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.models.ChatListUiState
import io.paritytech.polkadotapp.common.R as RCommon

/** What a long press on a chat offers. Open as long as [chat] is not null. */
@Composable
internal fun ChatListItemMenu(
    chat: ChatListUiState.ChatItem?,
    canPinMore: () -> Boolean,
    onPinnedChange: (ChatListUiState.ChatItem, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // The sheet still shows the chat while it slides away.
    var shown by remember { mutableStateOf(chat) }
    if (chat != null) shown = chat

    NovaModalBottomSheet(isVisible = chat != null, onDismissRequest = onDismiss) {
        SayLoProtectedWindow(onLocked = onDismiss)
        shown?.let { item ->
            val hasRoom = remember(item) { item.isPinned || canPinMore() }

            ChatListItemMenuContent(
                name = item.display.username,
                isPinned = item.isPinned,
                hasRoom = hasRoom,
                onPinClick = {
                    onPinnedChange(item, !item.isPinned)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun ChatListItemMenuContent(
    name: String,
    isPinned: Boolean,
    hasRoom: Boolean,
    onPinClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = PolkadotTheme.spacings.mediumIncreased),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            text = name,
            style = PolkadotTheme.typography.title.medium,
            color = PolkadotTheme.colors.fg.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        VerticalSpacer { large }
        if (hasRoom) {
            NovaMenuOption(
                text = stringResource(if (isPinned) RCommon.string.chat_unpin else RCommon.string.chat_pin),
                icon = NovaIcons.Pin,
                onClick = onPinClick,
            )
        } else {
            NovaText(
                modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
                text = stringResource(RCommon.string.chat_pin_limit),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
                textAlign = TextAlign.Center,
            )
        }
        VerticalSpacer { mediumIncreased }
        PolkadotTextButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            style = PolkadotButtonStyle.ghost(),
            text = stringResource(RCommon.string.common_cancel),
            onClick = onDismiss,
        )
    }
}
