package io.paritytech.polkadotapp.feature_settings_impl.presentation.share

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropPage
import io.paritytech.polkadotapp.common.presentation.privacy.rememberSayLoDropEntry
import io.paritytech.polkadotapp.common.presentation.share.shareSayLoApp
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Download
import io.paritytech.polkadotapp.design.components.icon.vectors.NewMessage
import io.paritytech.polkadotapp.design.components.icon.vectors.ShareAndroid
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuList
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem
import kotlinx.coroutines.launch
import timber.log.Timber

/** Secret drops, and passing the app itself to someone nearby. */
@Composable
internal fun SayLoShareSection() {
    // Previews have no Hilt application to take the entry from.
    val dropEntry = if (LocalInspectionMode.current) null else rememberSayLoDropEntry()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparingApp by remember { mutableStateOf(false) }
    val shareTitle = stringResource(RCommon.string.share_app_title)
    val shareFailed = stringResource(RCommon.string.share_app_failed)

    PolkadotMenuList(headerText = stringResource(RCommon.string.drop_section)) {
        SettingsMenuItem(
            icon = NovaIcons.NewMessage,
            title = stringResource(RCommon.string.drop_leave_title),
            onClick = { dropEntry?.open(SayLoDropPage.LEAVE) },
        )
        SettingsMenuItem(
            icon = NovaIcons.Download,
            title = stringResource(RCommon.string.drop_pick_up_title),
            onClick = { dropEntry?.open(SayLoDropPage.PICK_UP) },
        )
        SettingsMenuItem(
            icon = NovaIcons.ShareAndroid,
            title = shareTitle,
            label = if (preparingApp) stringResource(RCommon.string.share_app_preparing) else null,
            onClick = {
                if (!preparingApp) {
                    preparingApp = true
                    scope.launch {
                        shareSayLoApp(context, shareTitle).onFailure {
                            Timber.e(it, "Sharing the app failed")
                            Toast.makeText(context, shareFailed, Toast.LENGTH_LONG).show()
                        }
                        preparingApp = false
                    }
                }
            },
        )
    }
}
