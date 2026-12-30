package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.menu

import io.paritytech.polkadotapp.design.components.icon.vectors.Pin
import io.paritytech.polkadotapp.design.components.icon.vectors.PeopleOutline
import io.paritytech.polkadotapp.design.components.icon.vectors.PollOutlined
import io.paritytech.polkadotapp.design.components.icon.vectors.ShieldCheck
import io.paritytech.polkadotapp.design.components.icon.vectors.LockUnlocked
import io.paritytech.polkadotapp.design.components.icon.vectors.Lock
import io.paritytech.polkadotapp.design.components.icon.vectors.Clock
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.util.fastForEach
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Block
import io.paritytech.polkadotapp.design.components.icon.vectors.ContentCopy
import io.paritytech.polkadotapp.design.components.icon.vectors.Leave
import io.paritytech.polkadotapp.design.components.menu.NovaMenuOption
import io.paritytech.polkadotapp.design.components.menu.NovaMenuOptionStyle
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuAction
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuType
import kotlinx.collections.immutable.immutableListOf
import io.paritytech.polkadotapp.common.R as RCommon

@Composable
fun MainMenuContent(
    type: ChatMenuType.MainMenu,
    onDismiss: () -> Unit,
    onCopyUsernameClick: () -> Unit,
    onLeaveChatClick: () -> Unit,
    onBlockUserClick: () -> Unit,
    onSayLoAction: (ChatMenuAction) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = PolkadotTheme.spacings.mediumIncreased),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        type.actions.fastForEach { action ->
            when (action) {
                ChatMenuAction.COPY_USERNAME -> {
                    NovaMenuOption(
                        text = stringResource(RCommon.string.chat_copy_username),
                        icon = NovaIcons.ContentCopy,
                        onClick = onCopyUsernameClick
                    )
                }

                ChatMenuAction.LEAVE_CHAT -> {
                    NovaMenuOption(
                        text = stringResource(RCommon.string.chat_leave_chat),
                        icon = NovaIcons.Leave,
                        style = NovaMenuOptionStyle.Destructive,
                        onClick = onLeaveChatClick
                    )
                }

                ChatMenuAction.DISAPPEARING -> NovaMenuOption(
                    text = stringResource(RCommon.string.disappearing_title),
                    icon = NovaIcons.Clock,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.PIN_CHAT -> NovaMenuOption(
                    text = stringResource(RCommon.string.chat_pin),
                    icon = NovaIcons.Pin,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.UNPIN_CHAT -> NovaMenuOption(
                    text = stringResource(RCommon.string.chat_unpin),
                    icon = NovaIcons.Pin,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.HIDE_CHAT -> NovaMenuOption(
                    text = stringResource(RCommon.string.chat_hide),
                    icon = NovaIcons.Lock,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.UNHIDE_CHAT -> NovaMenuOption(
                    text = stringResource(RCommon.string.chat_unhide),
                    icon = NovaIcons.LockUnlocked,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.SECURITY_CHECK -> NovaMenuOption(
                    text = stringResource(RCommon.string.security_check_title),
                    icon = NovaIcons.ShieldCheck,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.GROUP_MEMBERS -> NovaMenuOption(
                    text = stringResource(RCommon.string.groups_info_title),
                    icon = NovaIcons.PeopleOutline,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.NEW_POLL -> NovaMenuOption(
                    text = stringResource(RCommon.string.groups_poll_new),
                    icon = NovaIcons.PollOutlined,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.SCHEDULED_MESSAGES -> NovaMenuOption(
                    text = stringResource(RCommon.string.schedule_list_title),
                    icon = NovaIcons.Clock,
                    onClick = { onSayLoAction(action) }
                )

                ChatMenuAction.BLOCK_USER -> {
                    NovaMenuOption(
                        text = stringResource(RCommon.string.chat_block_user),
                        icon = NovaIcons.Block,
                        style = NovaMenuOptionStyle.Destructive,
                        onClick = onBlockUserClick
                    )
                }
            }
        }

        VerticalSpacer { mediumIncreased }

        PolkadotTextButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            style = PolkadotButtonStyle.ghost(),
            text = stringResource(RCommon.string.common_cancel),
            onClick = onDismiss
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun MainContentPreview() {
    PolkadotTheme {
        MainMenuContent(
            type = ChatMenuType.MainMenu(immutableListOf(ChatMenuAction.COPY_USERNAME, ChatMenuAction.LEAVE_CHAT, ChatMenuAction.BLOCK_USER)),
            onDismiss = {},
            onCopyUsernameClick = {},
            onLeaveChatClick = {},
            onBlockUserClick = {}
        )
    }
}
