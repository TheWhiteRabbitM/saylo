package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.avatar.PolkadotAvatar
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonShape
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButtonSize
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Leave
import io.paritytech.polkadotapp.design.components.icon.vectors.People
import io.paritytech.polkadotapp.design.components.icon.vectors.PeopleOutline
import io.paritytech.polkadotapp.design.components.navigationbar.LocalAppNavigationBarInsets
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.topbar.PolkadotTopBar
import io.paritytech.polkadotapp.design.components.topbar.TopBarTitleSize
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupItemUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupsViewModel

@Composable
fun GroupsScreen() {
    val viewModel = hiltViewModel<GroupsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var newGroupOpen by remember { mutableStateOf(false) }
    var leaveCandidate by remember { mutableStateOf<GroupItemUiModel?>(null) }

    PolkadotSurface {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                PolkadotTopBar(
                    title = stringResource(RCommon.string.bottom_nav_menu_groups),
                    titleSize = TopBarTitleSize.Large,
                )

                if (state.groups.isEmpty()) {
                    GroupsEmpty(modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(LocalAppNavigationBarInsets.current)
                    ) {
                        items(state.groups, key = { it.groupId }) { group ->
                            GroupRow(
                                group = group,
                                onClick = { viewModel.onGroupClick(group) },
                                onLeaveClick = { leaveCandidate = group },
                            )
                        }
                    }
                }
            }

            SayLoFab(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(LocalAppNavigationBarInsets.current)
                    .padding(PolkadotTheme.spacings.large),
                icon = NovaIcons.People,
                description = stringResource(RCommon.string.groups_new_group),
                onClick = {
                    viewModel.onResetSelection()
                    newGroupOpen = true
                },
            )
        }
    }

    if (newGroupOpen) {
        NewGroupDialog(
            state = state,
            onToggleContact = { viewModel.onToggleContact(it.accountId) },
            onCreate = { name -> viewModel.onCreateGroup(name) { newGroupOpen = false } },
            onDismiss = { newGroupOpen = false },
        )
    }

    leaveCandidate?.let { group ->
        AlertDialog(
            onDismissRequest = { leaveCandidate = null },
            title = { NovaText(text = stringResource(RCommon.string.groups_leave_title, group.name)) },
            text = {
                SayLoProtectedWindow(onLocked = { leaveCandidate = null })
                NovaText(text = stringResource(RCommon.string.groups_leave_message))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.onLeaveGroup(group)
                    leaveCandidate = null
                }) { NovaText(text = stringResource(RCommon.string.groups_leave_confirm), color = PolkadotTheme.colors.fg.error) }
            },
            dismissButton = {
                TextButton(onClick = { leaveCandidate = null }) { NovaText(text = stringResource(RCommon.string.common_cancel)) }
            },
            containerColor = PolkadotTheme.colors.bg.surface.container,
        )
    }
}

@Composable
private fun GroupRow(
    group: GroupItemUiModel,
    onClick: () -> Unit,
    onLeaveClick: () -> Unit,
) {
    val leaveDescription = stringResource(RCommon.string.groups_leave_confirm)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PolkadotTheme.spacings.extraMedium, vertical = PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        PolkadotAvatar(model = group.avatar, modifier = Modifier.size(52.dp))
        Column(modifier = Modifier.weight(1f)) {
            NovaText(
                text = group.name,
                style = PolkadotTheme.typography.body.largeEmphasized,
                color = PolkadotTheme.colors.fg.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            NovaText(
                text = pluralStringResource(RCommon.plurals.groups_member_count, group.memberCount, group.memberCount),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
                maxLines = 1,
            )
        }
        PolkadotIconButton(
            modifier = Modifier.semantics { contentDescription = leaveDescription },
            icon = NovaIcons.Leave,
            onClick = onLeaveClick,
            style = PolkadotButtonStyle.ghost(),
            size = PolkadotIconButtonSize.small(),
            shape = PolkadotButtonShape.pill,
        )
    }
}

@Composable
private fun GroupsEmpty(modifier: Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(PolkadotTheme.spacings.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
        ) {
            Icon(
                modifier = Modifier.size(40.dp),
                imageVector = NovaIcons.PeopleOutline,
                contentDescription = null,
                tint = PolkadotTheme.colors.fg.tertiary,
            )
            NovaText(
                text = stringResource(RCommon.string.groups_empty_title),
                style = PolkadotTheme.typography.title.medium,
                color = PolkadotTheme.colors.fg.primary,
                textAlign = TextAlign.Center,
            )
            NovaText(
                text = stringResource(RCommon.string.groups_empty_subtitle),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun SayLoFab(
    modifier: Modifier,
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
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
            imageVector = icon,
            contentDescription = null,
            tint = PolkadotTheme.colors.fg.staticWhite,
        )
    }
}
