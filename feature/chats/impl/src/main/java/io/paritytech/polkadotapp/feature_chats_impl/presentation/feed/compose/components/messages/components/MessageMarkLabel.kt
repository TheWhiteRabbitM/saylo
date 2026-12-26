package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Clock
import io.paritytech.polkadotapp.design.components.icon.vectors.VisibilityOnFilled
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.MessageMark
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.RemainingTime
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.RemainingTimeUnit
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.remainingTime
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.secondsLeft
import kotlinx.coroutines.delay
import io.paritytech.polkadotapp.common.R as RCommon

private const val REFRESH_MS = 15_000L
private const val COUNTDOWN_REFRESH_MS = 200L

@Composable
internal fun MessageMarkLabel(
    modifier: Modifier = Modifier,
    mark: MessageMark,
    color: Color,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.tiny)
    ) {
        if (mark.isViewOnce) {
            val description = stringResource(RCommon.string.view_once_label)
            NovaIcon(
                modifier = Modifier
                    .size(14.dp)
                    .clearAndSetSemantics { contentDescription = description },
                imageVector = NovaIcons.VisibilityOnFilled,
                tint = color
            )
        }

        mark.closesAt?.let { ClosingLabel(closesAt = it, color = color) }

        mark.expiresAt?.let { ExpiryLabel(expiresAt = it, color = color) }
    }
}

@Composable
private fun ClosingLabel(closesAt: Long, color: Color) {
    val seconds by produceState(secondsLeft(closesAt, System.currentTimeMillis()), closesAt) {
        while (true) {
            value = secondsLeft(closesAt, System.currentTimeMillis())
            delay(COUNTDOWN_REFRESH_MS)
        }
    }

    NovaText(
        text = stringResource(RCommon.string.time_left_seconds, seconds),
        style = PolkadotTheme.typography.body.smallEmphasized,
        color = color,
        maxLines = 1
    )
}

@Composable
private fun ExpiryLabel(expiresAt: Long, color: Color) {
    val remaining by produceState(remainingTime(expiresAt, System.currentTimeMillis()), expiresAt) {
        while (true) {
            value = remainingTime(expiresAt, System.currentTimeMillis())
            delay(REFRESH_MS)
        }
    }
    val text = remaining.label()
    val description = stringResource(RCommon.string.message_disappears_in, text)

    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraTiny)
    ) {
        NovaIcon(
            modifier = Modifier.size(12.dp),
            imageVector = NovaIcons.Clock,
            tint = color
        )
        NovaText(
            text = text,
            style = PolkadotTheme.typography.body.smallEmphasized,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun RemainingTime.label(): String = when (unit) {
    RemainingTimeUnit.MINUTES -> stringResource(RCommon.string.time_left_minutes, value)
    RemainingTimeUnit.HOURS -> stringResource(RCommon.string.time_left_hours, value)
    RemainingTimeUnit.DAYS -> stringResource(RCommon.string.time_left_days, value)
}
