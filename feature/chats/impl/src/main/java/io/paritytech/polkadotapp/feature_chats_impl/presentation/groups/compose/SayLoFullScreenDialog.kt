package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose

import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import androidx.compose.runtime.remember
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonShape
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButton
import io.paritytech.polkadotapp.design.components.button.icon.PolkadotIconButtonSize
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.ArrowLeft
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

/** Full-screen page shown above the current tab, with a back arrow and a title, closed by system back. */
@Composable
internal fun SayLoFullScreenDialog(
    title: String,
    onDismiss: () -> Unit,
    animateExit: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shown = remember { MutableTransitionState(false) }
    var closing by remember { mutableStateOf(false) }
    shown.targetState = !closing
    val requestClose = { if (animateExit) closing = true else onDismiss() }
    if (closing && shown.isIdle && !shown.currentState) {
        LaunchedEffect(Unit) { onDismiss() }
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SayLoProtectedWindow(onLocked = onDismiss)
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn(tween(EnterMillis)) + slideInHorizontally(tween(EnterMillis)) { width -> width / 5 },
            exit = fadeOut(tween(ExitMillis)) + slideOutHorizontally(tween(ExitMillis)) { width -> width / 5 },
        ) {
        PolkadotSurface(
            modifier = Modifier.fillMaxSize(),
            color = PolkadotTheme.colors.bg.surface.main,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
            ) {
                val backDescription = stringResource(RCommon.string.common_back)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PolkadotTheme.spacings.small, vertical = PolkadotTheme.spacings.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PolkadotIconButton(
                        modifier = Modifier.semantics { contentDescription = backDescription },
                        icon = NovaIcons.ArrowLeft,
                        onClick = requestClose,
                        style = PolkadotButtonStyle.ghost(),
                        size = PolkadotIconButtonSize.small(),
                        shape = PolkadotButtonShape.pill,
                    )
                    NovaText(
                        modifier = Modifier.padding(start = PolkadotTheme.spacings.small),
                        text = title,
                        style = PolkadotTheme.typography.title.medium,
                        color = PolkadotTheme.colors.fg.primary,
                    )
                }
                content()
            }
        }
        }
    }
}

private const val EnterMillis = 260
private const val ExitMillis = 180
