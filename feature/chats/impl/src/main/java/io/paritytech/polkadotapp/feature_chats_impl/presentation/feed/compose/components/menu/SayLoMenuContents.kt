package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.menu

import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ScheduledMessageUiModel
import io.paritytech.polkadotapp.design.components.menu.NovaMenuOptionStyle
import io.paritytech.polkadotapp.design.components.icon.vectors.Trash
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import kotlinx.collections.immutable.ImmutableList
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import android.text.format.DateUtils
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.qr.QrCode
import io.paritytech.polkadotapp.feature_chats_impl.domain.security.securityCodeQrText
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuAction
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import java.util.Calendar
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.privacy.IncognitoKeyboard
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.CheckCircleFilled
import io.paritytech.polkadotapp.design.components.icon.vectors.Clock
import io.paritytech.polkadotapp.design.components.icon.vectors.PhotoSolid
import io.paritytech.polkadotapp.design.components.icon.vectors.ShieldCheck
import io.paritytech.polkadotapp.design.components.icon.vectors.VisibilityOnFilled
import io.paritytech.polkadotapp.design.components.menu.NovaMenuOption
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle

@Composable
internal fun DisappearingTimerContent(
    currentSeconds: Int,
    mayLackSayLo: Boolean,
    onSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.disappearing_title),
        subtitle = stringResource(
            if (mayLackSayLo) RCommon.string.saylo_unknown_peer_note else RCommon.string.disappearing_description
        ),
        onDismiss = onDismiss,
    ) {
        SayLoMessageLifecycle.TIMER_OPTIONS.forEach { seconds ->
            NovaMenuOption(
                text = timerLabel(seconds),
                icon = if (seconds == currentSeconds) NovaIcons.CheckCircleFilled else NovaIcons.Clock,
                onClick = { onSelected(seconds) },
            )
        }
    }
}

@Composable
internal fun timerLabel(seconds: Int): String = when (seconds) {
    0 -> stringResource(RCommon.string.privacy_off)
    3600 -> stringResource(RCommon.string.disappearing_1_hour)
    86_400 -> stringResource(RCommon.string.disappearing_1_day)
    else -> stringResource(RCommon.string.disappearing_1_week)
}

@Composable
internal fun SendingStuckContent(onDismiss: () -> Unit) {
    SheetColumn(
        title = stringResource(RCommon.string.sending_stuck_title),
        subtitle = stringResource(RCommon.string.sending_stuck_description),
        onDismiss = onDismiss,
    ) {
        PolkadotButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            onClick = onDismiss,
        ) {
            NovaText(text = stringResource(RCommon.string.common_got_it))
        }
    }
}

@Composable
internal fun CallNoticeContent(
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.call_notice_title),
        subtitle = stringResource(RCommon.string.call_notice_description),
        onDismiss = onDismiss,
    ) {
        PolkadotButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            onClick = onAccept,
        ) {
            NovaText(text = stringResource(RCommon.string.call_notice_accept))
        }
    }
}

@Composable
internal fun DeleteMessageContent(
    type: ChatMenuType.DeleteMessage,
    onDeleteForMe: () -> Unit,
    onDeleteForEveryone: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.message_delete_title),
        subtitle = stringResource(
            when {
                !type.canDeleteForEveryone -> RCommon.string.message_delete_for_me_note
                type.isGroup -> RCommon.string.message_delete_for_everyone_group_note
                type.canDeleteForMe -> RCommon.string.message_delete_for_everyone_note
                else -> RCommon.string.message_delete_undelivered_note
            }
        ),
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
        ) {
            if (type.canDeleteForEveryone) {
                PolkadotTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    style = PolkadotButtonStyle.destructive(),
                    text = stringResource(RCommon.string.message_delete_for_everyone),
                    onClick = onDeleteForEveryone,
                )
            }
            if (type.canDeleteForMe) {
                PolkadotTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    style = if (type.canDeleteForEveryone) PolkadotButtonStyle.secondary() else PolkadotButtonStyle.destructive(),
                    text = stringResource(RCommon.string.message_delete_for_me),
                    onClick = onDeleteForMe,
                )
            }
        }
    }
}

@Composable
internal fun NoPushInfoContent(onDismiss: () -> Unit) {
    SheetColumn(
        title = stringResource(RCommon.string.no_push_info_title),
        subtitle = stringResource(RCommon.string.no_push_info_description),
        onDismiss = onDismiss,
    ) {
        PolkadotButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            onClick = onDismiss,
        ) {
            NovaText(text = stringResource(RCommon.string.common_got_it))
        }
    }
}

private val SECURITY_QR_SIZE = 180.dp

@Composable
internal fun SecurityCheckContent(
    code: String,
    verified: Boolean,
    onVerifiedChange: (Boolean) -> Unit,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.security_check_title),
        subtitle = stringResource(RCommon.string.security_check_description),
        onDismiss = onDismiss,
    ) {
        QrCode(
            modifier = Modifier.size(SECURITY_QR_SIZE),
            text = securityCodeQrText(code),
        )
        VerticalSpacer { large }
        NovaText(
            modifier = Modifier
                .padding(horizontal = PolkadotTheme.spacings.large)
                .fillMaxWidth()
                .clip(PolkadotTheme.shapes.mediumIncreased)
                .background(PolkadotTheme.colors.bg.surface.container)
                .padding(PolkadotTheme.spacings.large),
            text = code.chunked(24).joinToString("\n"),
            style = PolkadotTheme.typography.title.small.copy(fontFamily = FontFamily.Monospace),
            color = PolkadotTheme.colors.fg.primary,
            textAlign = TextAlign.Center,
        )
        VerticalSpacer { large }
        if (verified) {
            NovaMenuOption(
                text = stringResource(RCommon.string.security_check_verified),
                icon = NovaIcons.ShieldCheck,
                onClick = { onVerifiedChange(false) },
            )
        } else {
            PolkadotButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PolkadotTheme.spacings.large),
                onClick = onScan,
            ) {
                NovaText(text = stringResource(RCommon.string.security_check_scan))
            }
            VerticalSpacer { small }
            PolkadotTextButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PolkadotTheme.spacings.large),
                style = PolkadotButtonStyle.ghost(),
                text = stringResource(RCommon.string.security_check_mark_verified),
                onClick = { onVerifiedChange(true) },
            )
        }
    }
}

@Composable
internal fun PollComposerContent(
    onSubmit: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }

    SheetColumn(
        title = stringResource(RCommon.string.groups_poll_new),
        subtitle = null,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
        ) {
            FieldPill(value = question, placeholder = stringResource(RCommon.string.groups_poll_question)) { question = it.take(120) }
            options.forEachIndexed { index, option ->
                FieldPill(
                    value = option,
                    placeholder = stringResource(RCommon.string.groups_poll_option, index + 1),
                ) { value -> options[index] = value.take(80) }
            }
            if (options.size < MAX_POLL_OPTIONS) {
                PolkadotTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    style = PolkadotButtonStyle.ghost(),
                    text = stringResource(RCommon.string.groups_poll_add_option),
                    onClick = { options.add("") },
                )
            }
            VerticalSpacer { small }
            PolkadotButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = question.isNotBlank() && options.count { it.isNotBlank() } >= 2,
                onClick = { onSubmit(question, options.filter { it.isNotBlank() }) },
            ) {
                NovaText(text = stringResource(RCommon.string.groups_poll_send))
            }
        }
    }
}

@Composable
internal fun SendOptionsContent(
    canViewOnce: Boolean,
    mayLackSayLo: Boolean,
    onViewOnce: () -> Unit,
    onSchedule: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.send_options_title),
        subtitle = if (canViewOnce && mayLackSayLo) stringResource(RCommon.string.saylo_unknown_peer_note) else null,
        onDismiss = onDismiss,
    ) {
        if (canViewOnce) {
            NovaMenuOption(
                text = stringResource(RCommon.string.send_view_once),
                icon = NovaIcons.ShieldCheck,
                onClick = onViewOnce,
            )
        }
        NovaMenuOption(
            text = stringResource(RCommon.string.send_schedule_1h),
            icon = NovaIcons.Clock,
            onClick = { onSchedule(HOUR_MS) },
        )
        NovaMenuOption(
            text = stringResource(RCommon.string.send_schedule_3h),
            icon = NovaIcons.Clock,
            onClick = { onSchedule(3 * HOUR_MS) },
        )
        NovaMenuOption(
            text = stringResource(RCommon.string.send_schedule_tomorrow),
            icon = NovaIcons.Clock,
            onClick = { onSchedule(untilTomorrowNine()) },
        )
    }
}

@Composable
internal fun PhotoSendOptionsContent(
    mayLackSayLo: Boolean,
    onSend: (viewOnce: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.photo_send_title),
        subtitle = if (mayLackSayLo) stringResource(RCommon.string.saylo_unknown_peer_note) else null,
        onDismiss = onDismiss,
    ) {
        NovaMenuOption(
            text = stringResource(RCommon.string.photo_send_normal),
            icon = NovaIcons.PhotoSolid,
            onClick = { onSend(false) },
        )
        NovaMenuOption(
            text = stringResource(RCommon.string.send_view_once),
            icon = NovaIcons.VisibilityOnFilled,
            onClick = { onSend(true) },
        )
    }
}

@Composable
internal fun ScheduledMessagesContent(
    messages: ImmutableList<ScheduledMessageUiModel>,
    onCancel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    SheetColumn(
        title = stringResource(RCommon.string.schedule_list_title),
        subtitle = stringResource(RCommon.string.schedule_list_description),
        onDismiss = onDismiss,
    ) {
        messages.forEach { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
                horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    NovaText(
                        text = message.text,
                        style = PolkadotTheme.typography.body.large,
                        color = PolkadotTheme.colors.fg.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    NovaText(
                        text = DateUtils.formatDateTime(context, message.sendAt, SCHEDULED_TIME_FORMAT),
                        style = PolkadotTheme.typography.body.small,
                        color = PolkadotTheme.colors.fg.secondary,
                    )
                }
                NovaIcon(
                    modifier = Modifier
                        .clip(PolkadotTheme.shapes.full)
                        .clickable(role = Role.Button) { onCancel(message.id) }
                        .padding(PolkadotTheme.spacings.smallIncreased)
                        .size(20.dp),
                    imageVector = NovaIcons.Trash,
                    contentDescription = stringResource(RCommon.string.schedule_cancel),
                    tint = PolkadotTheme.colors.fg.error,
                )
            }
        }
    }
}

@Composable
internal fun DiscardVoiceContent(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.voice_unsent_title),
        subtitle = stringResource(RCommon.string.voice_unsent_text),
        onDismiss = onDismiss,
    ) {
        NovaMenuOption(
            text = stringResource(RCommon.string.voice_discard),
            icon = NovaIcons.Trash,
            style = NovaMenuOptionStyle.Destructive,
            onClick = onConfirm,
        )
    }
}

@Composable
internal fun TelegramResendContent(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    SheetColumn(
        title = stringResource(RCommon.string.telegram_resend_title),
        subtitle = stringResource(RCommon.string.telegram_resend_description),
        onDismiss = onDismiss,
    ) {
        PolkadotTextButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            text = stringResource(RCommon.string.telegram_resend),
            onClick = onConfirm,
        )
    }
}

@Composable
internal fun HideNeedsPinContent(onDismiss: () -> Unit) {
    SheetColumn(
        title = stringResource(RCommon.string.chat_hide),
        subtitle = stringResource(RCommon.string.chat_hide_needs_pin),
        onDismiss = onDismiss,
    ) {}
}

private const val SCHEDULED_TIME_FORMAT = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL

@Composable
private fun FieldPill(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    IncognitoKeyboard {
        PolkadotInputField(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PolkadotTheme.shapes.full)
                .background(PolkadotTheme.colors.bg.surface.container)
                .padding(horizontal = PolkadotTheme.spacings.mediumIncreased, vertical = PolkadotTheme.spacings.extraMedium),
            value = value,
            onValueChange = onValueChange,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            placeholder = { NovaText(text = placeholder, color = PolkadotTheme.colors.fg.tertiary) },
        )
    }
}

@Composable
private fun SheetColumn(
    title: String,
    subtitle: String?,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = PolkadotTheme.spacings.mediumIncreased),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
            text = title,
            style = PolkadotTheme.typography.title.medium,
            color = PolkadotTheme.colors.fg.primary,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            VerticalSpacer { small }
            NovaText(
                modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.large),
                text = subtitle,
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
                textAlign = TextAlign.Center,
            )
        }
        VerticalSpacer { large }
        content()
        VerticalSpacer { mediumIncreased }
        PolkadotTextButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PolkadotTheme.spacings.large),
            style = PolkadotButtonStyle.ghost(),
            text = stringResource(RCommon.string.common_cancel),
            onClick = onDismiss,
        )
    }
}

private fun untilTomorrowNine(): Long {
    val calendar = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
    }
    return calendar.timeInMillis - System.currentTimeMillis()
}

private const val HOUR_MS = 3_600_000L
private const val MAX_POLL_OPTIONS = 10

class SayLoMenuCallbacks(
    val canViewOnce: Boolean,
    val mayLackSayLo: Boolean,
    val onAction: (ChatMenuAction) -> Unit,
    val onTimerSelected: (Int) -> Unit,
    val onVerifiedChange: (Boolean) -> Unit,
    val onScanSecurityCode: () -> Unit,
    val onCallNoticeAccepted: (withVideo: Boolean) -> Unit,
    val onPollSubmit: (String, List<String>) -> Unit,
    val onSendViewOnce: () -> Unit,
    val onSendPhoto: (viewOnce: Boolean) -> Unit,
    val onScheduleSend: (Long) -> Unit,
    val onMakePrivateAgain: () -> Unit,
    val onCancelScheduled: (String) -> Unit,
    val onDiscardVoiceConfirm: () -> Unit,
    val onDeleteForMe: () -> Unit,
    val onDeleteForEveryone: () -> Unit,
    val onTelegramResendConfirm: () -> Unit,
)
