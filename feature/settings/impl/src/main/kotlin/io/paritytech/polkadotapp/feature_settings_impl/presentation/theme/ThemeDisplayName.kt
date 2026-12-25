package io.paritytech.polkadotapp.feature_settings_impl.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.designsystem.themes.PolkadotAppTheme

@Composable
internal fun PolkadotAppTheme.displayName(): String = when (this) {
    PolkadotAppTheme.BerlinNight -> stringResource(RCommon.string.theme_name_saylo_night)
    PolkadotAppTheme.BerlinDay -> stringResource(RCommon.string.theme_name_saylo_day)
    else -> id
}
