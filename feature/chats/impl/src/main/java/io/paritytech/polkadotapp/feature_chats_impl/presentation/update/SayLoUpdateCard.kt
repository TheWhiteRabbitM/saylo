package io.paritytech.polkadotapp.feature_chats_impl.presentation.update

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.utils.browseUrl
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.update.SayLoUpdate
import io.paritytech.polkadotapp.common.R as RCommon

private const val MAX_NOTES_LINES = 4

@Composable
internal fun SayLoUpdateCard() {
    val viewModel = hiltViewModel<SayLoUpdateViewModel>()
    val offer by viewModel.offer.collectAsStateWithLifecycle()
    val context = LocalContext.current

    offer?.let { update ->
        UpdateCard(
            update = update,
            onDownload = { context.browseUrl(update.downloadUrl) },
            onLater = { viewModel.onLater(update) },
        )
    }
}

@Composable
private fun UpdateCard(
    update: SayLoUpdate,
    onDownload: () -> Unit,
    onLater: () -> Unit,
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
            text = stringResource(RCommon.string.update_title, update.versionName),
            style = PolkadotTheme.typography.body.largeEmphasized,
            color = PolkadotTheme.colors.fg.primary,
        )
        VerticalSpacer { tiny }
        NovaText(
            text = update.notes.ifEmpty { stringResource(RCommon.string.update_text) },
            style = PolkadotTheme.typography.body.medium,
            color = PolkadotTheme.colors.fg.secondary,
            maxLines = MAX_NOTES_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        VerticalSpacer { medium }
        Row(horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small)) {
            PolkadotTextButton(
                modifier = Modifier.weight(1f),
                style = PolkadotButtonStyle.secondary(),
                text = stringResource(RCommon.string.update_later),
                onClick = onLater,
            )
            PolkadotTextButton(
                modifier = Modifier.weight(1f),
                style = PolkadotButtonStyle.primary(),
                text = stringResource(RCommon.string.update_download),
                onClick = onDownload,
            )
        }
    }
}
