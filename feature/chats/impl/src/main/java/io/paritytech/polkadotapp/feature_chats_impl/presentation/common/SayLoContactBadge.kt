package io.paritytech.polkadotapp.feature_chats_impl.presentation.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.brand.SayLoMark
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.common.R as RCommon

/** Shown next to the name of a contact that has been seen using SayLo. */
@Composable
internal fun SayLoContactBadge() {
    Icon(
        modifier = Modifier.size(width = 12.dp, height = 15.dp),
        imageVector = SayLoMark,
        contentDescription = stringResource(RCommon.string.saylo_contact_badge),
        tint = PolkadotTheme.colors.fg.link,
    )
}
