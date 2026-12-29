package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.qr.QrCode
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.common.R as RCommon

private val InviteQrSize = 260.dp

/** [link] is null until the owner creates one, and again once they turn it off. */
@Composable
internal fun ColumnScope.InviteLinkContent(
    link: String?,
    onCreate: () -> Unit,
    onShare: (String) -> Unit,
    onTurnOff: () -> Unit,
) {
    var isTurningOff by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PolkadotTheme.spacings.large),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaText(
            text = stringResource(RCommon.string.group_invite_description),
            style = PolkadotTheme.typography.body.medium,
            color = PolkadotTheme.colors.fg.secondary,
            textAlign = TextAlign.Center,
        )
        if (link != null) {
            VerticalSpacer { large }
            QrCode(modifier = Modifier.size(InviteQrSize), text = link)
        }
    }

    Column(modifier = Modifier.padding(PolkadotTheme.spacings.large)) {
        if (link == null) {
            PolkadotButton(modifier = Modifier.fillMaxWidth(), onClick = onCreate) {
                NovaText(text = stringResource(RCommon.string.group_invite_create))
            }
        } else {
            PolkadotButton(modifier = Modifier.fillMaxWidth(), onClick = { onShare(link) }) {
                NovaText(text = stringResource(RCommon.string.group_invite_share))
            }
            VerticalSpacer { small }
            PolkadotButton(modifier = Modifier.fillMaxWidth(), style = PolkadotButtonStyle.ghost(), onClick = { isTurningOff = true }) {
                NovaText(text = stringResource(RCommon.string.group_invite_turn_off), color = PolkadotTheme.colors.fg.error)
            }
        }
    }

    if (isTurningOff) {
        ConfirmationDialog(
            title = stringResource(RCommon.string.group_invite_turn_off_title),
            message = stringResource(RCommon.string.group_invite_turn_off_message),
            confirm = stringResource(RCommon.string.group_invite_turn_off),
            onConfirm = {
                isTurningOff = false
                onTurnOff()
            },
            onDismiss = { isTurningOff = false },
        )
    }
}
