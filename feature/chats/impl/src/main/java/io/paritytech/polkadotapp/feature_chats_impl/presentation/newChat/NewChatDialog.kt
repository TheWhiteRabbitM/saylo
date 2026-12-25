package io.paritytech.polkadotapp.feature_chats_impl.presentation.newChat

import io.paritytech.polkadotapp.common.presentation.screens.ObserveViewModelEvents
import io.paritytech.polkadotapp.common.presentation.notification.rememberAppNotifier
import io.paritytech.polkadotapp.common.domain.model.AccountId
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.design.components.avatar.AvatarUiModel
import io.paritytech.polkadotapp.design.components.avatar.PolkadotAvatar
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.People
import io.paritytech.polkadotapp.design.components.icon.vectors.QrCode
import io.paritytech.polkadotapp.design.components.icon.vectors.Search
import io.paritytech.polkadotapp.design.components.progress.NovaCircularProgressIndicator
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.PillField
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.SayLoFullScreenDialog
import io.paritytech.polkadotapp.feature_chats_impl.presentation.search.AddContactSearchResults
import io.paritytech.polkadotapp.feature_chats_impl.presentation.search.AddContactViewModel

/**
 * WhatsApp-style "new chat" page: a search field on top, shortcuts to a new group and the QR scanner,
 * then your chats, or while typing the matching chats and the people found on-chain.
 */
@Composable
fun NewChatDialog(
    onDismiss: () -> Unit,
    onNewGroupClick: () -> Unit,
    onScanQrClick: () -> Unit,
) {
    // Scoped to the hosting screen, not the dialog, so opening a found person survives closing this page.
    val viewModel = hiltViewModel<AddContactViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onSearchChange("") }
    ObserveViewModelEvents(viewModel, rememberAppNotifier())

    // The page closes once the chat opened; on failure it stays and shows the error.
    LaunchedEffect(viewModel) { viewModel.chatOpened.collect { onDismiss() } }

    SayLoFullScreenDialog(title = stringResource(RCommon.string.chats_new_chat), onDismiss = onDismiss) {
        PillField(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            value = state.searchQuery,
            onValueChange = viewModel::onSearchChange,
            placeholder = stringResource(RCommon.string.new_chat_search_placeholder),
            leading = {
                Icon(
                    modifier = Modifier.size(20.dp),
                    imageVector = NovaIcons.Search,
                    contentDescription = null,
                    tint = PolkadotTheme.colors.fg.tertiary,
                )
            },
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(top = PolkadotTheme.spacings.small),
        ) {
            if (state.searchQuery.isBlank()) {
                item(key = "new_group") {
                    ActionRow(
                        icon = NovaIcons.People,
                        title = stringResource(RCommon.string.groups_new_group),
                        onClick = onNewGroupClick,
                    )
                }
                item(key = "scan") {
                    ActionRow(
                        icon = NovaIcons.QrCode,
                        title = stringResource(RCommon.string.new_chat_scan_qr),
                        onClick = onScanQrClick,
                    )
                }
                if (state.recents.isNotEmpty()) {
                    sectionHeader(key = "recents_header", textRes = RCommon.string.new_chat_section_chats)
                    items(state.recents, key = { "recent_" + it.key }) { recent ->
                        PersonRow(
                            avatar = recent.avatarModel,
                            title = recent.title,
                            loading = false,
                            onClick = {
                                viewModel.onRecentClick(recent.chatId)
                            },
                        )
                    }
                }
            } else {
                when (val results = state.results) {
                    is AddContactSearchResults.Sections -> {
                        if (results.recents.isNotEmpty()) {
                            sectionHeader(key = "match_header", textRes = RCommon.string.new_chat_section_chats)
                            items(results.recents, key = { "match_" + it.key }) { recent ->
                                PersonRow(
                                    avatar = recent.avatarModel,
                                    title = recent.title,
                                    loading = false,
                                    onClick = {
                                        viewModel.onRecentClick(recent.chatId)
                                    },
                                )
                            }
                        }
                        if (results.allUsers.isNotEmpty()) {
                            sectionHeader(key = "people_header", textRes = RCommon.string.new_chat_section_people)
                            items(results.allUsers, key = { "user_" + it.contactAccountId.toString() }) { user ->
                                PersonRow(
                                    avatar = user.avatarModel,
                                    title = user.username,
                                    loading = state.loadingContactId == user.contactAccountId,
                                    onClick = {
                                        viewModel.onSearchResultClick(user)
                                    },
                                )
                            }
                        }
                    }

                    AddContactSearchResults.Waiting,
                    AddContactSearchResults.Loading -> item(key = "loading") {
                        Box(modifier = Modifier.fillMaxWidth().padding(PolkadotTheme.spacings.large), contentAlignment = Alignment.Center) {
                            NovaCircularProgressIndicator()
                        }
                    }

                    AddContactSearchResults.Empty -> item(key = "empty") {
                        HintText(stringResource(RCommon.string.new_chat_no_results))
                    }

                    AddContactSearchResults.Error -> item(key = "error") {
                        HintText(stringResource(RCommon.string.new_chat_search_error))
                    }

                    AddContactSearchResults.Idle -> Unit
                }
            }
        }
    }
}

private fun LazyListScope.sectionHeader(key: String, textRes: Int) {
    item(key = key) {
        NovaText(
            modifier = Modifier.padding(
                start = PolkadotTheme.spacings.large,
                end = PolkadotTheme.spacings.large,
                top = PolkadotTheme.spacings.large,
                bottom = PolkadotTheme.spacings.small,
            ),
            text = stringResource(textRes),
            style = PolkadotTheme.typography.body.mediumEmphasized,
            color = PolkadotTheme.colors.fg.secondary,
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(PolkadotTheme.colors.bg.action.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modifier = Modifier.size(22.dp),
                imageVector = icon,
                contentDescription = null,
                tint = PolkadotTheme.colors.fg.staticWhite,
            )
        }
        NovaText(
            text = title,
            style = PolkadotTheme.typography.body.largeEmphasized,
            color = PolkadotTheme.colors.fg.primary,
        )
    }
}

@Composable
private fun PersonRow(avatar: AvatarUiModel, title: String, loading: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !loading, onClick = onClick)
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        PolkadotAvatar(model = avatar, modifier = Modifier.size(44.dp))
        NovaText(
            modifier = Modifier.weight(1f),
            text = title,
            style = PolkadotTheme.typography.body.large,
            color = PolkadotTheme.colors.fg.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (loading) NovaCircularProgressIndicator(modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun HintText(text: String) {
    NovaText(
        modifier = Modifier.padding(PolkadotTheme.spacings.large),
        text = text,
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.secondary,
    )
}
