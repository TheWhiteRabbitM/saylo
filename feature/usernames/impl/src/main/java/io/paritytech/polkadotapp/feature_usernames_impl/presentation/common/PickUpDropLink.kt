package io.paritytech.polkadotapp.feature_usernames_impl.presentation.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropPage
import io.paritytech.polkadotapp.common.presentation.privacy.rememberSayLoDropEntry
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

/** Picking up a secret drop needs no account, so it is offered to people who cannot register yet. */
@Composable
internal fun PickUpDropLink() {
    // Previews have no Hilt application to take the entry from.
    val entry = if (LocalInspectionMode.current) null else rememberSayLoDropEntry()

    NovaText(
        modifier = Modifier
            .clickable { entry?.open(SayLoDropPage.PICK_UP) }
            .padding(PolkadotTheme.spacings.small),
        text = stringResource(RCommon.string.drop_pick_up_onboarding),
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.link,
        textAlign = TextAlign.Center,
    )
}
