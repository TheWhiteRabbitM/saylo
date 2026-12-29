@file:OptIn(ExperimentalMaterial3Api::class)

package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.bottomsheet.NovaModalBottomSheet
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinOutcome
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupJoinUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupJoinViewModel
import io.paritytech.polkadotapp.common.R as RCommon

/** Above every screen: asks before anything is sent to the owner of a group whose invite link was opened. */
@Composable
fun GroupJoinHost() {
    val viewModel = hiltViewModel<GroupJoinViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    // The sheet still shows the group while it slides away.
    var shown by remember { mutableStateOf(state) }
    if (state != null) shown = state

    NovaModalBottomSheet(isVisible = state != null, onDismissRequest = viewModel::onClose) {
        SayLoProtectedWindow(onLocked = {})
        shown?.let { GroupJoinContent(state = it, onAsk = viewModel::onAsk, onClose = viewModel::onClose) }
    }
}

@Composable
private fun GroupJoinContent(
    state: GroupJoinUiState,
    onAsk: () -> Unit,
    onClose: () -> Unit,
) {
    val step = state.step

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.mediumIncreased),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaText(
            text = if (step is GroupJoinUiState.Step.Done) state.groupName else stringResource(RCommon.string.group_join_title, state.groupName),
            style = PolkadotTheme.typography.title.medium,
            color = PolkadotTheme.colors.fg.primary,
            textAlign = TextAlign.Center,
        )
        VerticalSpacer { small }
        NovaText(
            text = when (step) {
                is GroupJoinUiState.Step.Done -> outcomeText(step.outcome, state.ownerName)
                else -> stringResource(RCommon.string.group_join_description, state.ownerName)
            },
            style = PolkadotTheme.typography.body.medium,
            color = PolkadotTheme.colors.fg.secondary,
            textAlign = TextAlign.Center,
        )
        if (step == GroupJoinUiState.Step.Failed) {
            VerticalSpacer { small }
            NovaText(
                text = stringResource(RCommon.string.group_join_failed),
                style = PolkadotTheme.typography.body.small,
                color = PolkadotTheme.colors.fg.error,
                textAlign = TextAlign.Center,
            )
        }
        VerticalSpacer { large }
        if (step is GroupJoinUiState.Step.Done) {
            PolkadotButton(modifier = Modifier.fillMaxWidth(), onClick = onClose) {
                NovaText(text = stringResource(RCommon.string.common_got_it))
            }
        } else {
            PolkadotButton(
                modifier = Modifier.fillMaxWidth(),
                loading = step == GroupJoinUiState.Step.Sending,
                onClick = onAsk,
            ) {
                NovaText(text = stringResource(RCommon.string.group_join_ask))
            }
            VerticalSpacer { small }
            PolkadotTextButton(
                modifier = Modifier.fillMaxWidth(),
                style = PolkadotButtonStyle.ghost(),
                text = stringResource(RCommon.string.common_cancel),
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun outcomeText(outcome: SayLoJoinOutcome, ownerName: String): String = when (outcome) {
    SayLoJoinOutcome.ASKED -> stringResource(RCommon.string.group_join_asked)
    SayLoJoinOutcome.WAITING_FOR_CHAT -> stringResource(RCommon.string.group_join_waiting, ownerName)
    SayLoJoinOutcome.OWN_LINK -> stringResource(RCommon.string.group_join_own)
    SayLoJoinOutcome.NO_CHAT -> stringResource(RCommon.string.group_join_no_chat)
}
