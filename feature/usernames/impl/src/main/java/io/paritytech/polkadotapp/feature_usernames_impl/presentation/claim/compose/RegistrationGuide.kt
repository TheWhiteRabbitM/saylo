package io.paritytech.polkadotapp.feature_usernames_impl.presentation.claim.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonShape
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_usernames_api.presentation.ClaimUsernameTestTags
import io.paritytech.polkadotapp.feature_usernames_impl.presentation.claim.ClaimUsernameContract
import io.paritytech.polkadotapp.feature_usernames_impl.presentation.claim.ClaimUsernameFieldState
import io.paritytech.polkadotapp.feature_usernames_impl.presentation.claim.ClaimUsernameState
import io.paritytech.polkadotapp.feature_usernames_impl.presentation.claim.toPresentationError
import io.paritytech.polkadotapp.feature_usernames_impl.presentation.common.PickUpDropLink

/** Takes someone without a registered name through the official app and back, in place of the name picker. */
@Composable
internal fun RegistrationGuide(state: ClaimUsernameState, contract: ClaimUsernameContract) {
    if (state.showRecoverOption) {
        NewUserGuide(
            onOfficialAppClick = contract::onOfficialAppClicked,
            onHavePhraseClick = contract::onRecoverClicked,
        )
    } else {
        NoNameYet(
            errorText = (state.fieldState as? ClaimUsernameFieldState.Error)?.error?.toPresentationError()?.message(),
            isChecking = state.isCheckingName,
            onCheckClick = contract::onCheckNameClicked,
            onOfficialAppClick = contract::onOfficialAppClicked,
        )
    }
}

@Composable
private fun NewUserGuide(onOfficialAppClick: () -> Unit, onHavePhraseClick: () -> Unit) {
    GuideLayout(
        title = stringResource(RCommon.string.guide_title),
        description = stringResource(RCommon.string.guide_description),
        content = {
            GuideStep(1, stringResource(RCommon.string.guide_step_register))
            GuideStep(2, stringResource(RCommon.string.guide_step_phrase))
            GuideStep(3, stringResource(RCommon.string.guide_step_return))
            GuideStep(
                4,
                stringResource(
                    RCommon.string.guide_step_activate,
                    stringResource(RCommon.string.device_transfer_receiver_action_no_access),
                    stringResource(RCommon.string.device_transfer_activate_action),
                )
            )
            Note(stringResource(RCommon.string.guide_trust_note))
        },
        buttons = {
            GuideButton(stringResource(RCommon.string.guide_get_official_app), onOfficialAppClick)
            PolkadotTextButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ClaimUsernameTestTags.ONBOARDING_RECOVER_HERE),
                text = stringResource(RCommon.string.guide_have_phrase),
                style = PolkadotButtonStyle.secondary(),
                shape = PolkadotButtonShape.pill,
                onClick = onHavePhraseClick,
            )
            PickUpDropLink()
        },
    )
}

@Composable
private fun NoNameYet(
    errorText: String?,
    isChecking: Boolean,
    onCheckClick: () -> Unit,
    onOfficialAppClick: () -> Unit,
) {
    GuideLayout(
        title = stringResource(RCommon.string.guide_no_name_title),
        description = stringResource(RCommon.string.guide_no_name_description),
        content = {
            errorText?.let {
                NovaText(
                    text = it,
                    style = PolkadotTheme.typography.body.medium,
                    color = PolkadotTheme.colors.fg.error,
                )
            }
        },
        buttons = {
            GuideButton(stringResource(RCommon.string.guide_check_again), onCheckClick, isLoading = isChecking)
            PolkadotTextButton(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(RCommon.string.guide_get_official_app),
                style = PolkadotButtonStyle.secondary(),
                shape = PolkadotButtonShape.pill,
                onClick = onOfficialAppClick,
            )
        },
    )
}

@Composable
private fun GuideLayout(
    title: String,
    description: String,
    content: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
) {
    PolkadotSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = PolkadotTheme.spacings.large),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = PolkadotTheme.spacings.extraLarge),
                verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.large),
            ) {
                NovaText(
                    text = title,
                    style = PolkadotTheme.typography.headline.large,
                    color = PolkadotTheme.colors.fg.primary,
                )
                NovaText(
                    text = description,
                    style = PolkadotTheme.typography.body.large,
                    color = PolkadotTheme.colors.fg.secondary,
                )
                content()
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = PolkadotTheme.spacings.medium),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.medium),
            ) {
                buttons()
            }
        }
    }
}

@Composable
private fun GuideStep(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.medium)) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(PolkadotTheme.colors.bg.surface.container, PolkadotTheme.shapes.full),
            contentAlignment = Alignment.Center,
        ) {
            NovaText(
                text = number.toString(),
                style = PolkadotTheme.typography.body.mediumEmphasized,
                color = PolkadotTheme.colors.fg.primary,
            )
        }
        NovaText(
            modifier = Modifier
                .weight(1f)
                .padding(top = 3.dp),
            text = text,
            style = PolkadotTheme.typography.body.large,
            color = PolkadotTheme.colors.fg.primary,
        )
    }
}

@Composable
private fun Note(text: String) {
    NovaText(
        modifier = Modifier
            .fillMaxWidth()
            .background(PolkadotTheme.colors.bg.surface.container, PolkadotTheme.shapes.large)
            .padding(PolkadotTheme.spacings.large),
        text = text,
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.secondary,
    )
}

@Composable
private fun GuideButton(text: String, onClick: () -> Unit, isLoading: Boolean = false) {
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        text = text,
        loading = isLoading,
        shape = PolkadotButtonShape.pill,
        onClick = onClick,
    )
}

@Preview
@Composable
private fun NewUserGuidePreview() {
    PolkadotTheme { NewUserGuide(onOfficialAppClick = {}, onHavePhraseClick = {}) }
}

@Preview
@Composable
private fun NoNameYetPreview() {
    PolkadotTheme { NoNameYet(errorText = null, isChecking = false, onCheckClick = {}, onOfficialAppClick = {}) }
}
