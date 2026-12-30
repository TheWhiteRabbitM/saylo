package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.input

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.GroupClosedReason
import io.paritytech.polkadotapp.common.R as RCommon

@Composable
internal fun ChatFooterGroupClosed(reason: GroupClosedReason) {
    NovaText(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.mediumIncreased),
        text = stringResource(
            when (reason) {
                GroupClosedReason.REMOVED -> RCommon.string.groups_closed_removed
                GroupClosedReason.DISSOLVED -> RCommon.string.groups_closed_dissolved
            }
        ),
        style = PolkadotTheme.typography.body.large,
        color = PolkadotTheme.colors.fg.tertiary,
        textAlign = TextAlign.Center,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ChatFooterGroupClosedPreview() {
    PolkadotTheme {
        ChatFooterGroupClosed(reason = GroupClosedReason.REMOVED)
    }
}
