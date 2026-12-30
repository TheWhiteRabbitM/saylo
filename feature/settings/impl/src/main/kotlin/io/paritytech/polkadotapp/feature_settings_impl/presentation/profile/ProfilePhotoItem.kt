package io.paritytech.polkadotapp.feature_settings_impl.presentation.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.PhotoSolid
import io.paritytech.polkadotapp.design.components.image.NovaAsyncImage
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuListScope
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.MyProfilePhoto
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem
import io.paritytech.polkadotapp.common.R as RCommon

/** The photo SayLo contacts see. */
@Composable
internal fun PolkadotMenuListScope.ProfilePhotoItem() {
    // Previews have no Hilt application to take the view model from.
    if (!LocalInspectionMode.current) ProfilePhotoItem(hiltViewModel())
}

@Composable
private fun PolkadotMenuListScope.ProfilePhotoItem(viewModel: ProfilePhotoViewModel) {
    val photo by viewModel.photo.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val hasFailed by viewModel.hasFailed.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia(), viewModel::onPicked)

    SettingsMenuItem(
        icon = NovaIcons.PhotoSolid,
        title = stringResource(RCommon.string.settings_photo),
        label = stringResource(if (photo.photo == null) RCommon.string.settings_visible_name_not_set else RCommon.string.settings_photo_set),
        onClick = { isOpen = true },
    )

    if (isOpen && mode != SayLoSessionMode.LOCKED) {
        ProfilePhotoDialog(
            photo = photo,
            hasFailed = hasFailed,
            onChoose = {
                viewModel.onPickerOpened()
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onUseAppPhoto = viewModel::onUseAppPhoto,
            onRemove = viewModel::onRemove,
            onDismiss = { isOpen = false },
        )
    }
}

@Composable
private fun ProfilePhotoDialog(
    photo: MyProfilePhoto,
    hasFailed: Boolean,
    onChoose: () -> Unit,
    onUseAppPhoto: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PolkadotTheme.colors.bg.surface.container,
        title = {
            SayLoProtectedWindow(onLocked = onDismiss)
            NovaText(text = stringResource(RCommon.string.settings_photo))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small)) {
                photo.photo?.let { bytes ->
                    NovaAsyncImage(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(96.dp)
                            .clip(PolkadotTheme.shapes.full),
                        model = bytes,
                        contentScale = ContentScale.Crop,
                    )
                }
                NovaText(
                    text = stringResource(RCommon.string.settings_photo_description),
                    style = PolkadotTheme.typography.body.medium,
                    color = PolkadotTheme.colors.fg.secondary,
                )
                if (hasFailed) {
                    NovaText(
                        text = stringResource(RCommon.string.settings_photo_failed),
                        style = PolkadotTheme.typography.body.medium,
                        color = PolkadotTheme.colors.fg.error,
                    )
                }
                Action(stringResource(RCommon.string.settings_photo_choose), onChoose)
                photo.offeredBy?.let { app ->
                    if (photo.isFromApp) {
                        NovaText(
                            text = stringResource(RCommon.string.settings_photo_follows, app),
                            style = PolkadotTheme.typography.body.medium,
                            color = PolkadotTheme.colors.fg.secondary,
                        )
                    } else {
                        Action(stringResource(RCommon.string.settings_photo_use_app, app), onUseAppPhoto)
                    }
                }
                if (photo.photo != null) Action(stringResource(RCommon.string.settings_photo_remove), onRemove, isDestructive = true)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                NovaText(text = stringResource(RCommon.string.common_done), color = PolkadotTheme.colors.fg.link)
            }
        },
    )
}

@Composable
private fun Action(text: String, onClick: () -> Unit, isDestructive: Boolean = false) {
    TextButton(onClick = onClick) {
        NovaText(text = text, color = if (isDestructive) PolkadotTheme.colors.fg.error else PolkadotTheme.colors.fg.link)
    }
}
