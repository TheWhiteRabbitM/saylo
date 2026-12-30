package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.ImmutableList
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.JoinRequestUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.JoinRequestsViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.design.components.avatar.PolkadotAvatar
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonShape
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButtonSize
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Close
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.ContactPickUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupMemberUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupMembersUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupMembersViewModel
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow

@Composable
internal fun GroupMembersDialog(
    groupId: String,
    onClose: (hasLeft: Boolean) -> Unit,
) {
    val viewModel = hiltViewModel<GroupMembersViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isAdding by rememberSaveable { mutableStateOf(false) }
    var isInviting by rememberSaveable { mutableStateOf(false) }
    val joinRequestsViewModel = hiltViewModel<JoinRequestsViewModel>()
    val joinRequests by joinRequestsViewModel.requests.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<GroupMemberUiModel?>(null) }
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    var isDissolving by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(groupId) { viewModel.onOpen(groupId) }

    SayLoFullScreenDialog(
        title = stringResource(
            when {
                isAdding -> RCommon.string.groups_add_members
                isInviting -> RCommon.string.group_invite_link
                else -> RCommon.string.groups_info_title
            }
        ),
        onDismiss = {
            when {
                isAdding -> isAdding = false
                isInviting -> isInviting = false
                else -> onClose(false)
            }
        },
        animateExit = !isAdding && !isInviting,
    ) {
        state?.let { group ->
            if (isAdding) {
                AddMembersContent(
                    state = group,
                    onToggle = { viewModel.onToggleContact(it.accountId) },
                    onAdd = { viewModel.onAddSelected { isAdding = false } },
                )
            } else if (isInviting) {
                InviteLinkContent(
                    link = group.inviteLink,
                    onCreate = viewModel::onCreateLink,
                    onShare = viewModel::onShareLink,
                    onTurnOff = viewModel::onTurnOffLink,
                )
            } else {
                MembersContent(
                    state = group,
                    joinRequests = joinRequests.filter { it.request.groupId == groupId }.toImmutableList(),
                    onAcceptRequest = { joinRequestsViewModel.onAccept(it.request) },
                    onDeclineRequest = { joinRequestsViewModel.onDecline(it.request) },
                    onInviteClick = { isInviting = true },
                    onRename = viewModel::onRename,
                    onDescription = viewModel::onDescription,
                    onAddClick = { isAdding = true },
                    onRemoveClick = { removing = it },
                    onLeaveClick = { isLeaving = true },
                    onDissolveClick = { isDissolving = true },
                )
            }
        }
    }

    removing?.let { member ->
        ConfirmationDialog(
            title = stringResource(RCommon.string.groups_remove_title, member.name),
            message = stringResource(RCommon.string.groups_remove_message),
            confirm = stringResource(RCommon.string.groups_remove_confirm),
            onConfirm = {
                viewModel.onRemove(member)
                removing = null
            },
            onDismiss = { removing = null },
        )
    }

    if (isLeaving) {
        ConfirmationDialog(
            title = stringResource(RCommon.string.groups_leave_title, state?.name.orEmpty()),
            message = stringResource(RCommon.string.groups_leave_message),
            confirm = stringResource(RCommon.string.groups_leave_confirm),
            onConfirm = {
                isLeaving = false
                viewModel.onLeave { onClose(true) }
            },
            onDismiss = { isLeaving = false },
        )
    }

    if (isDissolving) {
        ConfirmationDialog(
            title = stringResource(RCommon.string.groups_dissolve_title, state?.name.orEmpty()),
            message = stringResource(RCommon.string.groups_dissolve_message),
            confirm = stringResource(RCommon.string.groups_dissolve_confirm),
            onConfirm = {
                isDissolving = false
                viewModel.onDissolve { onClose(true) }
            },
            onDismiss = { isDissolving = false },
        )
    }
}

@Composable
private fun ColumnScope.MembersContent(
    state: GroupMembersUiState,
    joinRequests: ImmutableList<JoinRequestUiModel>,
    onAcceptRequest: (JoinRequestUiModel) -> Unit,
    onDeclineRequest: (JoinRequestUiModel) -> Unit,
    onInviteClick: () -> Unit,
    onRename: (String) -> Unit,
    onDescription: (String) -> Unit,
    onAddClick: () -> Unit,
    onRemoveClick: (GroupMemberUiModel) -> Unit,
    onLeaveClick: () -> Unit,
    onDissolveClick: () -> Unit,
) {
    if (state.canManage) {
        GroupNameEditor(name = state.name, onRename = onRename)
        GroupDescriptionEditor(description = state.description, onSave = onDescription)
    } else {
        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            text = state.name,
            style = PolkadotTheme.typography.title.medium,
            color = PolkadotTheme.colors.fg.primary,
        )
        if (!state.description.isNullOrBlank()) {
            NovaText(
                modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
                text = state.description,
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
            )
        }
    }

    NovaText(
        modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        text = pluralStringResource(RCommon.plurals.groups_member_count, state.members.size, state.members.size),
        style = PolkadotTheme.typography.body.mediumEmphasized,
        color = PolkadotTheme.colors.fg.secondary,
    )

    LazyColumn(modifier = Modifier.weight(1f)) {
        items(joinRequests, key = { "request:${it.request.member}" }) { request ->
            JoinRequestCard(
                model = request,
                moreCount = 0,
                onAccept = { onAcceptRequest(request) },
                onDecline = { onDeclineRequest(request) },
            )
        }
        items(state.members, key = { it.id }) { member ->
            MemberRow(
                member = member,
                canRemove = state.canManage && !state.isChanging && member.role != GroupMemberUiModel.Role.ME,
                onRemoveClick = { onRemoveClick(member) },
            )
        }
    }

    if (state.hasFailed) ChangeFailedText()

    Column(
        modifier = Modifier.padding(PolkadotTheme.spacings.large),
        verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
    ) {
        if (state.canManage) {
            PolkadotButton(modifier = Modifier.fillMaxWidth(), loading = state.isChanging, onClick = onAddClick) {
                NovaText(text = stringResource(RCommon.string.groups_add_members))
            }
            PolkadotButton(modifier = Modifier.fillMaxWidth(), style = PolkadotButtonStyle.secondary(), onClick = onInviteClick) {
                NovaText(text = stringResource(RCommon.string.group_invite_link))
            }
        }
        PolkadotButton(modifier = Modifier.fillMaxWidth(), style = PolkadotButtonStyle.ghost(), onClick = onLeaveClick) {
            NovaText(text = stringResource(RCommon.string.groups_leave_confirm), color = PolkadotTheme.colors.fg.error)
        }
        if (state.canManage) {
            PolkadotButton(modifier = Modifier.fillMaxWidth(), style = PolkadotButtonStyle.ghost(), onClick = onDissolveClick) {
                NovaText(text = stringResource(RCommon.string.groups_dissolve), color = PolkadotTheme.colors.fg.error)
            }
        }
    }
}

@Composable
private fun GroupNameEditor(name: String, onRename: (String) -> Unit) {
    var edited by rememberSaveable(name) { mutableStateOf(name) }

    Row(
        modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillField(
            modifier = Modifier.weight(1f),
            value = edited,
            onValueChange = { edited = it.take(MAX_GROUP_NAME) },
            placeholder = stringResource(RCommon.string.groups_name_placeholder),
        )
        if (edited.isNotBlank() && edited.trim() != name) {
            TextButton(onClick = { onRename(edited) }) { NovaText(text = stringResource(RCommon.string.common_save)) }
        }
    }
}

@Composable
private fun GroupDescriptionEditor(description: String?, onSave: (String) -> Unit) {
    var edited by rememberSaveable(description) { mutableStateOf(description.orEmpty()) }

    Row(
        modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillField(
            modifier = Modifier.weight(1f),
            value = edited,
            onValueChange = { edited = it.take(MAX_GROUP_DESCRIPTION) },
            placeholder = stringResource(RCommon.string.groups_description_placeholder),
        )
        if (edited.trim() != description.orEmpty()) {
            TextButton(onClick = { onSave(edited) }) { NovaText(text = stringResource(RCommon.string.common_save)) }
        }
    }
}

private const val MAX_GROUP_DESCRIPTION = 500

@Composable
private fun MemberRow(
    member: GroupMemberUiModel,
    canRemove: Boolean,
    onRemoveClick: () -> Unit,
) {
    val status = when (member.role) {
        GroupMemberUiModel.Role.ME -> stringResource(RCommon.string.common_you)
        GroupMemberUiModel.Role.OWNER -> stringResource(RCommon.string.groups_member_owner)
        GroupMemberUiModel.Role.WAITING -> stringResource(RCommon.string.groups_member_waiting)
        GroupMemberUiModel.Role.UNREACHABLE -> stringResource(RCommon.string.groups_member_unreachable)
        GroupMemberUiModel.Role.MEMBER -> null
    }
    val removeDescription = stringResource(RCommon.string.groups_remove_title, member.name)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        PolkadotAvatar(model = member.avatar, modifier = Modifier.size(44.dp))
        Column(modifier = Modifier.weight(1f)) {
            NovaText(
                text = member.name,
                style = PolkadotTheme.typography.body.large,
                color = PolkadotTheme.colors.fg.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (status != null) {
                NovaText(
                    text = status,
                    style = PolkadotTheme.typography.body.small,
                    color = PolkadotTheme.colors.fg.secondary,
                )
            }
        }
        if (canRemove) {
            PolkadotIconButton(
                modifier = Modifier.semantics { contentDescription = removeDescription },
                icon = NovaIcons.Close,
                onClick = onRemoveClick,
                style = PolkadotButtonStyle.ghost(),
                size = PolkadotIconButtonSize.small(),
                shape = PolkadotButtonShape.pill,
            )
        }
    }
}

@Composable
private fun ColumnScope.AddMembersContent(
    state: GroupMembersUiState,
    onToggle: (ContactPickUiModel) -> Unit,
    onAdd: () -> Unit,
) {
    if (state.candidates.isEmpty()) {
        NovaText(
            modifier = Modifier
                .weight(1f)
                .padding(PolkadotTheme.spacings.large),
            text = stringResource(RCommon.string.groups_no_candidates),
            style = PolkadotTheme.typography.body.medium,
            color = PolkadotTheme.colors.fg.secondary,
        )
    } else {
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(state.candidates, key = { it.accountId.toString() }) { contact ->
                ContactPickRow(contact = contact, selected = contact.accountId in state.selected, onClick = { onToggle(contact) })
            }
        }
    }

    if (state.hasFailed) ChangeFailedText()

    PolkadotButton(
        modifier = Modifier
            .fillMaxWidth()
            .padding(PolkadotTheme.spacings.large),
        onClick = onAdd,
        enabled = state.selected.isNotEmpty(),
        loading = state.isChanging,
    ) {
        NovaText(text = stringResource(RCommon.string.groups_add_members))
    }
}

@Composable
private fun ChangeFailedText() {
    NovaText(
        modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
        text = stringResource(RCommon.string.groups_change_failed),
        style = PolkadotTheme.typography.body.small,
        color = PolkadotTheme.colors.fg.error,
    )
}

@Composable
internal fun ConfirmationDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { NovaText(text = title) },
        text = {
            SayLoProtectedWindow(onLocked = onDismiss)
            NovaText(text = message)
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { NovaText(text = confirm, color = PolkadotTheme.colors.fg.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { NovaText(text = stringResource(RCommon.string.common_cancel)) }
        },
        containerColor = PolkadotTheme.colors.bg.surface.container,
    )
}
