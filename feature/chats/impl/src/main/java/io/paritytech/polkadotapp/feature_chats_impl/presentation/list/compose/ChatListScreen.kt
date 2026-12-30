package io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose

import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.FirstGroupInviteCard
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.FirstJoinRequestCard
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.ChatListItemMenu
import io.paritytech.polkadotapp.feature_chats_impl.presentation.update.SayLoUpdateCard
import io.paritytech.polkadotapp.feature_chats_impl.presentation.newChat.NewChatDialog
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.NewGroupDialog
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupsViewModel
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.R
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.navigationbar.LocalAppNavigationBarInsets
import io.paritytech.polkadotapp.design.components.icon.vectors.NewMessage
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.presentation.loading.LoadingState
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.ChatListViewModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.ChatListContent
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.ChatListHeader
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.ChatListLoading
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.IdleSearchEntry
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components.SearchRevealContainer
import io.paritytech.polkadotapp.feature_chats_impl.presentation.list.models.ChatListUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.util.SearchPullState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.util.rememberSearchPullState
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.roundToInt

@Composable
fun ChatListScreen() {
    val viewModel = hiltViewModel<ChatListViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val groupsViewModel = hiltViewModel<GroupsViewModel>()
    val groupsState by groupsViewModel.state.collectAsStateWithLifecycle()
    var newChatOpen by remember { mutableStateOf(false) }
    var newGroupOpen by remember { mutableStateOf(false) }
    var chatWithMenu by remember { mutableStateOf<ChatListUiState.ChatItem?>(null) }

    ChatListScreenInternal(
        loadingState = state,
        onAddContactClick = viewModel::onAddContactClick,
        onNewChatClick = { newChatOpen = true },
        onChatClick = viewModel::onChatClick,
        onChatLongClick = { chatWithMenu = it },
        onNewRequestsClick = viewModel::onNewRequestsClick,
        onSearchBarClick = viewModel::onSearchBarClick,
        updateCard = {
            SayLoUpdateCard()
            FirstJoinRequestCard(groupId = null)
            FirstGroupInviteCard(inviter = null)
        },
    )

    ChatListItemMenu(
        chat = chatWithMenu,
        canPinMore = viewModel::canPinMore,
        onPinnedChange = viewModel::onPinnedChange,
        onDismiss = { chatWithMenu = null },
    )

    if (newChatOpen) {
        NewChatDialog(
            onDismiss = { newChatOpen = false },
            onNewGroupClick = {
                newChatOpen = false
                groupsViewModel.onResetSelection()
                newGroupOpen = true
            },
            onScanQrClick = {
                newChatOpen = false
                viewModel.onAddContactClick()
            },
        )
    }

    if (newGroupOpen) {
        NewGroupDialog(
            state = groupsState,
            onToggleContact = { groupsViewModel.onToggleContact(it.accountId) },
            onCreate = { name -> groupsViewModel.onCreateGroup(name) { newGroupOpen = false } },
            onDismiss = { newGroupOpen = false },
        )
    }
}

@Composable
private fun ChatListScreenInternal(
    loadingState: LoadingState<ChatListUiState>,
    onAddContactClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onChatClick: (ChatListUiState.ChatItem) -> Unit,
    onChatLongClick: (ChatListUiState.ChatItem) -> Unit,
    onNewRequestsClick: () -> Unit,
    onSearchBarClick: () -> Unit,
    updateCard: @Composable () -> Unit,
) {
    val revealState = rememberSearchPullState()
    val statusBars = WindowInsets.statusBars

    PolkadotSurface {
        Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            ChatListHeader(
                modifier = Modifier.collapseForSearch(revealState, statusBars),
                onScanClick = onAddContactClick,
                onSearchClick = onSearchBarClick,
                isLoading = loadingState is LoadingState.Loading
            )

            updateCard()

            when (loadingState) {
                is LoadingState.Loaded -> SearchRevealContainer(
                    state = revealState,
                    onPulledOpen = onSearchBarClick,
                    header = {
                        IdleSearchEntry(
                            isOpening = revealState.isFinishing,
                            onClick = { if (!revealState.isFinishing) onSearchBarClick() },
                        )
                    },
                    content = {
                        ChatListContent(
                            state = loadingState.data,
                            onChatClick = onChatClick,
                            onChatLongClick = onChatLongClick,
                            onNewRequestsClick = onNewRequestsClick
                        )
                    },
                )

                else -> ChatListLoading()
            }
        }

        NewChatFab(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(LocalAppNavigationBarInsets.current)
                .padding(PolkadotTheme.spacings.large),
            onClick = onNewChatClick,
        )
        }
    }
}

@Composable
private fun NewChatFab(modifier: Modifier, onClick: () -> Unit) {
    val description = stringResource(R.string.chats_new_chat)
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(PolkadotTheme.shapes.mediumIncreased)
            .background(PolkadotTheme.colors.bg.action.primary)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(26.dp),
            imageVector = NovaIcons.NewMessage,
            contentDescription = null,
            tint = PolkadotTheme.colors.fg.primaryInverted,
        )
    }
}

private fun Modifier.collapseForSearch(revealState: SearchPullState, statusBars: WindowInsets): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val collapsePx = ((placeable.height - statusBars.getTop(this)) * revealState.finishProgress).roundToInt()

        layout(placeable.width, placeable.height - collapsePx) {
            placeable.placeWithLayer(0, 0) { alpha = (1f - revealState.finishProgress * 2f).coerceAtLeast(0f) }
        }
    }

@Preview(backgroundColor = 0xFF000000, showBackground = true)
@Composable
private fun ChatListScreenPreview() {
    PolkadotTheme {
        ChatListScreenInternal(
            loadingState = LoadingState.Loaded(
                ChatListUiState(
                    chats = persistentListOf(),
                    pendingRequestsCount = 1
                )
            ),
            onAddContactClick = {},
            onNewChatClick = {},
            onChatClick = {},
            onChatLongClick = {},
            onNewRequestsClick = {},
            onSearchBarClick = {},
            updateCard = {},
        )
    }
}
