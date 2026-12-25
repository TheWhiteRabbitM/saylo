package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.input

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.MicOutlined
import io.paritytech.polkadotapp.design.components.icon.vectors.Send
import io.paritytech.polkadotapp.design.components.icon.vectors.Trash
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceBars
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceRecordingState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.asVoiceTime
import io.paritytech.polkadotapp.common.R as RCommon

private const val LIVE_BARS = 40
private val ICON_SIZE = 18.dp

@Immutable
internal class VoiceInput(
    val recording: VoiceRecordingState?,
    val onStart: () -> Unit,
    val onDiscard: () -> Unit,
    val onSend: () -> Unit,
)

internal val LocalVoiceInput = staticCompositionLocalOf<VoiceInput?> { null }

@Composable
internal fun VoiceStartButton(onClick: () -> Unit) {
    RoundButton(
        icon = NovaIcons.MicOutlined,
        label = RCommon.string.voice_record,
        background = Color.Transparent,
        tint = PolkadotTheme.colors.fg.secondary,
        onClick = onClick,
    )
}

@Composable
internal fun VoiceRecordingBar(recording: VoiceRecordingState, voice: VoiceInput) {
    PolkadotSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(PolkadotTheme.spacings.small),
        color = PolkadotTheme.colors.bg.surface.container,
        shape = PolkadotTheme.shapes.full,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(
                icon = NovaIcons.Trash,
                label = RCommon.string.voice_discard,
                background = Color.Transparent,
                tint = PolkadotTheme.colors.fg.error,
                onClick = voice.onDiscard,
            )

            NovaText(
                text = recording.elapsed.asVoiceTime(),
                style = PolkadotTheme.typography.paragraph.large,
                color = if (recording.isCapturing) PolkadotTheme.colors.fg.primary else PolkadotTheme.colors.fg.secondary,
            )

            VoiceBars(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp),
                bars = recording.levels,
                slots = LIVE_BARS,
                progress = { 1f },
                color = PolkadotTheme.colors.fg.primary,
                restColor = PolkadotTheme.colors.fg.tertiary,
            )

            RoundButton(
                icon = NovaIcons.Send,
                label = RCommon.string.common_send,
                background = PolkadotTheme.colors.bg.action.primary,
                tint = PolkadotTheme.colors.fg.staticWhite,
                onClick = voice.onSend,
            )
        }
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    @StringRes label: Int,
    background: Color,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(PolkadotTheme.spacings.small)
            .size(36.dp)
            .clip(PolkadotTheme.shapes.full)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(ICON_SIZE),
            imageVector = icon,
            contentDescription = stringResource(label),
            tint = tint,
        )
    }
}
