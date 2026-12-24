package com.openmausbot.companion.ui

import androidx.compose.ui.res.stringResource

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openmausbot.companion.R
import com.openmausbot.companion.core.ActivityDetail
import com.openmausbot.companion.core.Connection
import com.openmausbot.companion.core.RosterDensity
import com.openmausbot.companion.core.Session
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What little the phone gets to configure — the port of
 * `ios/App/SettingsView.swift`.
 *
 * Almost nothing, on purpose: Phone settings, API keys and pairing all live
 * on the computer, because losing the phone must not mean losing the ability to
 * lock it out (§13). This is a status page with an unpair button.
 *
 * It is also the screen the unpaired home reaches, which is why both actions are
 * optional. `SettingsView(onConnect:)` in `ios/App/SettingsView.swift` does the
 * same thing: someone who answered "Not now" can still get to notifications
 * without first entering the connection flow they just declined, and the parts
 * that need a pairing — routines, unpairing, the address — are simply not there
 * to be pressed.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenRoutines: (() -> Unit)? = null,
    onOpenConnectedApps: (() -> Unit)? = null,
    /** Opens the Instabox/E2B virtual computer on this phone. */
    onOpenVirtualComputer: (() -> Unit)? = null,
) {
    val environment = LocalCompanion.current
    val notifications by environment.notifications.access.collectAsState()
    val activityDetail by environment.chatPreferences.activityDetail.collectAsState()
    val appearanceSkin by environment.chatPreferences.appearanceSkin.collectAsState()
    val rosterDensity by environment.chatPreferences.rosterDensity.collectAsState()

    var choosingActivity by remember { mutableStateOf(false) }
    var choosingAppearance by remember { mutableStateOf(false) }
    var choosingDensity by remember { mutableStateOf(false) }
    var editingQuickReplies by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HeaderBackButton(onBack)
            Text(stringResource(R.string.mobile_settings_c7f73bb5), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider()

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingsSection(stringResource(R.string.vc_title)) {
                // Virtual-only build (1.1.2): no physical-computer name,
                // address, connection status, other-computers list,
                // troubleshooting/reconnect or unpair entry is shown here.
                // The only computer entry is the Instabox/E2B virtual one.
                if (onOpenVirtualComputer != null) {
                    SettingsButton(stringResource(R.string.mobile_settings_open_virtual_computer), onClick = onOpenVirtualComputer)
                } else {
                    Footnote(stringResource(R.string.vc_intro))
                }
            }

            SettingsSection(stringResource(R.string.mobile_settings_notifications_section)) {
                SettingsRow(
                    stringResource(R.string.mobile_settings_status_label),
                    localizedNotificationStatus(notifications),
                )
                SettingsButton(
                    text = localizedNotificationButton(notifications),
                    enabled = NotificationPermissionController.buttonEnabled(notifications),
                    onClick = environment.notifications::act,
                )
                Footnote(stringResource(R.string.mobile_settings_notifications_footer))
            }

            SettingsSection(stringResource(R.string.mobile_settings_background_connection)) {
                val alwaysOnEnabled by environment.alwaysOnEnabled.collectAsState()
                SettingsRow(
                    stringResource(R.string.mobile_settings_status_label),
                    stringResource(if (alwaysOnEnabled) R.string.mobile_settings_always_on else R.string.mobile_settings_only_while_open),
                )
                SettingsButton(
                    text = stringResource(if (alwaysOnEnabled) R.string.mobile_settings_turn_off else R.string.mobile_settings_turn_on),
                    onClick = environment.onToggleAlwaysOn,
                )
                Footnote(
                    if (alwaysOnEnabled) {
                        stringResource(R.string.mobile_settings_background_on_description)
                    } else {
                        stringResource(R.string.mobile_settings_background_off_description)
                    },
                )
            }

            SettingsSection(stringResource(R.string.mobile_settings_chat_section)) {
                SettingsRow(stringResource(R.string.mobile_settings_activity_label), localizedActivityLabel(activityDetail))
                SettingsButton(stringResource(R.string.mobile_settings_change_activity_detail)) { choosingActivity = true }
                SettingsButton(stringResource(R.string.mobile_quick_replies_c14223c4)) { editingQuickReplies = true }
                Footnote(localizedActivityCaption(activityDetail))
            }

            // Per device, like the desktop's sidebar density: a phone and a
            // laptop have different room for a list.
            SettingsSection("Threads list") {
                SettingsRow("List density", localizedMobileCopy(rosterDensity.label))
                SettingsButton("Change list density") { choosingDensity = true }
                Footnote(rosterDensity.caption)
            }

            SettingsSection(stringResource(R.string.mobile_settings_appearance)) {
                SettingsRow(stringResource(R.string.mobile_settings_skin), appearanceSkin.label)
                SettingsButton(stringResource(R.string.mobile_settings_choose_skin)) { choosingAppearance = true }
            }

            // Routine schedules live on the computer this phone is bound to.
            // With no binding there is nothing to schedule against, so the row
            // is absent rather than present and dead.
            if (onOpenRoutines != null || onOpenConnectedApps != null) {
                SettingsSection(stringResource(R.string.mobile_settings_workspace_section)) {
                    onOpenRoutines?.let { openRoutines ->
                        SettingsButton(
                            text = stringResource(R.string.mobile_threads_routines_65d7efcd),
                            icon = R.drawable.ic_schedule,
                            onClick = openRoutines,
                        )
                    }
                    onOpenConnectedApps?.let { openConnectedApps ->
                        SettingsButton(
                            text = stringResource(R.string.mobile_connected_apps_8ab72a8e),
                            onClick = openConnectedApps,
                        )
                    }
                    Footnote(stringResource(R.string.mobile_settings_workspace_footer))
                }
            }

            SettingsSection(stringResource(R.string.mobile_settings_not_here)) {
                Footnote(stringResource(R.string.mobile_settings_not_here_body))
            }
        }
    }

    if (choosingActivity) {
        ChoiceDialog(
            title = "Activity detail",
            options = ActivityDetail.entries,
            selected = activityDetail,
            label = { it.label },
            caption = { it.caption },
            onChoose = environment.chatPreferences::setActivityDetail,
            onDismiss = { choosingActivity = false },
        )
    }

    if (choosingDensity) {
        ChoiceDialog(
            title = "List density",
            options = RosterDensity.entries,
            selected = rosterDensity,
            label = { it.label },
            caption = { it.caption },
            onChoose = environment.chatPreferences::setRosterDensity,
            onDismiss = { choosingDensity = false },
        )
    }

    if (choosingAppearance) {
        AlertDialog(
            onDismissRequest = { choosingAppearance = false },
            title = { Text(stringResource(R.string.mobile_settings_choose_skin)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppearanceSkin.entries.forEach { skin ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = MIN_TOUCH_TARGET)
                                .selectable(
                                    selected = skin == appearanceSkin,
                                    role = Role.RadioButton,
                                    onClick = {
                                        environment.chatPreferences.setAppearanceSkin(skin)
                                        choosingAppearance = false
                                    },
                                )
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = skin == appearanceSkin, onClick = null)
                            Text(skin.label, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosingAppearance = false }) { Text(stringResource(R.string.mobile_cancel_77dfd213)) } },
        )
    }

    if (editingQuickReplies) {
        QuickRepliesEditor(
            preferences = environment.chatPreferences,
            onDismiss = { editingQuickReplies = false },
        )
    }
}

/**
 * One choice from a short list, each with the line that explains it. iOS draws
 * a Picker (SettingsView.swift:67-78), which marks the choice already in
 * force; three plain buttons do not, so these are radio rows.
 */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    caption: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedMobileCopy(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MIN_TOUCH_TARGET)
                            .selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                                onClick = {
                                    onChoose(option)
                                    onDismiss()
                                },
                            )
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(localizedMobileCopy(label(option)), textAlign = TextAlign.Start)
                            Text(localizedMobileCopy(caption(option)), fontSize = 12.sp, color = secondaryTint)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mobile_cancel_77dfd213)) } },
    )
}

@Composable
private fun SettingsSection(title: String?, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        title?.let {
            Text(
                text = localizedMobileCopy(it).uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = secondaryTint,
            )
        }
        HorizontalDivider()
        content()
    }
}

@Composable
private fun SettingsRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(localizedMobileCopy(label), fontSize = 15.sp, color = secondaryTint)
        Text(
            text = value,
            fontSize = 15.sp,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
        )
    }
}

@Composable
private fun SettingsButton(
    text: String,
    enabled: Boolean = true,
    destructive: Boolean = false,
    icon: Int? = null,
    /** Drawn at the end of the row — a progress indicator while one is running. */
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val tint = if (destructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH_TARGET),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                Icon(
                    painter = painterResource(it),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = localizedMobileCopy(text),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start,
                color = tint,
            )
            trailing?.invoke()
        }
    }
}

@Composable
private fun Footnote(text: String) {
    Text(text = localizedMobileCopy(text), fontSize = 13.sp, color = secondaryTint)
}

@Composable
private fun localizedNotificationStatus(access: NotificationAccess): String = when (access) {
    NotificationAccess.GRANTED -> stringResource(R.string.mobile_settings_notifications_allowed)
    NotificationAccess.ASKABLE -> stringResource(R.string.mobile_settings_notifications_not_allowed)
    NotificationAccess.BLOCKED -> stringResource(R.string.mobile_settings_notifications_disabled)
}

@Composable
private fun localizedNotificationButton(access: NotificationAccess): String = when (access) {
    NotificationAccess.GRANTED -> stringResource(R.string.mobile_settings_notifications_on)
    NotificationAccess.ASKABLE -> stringResource(R.string.mobile_settings_enable_notifications)
    NotificationAccess.BLOCKED -> stringResource(R.string.mobile_settings_open_notification_settings)
}

@Composable
private fun localizedActivityLabel(detail: ActivityDetail): String = when (detail) {
    ActivityDetail.FULL -> stringResource(R.string.mobile_activity_full)
    ActivityDetail.REDUCED -> stringResource(R.string.mobile_activity_reduced)
    ActivityDetail.HIDDEN -> stringResource(R.string.mobile_activity_hidden)
}

@Composable
private fun localizedActivityCaption(detail: ActivityDetail): String = when (detail) {
    ActivityDetail.FULL -> stringResource(R.string.mobile_activity_full_caption)
    ActivityDetail.REDUCED -> stringResource(R.string.mobile_activity_reduced_caption)
    ActivityDetail.HIDDEN -> stringResource(R.string.mobile_activity_hidden_caption)
}


/**
 * What the Troubleshooting section says before offering to reconnect — the port
 * of `ConnectionSecurityView.troubleshootingText` (`ios/App/SettingsView.swift:445-458`).
 */
internal fun troubleshootingText(status: Session.Status): String = when (status) {
    Session.Status.Live -> "This computer is connected and responding normally."
    Session.Status.Connecting -> "OpenMausBot is trying the saved connection automatically."
    Session.Status.Unauthorized -> "This phone was removed from the computer. Pair it again to reconnect."
    Session.Status.Unpaired -> "This phone is not paired with a computer."
    is Session.Status.Offline -> status.message
}

/**
 * The address with its middle taken out, so a long tailnet name still shows the
 * host and the port it ends in — `shortened` in `ios/App/SettingsView.swift:460-464`.
 */
internal fun shortenedAddress(address: String): String {
    if (address.length <= 14) return address
    val leading = minOf(20, maxOf(8, address.length - 8))
    return address.take(leading) + "…" + address.takeLast(6)
}
