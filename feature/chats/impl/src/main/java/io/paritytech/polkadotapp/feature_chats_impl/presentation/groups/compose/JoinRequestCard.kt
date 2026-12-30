package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupInvitesViewModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.AnswerStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.JoinRequestUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.JoinRequestsViewModel
import io.paritytech.polkadotapp.common.R as RCommon

/** The oldest request to join [groupId], or any of our groups when it is null; the next one takes its place once it is answered. */
@Composable
internal fun FirstJoinRequestCard(groupId: String?) {
    val viewModel = hiltViewModel<JoinRequestsViewModel>()
    val allRequests by viewModel.requests.collectAsStateWithLifecycle()
    val requests = allRequests.filter { groupId == null || it.request.groupId == groupId }

    requests.firstOrNull()?.let { first ->
        JoinRequestCard(
            model = first,
            moreCount = requests.size - 1,
            onAccept = { viewModel.onAccept(first.request) },
            onDecline = { viewModel.onDecline(first.request) },
        )
    }
}

@Composable
internal fun JoinRequestCard(
    model: JoinRequestUiModel,
    moreCount: Int,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) = AnswerCard(
    question = stringResource(RCommon.string.group_join_request_text, model.memberName, model.groupName),
    note = if (moreCount > 0) stringResource(RCommon.string.group_join_request_more, moreCount) else null,
    status = model.status,
    onAccept = onAccept,
    onDecline = onDecline,
)

/** The oldest invite to a group, only from [inviter] unless that is null. */
@Composable
internal fun FirstGroupInviteCard(inviter: String?) {
    val viewModel = hiltViewModel<GroupInvitesViewModel>()
    val invites by viewModel.invites.collectAsStateWithLifecycle()

    invites.firstOrNull { inviter == null || it.inviter == inviter }?.let { first ->
        AnswerCard(
            question = stringResource(RCommon.string.group_invite_received_text, first.inviterName, first.groupName),
            note = stringResource(RCommon.string.group_invite_received_note),
            status = first.status,
            onAccept = { viewModel.onAccept(first.groupId) },
            onDecline = { viewModel.onDecline(first.groupId) },
        )
    }
}

@Composable
private fun AnswerCard(
    question: String,
    note: String?,
    status: AnswerStatus,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small)
            .clip(PolkadotTheme.shapes.mediumIncreased)
            .background(PolkadotTheme.colors.bg.surface.container)
            .padding(PolkadotTheme.spacings.large),
    ) {
        NovaText(
            text = question,
            style = PolkadotTheme.typography.body.largeEmphasized,
            color = PolkadotTheme.colors.fg.primary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (note != null) {
            VerticalSpacer { tiny }
            NovaText(
                text = note,
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
            )
        }
        if (status == AnswerStatus.FAILED) {
            VerticalSpacer { tiny }
            NovaText(
                text = stringResource(RCommon.string.groups_change_failed),
                style = PolkadotTheme.typography.body.small,
                color = PolkadotTheme.colors.fg.error,
            )
        }
        VerticalSpacer { medium }
        Row(horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small)) {
            PolkadotTextButton(
                modifier = Modifier.weight(1f),
                style = PolkadotButtonStyle.secondary(),
                text = stringResource(RCommon.string.common_decline),
                onClick = onDecline,
            )
            PolkadotButton(
                modifier = Modifier.weight(1f),
                loading = status == AnswerStatus.ACCEPTING,
                onClick = onAccept,
            ) {
                NovaText(text = stringResource(RCommon.string.group_join_accept))
            }
        }
    }
}
