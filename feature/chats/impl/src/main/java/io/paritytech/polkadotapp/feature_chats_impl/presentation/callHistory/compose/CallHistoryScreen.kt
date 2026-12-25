package io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory.compose

import io.paritytech.polkadotapp.common.presentation.screens.ObserveViewModelEvents
import io.paritytech.polkadotapp.common.presentation.notification.rememberAppNotifier
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.loading.LoadingState
import io.paritytech.polkadotapp.common.utils.rememberCurrentTimeMillisWithDelay
import io.paritytech.polkadotapp.design.components.avatar.PolkadotAvatar
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonShape
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButtonSize
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.ArrowUpRight
import io.paritytech.polkadotapp.design.components.icon.vectors.CallOutlined
import io.paritytech.polkadotapp.design.components.icon.vectors.VideocamOutlined
import io.paritytech.polkadotapp.design.components.navigationbar.LocalAppNavigationBarInsets
import io.paritytech.polkadotapp.design.components.progress.NovaCircularProgressIndicator
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.topbar.PolkadotTopBar
import io.paritytech.polkadotapp.design.components.topbar.TopBarTitleSize
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory.CallHistoryViewModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory.models.CallHistoryItem
import io.paritytech.polkadotapp.feature_chats_impl.presentation.formatter.LocalChatMessageTimeFormatter
import io.paritytech.polkadotapp.feature_chats_impl.presentation.util.formatCallDuration
import kotlinx.collections.immutable.ImmutableList
import kotlin.time.Duration.Companion.minutes

private val CallAvatarSize = 48.dp

@Composable
fun CallHistoryScreen() {
    val viewModel = hiltViewModel<CallHistoryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    ObserveViewModelEvents(viewModel, rememberAppNotifier())

    CallHistoryScreenInternal(
        state = state,
        onItemClick = viewModel::onItemClick,
        onCallBackClick = viewModel::onCallBackClick,
    )
}

@Composable
private fun CallHistoryScreenInternal(
    state: LoadingState<ImmutableList<CallHistoryItem>>,
    onItemClick: (CallHistoryItem) -> Unit,
    onCallBackClick: (CallHistoryItem) -> Unit,
) {
    PolkadotSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            PolkadotTopBar(
                title = stringResource(RCommon.string.bottom_nav_menu_calls),
                titleSize = TopBarTitleSize.Large,
            )

            when (state) {
                is LoadingState.Loaded -> if (state.data.isEmpty()) {
                    CallHistoryEmpty()
                } else {
                    CallHistoryList(
                        items = state.data,
                        onItemClick = onItemClick,
                        onCallBackClick = onCallBackClick,
                    )
                }

                else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    NovaCircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun CallHistoryList(
    items: ImmutableList<CallHistoryItem>,
    onItemClick: (CallHistoryItem) -> Unit,
    onCallBackClick: (CallHistoryItem) -> Unit,
) {
    val currentTimestamp by rememberCurrentTimeMillisWithDelay(1.minutes)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalAppNavigationBarInsets.current)
    ) {
        items(items, key = { it.offerId }) { item ->
            CallHistoryRow(
                item = item,
                currentTimestamp = currentTimestamp,
                onClick = { onItemClick(item) },
                onCallBackClick = { onCallBackClick(item) },
            )
        }
    }
}

@Composable
private fun CallHistoryRow(
    item: CallHistoryItem,
    currentTimestamp: Long,
    onClick: () -> Unit,
    onCallBackClick: () -> Unit,
) {
    val isMissed = item.state is ChatMessageUiModel.Call.State.Missed
    val time = LocalChatMessageTimeFormatter.current.formatChatListTime(item.timestamp, currentTimestamp)
    val callBackDescription = stringResource(RCommon.string.calls_call_back)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        PolkadotAvatar(
            model = item.display.avatarModel,
            modifier = Modifier.size(CallAvatarSize),
        )

        Column(modifier = Modifier.weight(1f)) {
            NovaText(
                text = item.display.username,
                style = PolkadotTheme.typography.body.largeEmphasized,
                color = if (isMissed) PolkadotTheme.colors.fg.error else PolkadotTheme.colors.fg.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraSmall),
            ) {
                Icon(
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(if (item.isOutgoing) 0f else 180f),
                    imageVector = NovaIcons.ArrowUpRight,
                    contentDescription = null,
                    tint = if (isMissed) PolkadotTheme.colors.fg.error else PolkadotTheme.colors.fg.secondary,
                )
                NovaText(
                    text = "${item.statusText()} · $time",
                    style = PolkadotTheme.typography.body.medium,
                    color = PolkadotTheme.colors.fg.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        PolkadotIconButton(
            modifier = Modifier.semantics { contentDescription = callBackDescription },
            icon = if (item.isVideo) NovaIcons.VideocamOutlined else NovaIcons.CallOutlined,
            onClick = onCallBackClick,
            style = PolkadotButtonStyle.ghost(),
            size = PolkadotIconButtonSize.small(),
            shape = PolkadotButtonShape.pill,
        )
    }
}

@Composable
private fun CallHistoryItem.statusText(): String {
    val kind = stringResource(if (isVideo) RCommon.string.calls_kind_video else RCommon.string.calls_kind_audio)
    return when (val callState = state) {
        ChatMessageUiModel.Call.State.Missed -> stringResource(RCommon.string.calls_status_missed)
        ChatMessageUiModel.Call.State.Ringing,
        ChatMessageUiModel.Call.State.Ongoing -> stringResource(RCommon.string.calls_status_ongoing)
        is ChatMessageUiModel.Call.State.Ended -> "$kind · ${formatCallDuration(callState.duration)}"
        is ChatMessageUiModel.Call.State.Canceled,
        is ChatMessageUiModel.Call.State.Declined -> stringResource(
            if (isOutgoing) RCommon.string.calls_status_not_answered else RCommon.string.calls_status_declined
        )
    }
}

@Composable
private fun CallHistoryEmpty() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(PolkadotTheme.spacings.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
        ) {
            Icon(
                modifier = Modifier.size(40.dp),
                imageVector = NovaIcons.CallOutlined,
                contentDescription = null,
                tint = PolkadotTheme.colors.fg.tertiary,
            )
            NovaText(
                text = stringResource(RCommon.string.calls_empty_title),
                style = PolkadotTheme.typography.title.medium,
                color = PolkadotTheme.colors.fg.primary,
                textAlign = TextAlign.Center,
            )
            NovaText(
                text = stringResource(RCommon.string.calls_empty_subtitle),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
