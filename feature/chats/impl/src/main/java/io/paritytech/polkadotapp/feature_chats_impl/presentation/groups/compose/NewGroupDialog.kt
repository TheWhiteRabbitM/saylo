package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.design.components.avatar.PolkadotAvatar
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Check
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.ContactPickUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.GroupsUiState

internal const val MAX_GROUP_NAME = 40
private const val DISABLED_ALPHA = 0.6f

@Composable
internal fun NewGroupDialog(
    state: GroupsUiState,
    onToggleContact: (ContactPickUiModel) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }

    SayLoFullScreenDialog(title = stringResource(RCommon.string.groups_new_group), onDismiss = onDismiss) {
        PillField(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            value = name,
            onValueChange = { name = it.take(MAX_GROUP_NAME) },
            placeholder = stringResource(RCommon.string.groups_name_placeholder),
        )

        NovaText(
            modifier = Modifier.padding(
                start = PolkadotTheme.spacings.large,
                end = PolkadotTheme.spacings.large,
                top = PolkadotTheme.spacings.large,
                bottom = PolkadotTheme.spacings.small,
            ),
            text = stringResource(RCommon.string.groups_members_section, state.selected.size),
            style = PolkadotTheme.typography.body.mediumEmphasized,
            color = PolkadotTheme.colors.fg.secondary,
        )

        if (state.contacts.isEmpty()) {
            NovaText(
                modifier = Modifier
                    .weight(1f)
                    .padding(PolkadotTheme.spacings.large),
                text = stringResource(RCommon.string.groups_no_contacts),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(state.contacts, key = { it.accountId.toString() }) { contact ->
                    ContactPickRow(
                        contact = contact,
                        selected = contact.accountId in state.selected,
                        onClick = { onToggleContact(contact) },
                    )
                }
            }
        }

        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            text = stringResource(if (state.error) RCommon.string.groups_create_failed else RCommon.string.groups_saylo_only_hint),
            style = PolkadotTheme.typography.body.small,
            color = if (state.error) PolkadotTheme.colors.fg.error else PolkadotTheme.colors.fg.tertiary,
        )

        PolkadotButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PolkadotTheme.spacings.large),
            onClick = { onCreate(name) },
            enabled = name.isNotBlank() && state.selected.isNotEmpty(),
            loading = state.creating,
        ) {
            NovaText(text = stringResource(RCommon.string.groups_create))
        }
    }
}

@Composable
internal fun PillField(
    modifier: Modifier,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PolkadotTheme.shapes.full)
            .background(PolkadotTheme.colors.bg.surface.container)
            .padding(horizontal = PolkadotTheme.spacings.mediumIncreased, vertical = PolkadotTheme.spacings.extraMedium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
    ) {
        leading?.invoke()
        PolkadotInputField(
            modifier = Modifier.weight(1f),
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            placeholder = { NovaText(text = placeholder, color = PolkadotTheme.colors.fg.tertiary) },
        )
    }
}

@Composable
internal fun ContactPickRow(
    contact: ContactPickUiModel,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = contact.usesSayLo, onClick = onClick)
            .alpha(if (contact.usesSayLo) 1f else DISABLED_ALPHA)
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
    ) {
        PolkadotAvatar(model = contact.avatar, modifier = Modifier.size(44.dp))
        Column(modifier = Modifier.weight(1f)) {
            NovaText(
                text = contact.name,
                style = PolkadotTheme.typography.body.large,
                color = PolkadotTheme.colors.fg.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!contact.usesSayLo) {
                NovaText(
                    text = stringResource(RCommon.string.groups_contact_unknown),
                    style = PolkadotTheme.typography.body.small,
                    color = PolkadotTheme.colors.fg.secondary,
                )
            }
        }
        if (contact.usesSayLo) SelectionCircle(selected = selected)
    }
}

@Composable
private fun SelectionCircle(selected: Boolean) {
    val base = Modifier
        .size(24.dp)
        .clip(CircleShape)
    Box(
        modifier = if (selected) {
            base.background(PolkadotTheme.colors.bg.action.primary)
        } else {
            base.border(1.5.dp, PolkadotTheme.colors.fg.tertiary, CircleShape)
        },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                modifier = Modifier.size(16.dp),
                imageVector = NovaIcons.Check,
                contentDescription = null,
                tint = PolkadotTheme.colors.fg.staticWhite,
            )
        }
    }
}
