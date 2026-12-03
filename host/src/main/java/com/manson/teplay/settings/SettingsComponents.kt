// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manson.teplay.ui.TeplayPalette
import com.shilapi.xcertplay.host.R
import kotlin.math.roundToInt

@Composable
internal fun settingsString(@StringRes id: Int, vararg args: Any) =
    if (args.isEmpty()) stringResource(id) else stringResource(id, *args)

@Composable
internal fun SettingsDescription(@StringRes text: Int, vararg args: Any) {
    Text(
        settingsString(text, *args),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

/** Runtime state under a setting, aligned with the row title. */
@Composable
internal fun SettingsStatus(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 34.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Explanations live in a dialog so a settings page stays a tidy list of rows. */
@Composable
internal fun SettingsInfoButton(title: String, text: String) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val label = settingsString(R.string.settings_info)
    // The default 48dp touch target expands past the box and reaches the row's centre, where a
    // tap is meant for the row's own action.
    val viewConfiguration = LocalViewConfiguration.current
    val compactTargets = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val minimumTouchTargetSize: DpSize get() = DpSize(32.dp, 32.dp)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides compactTargets) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_cfg_info),
                label,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (open)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text(settingsString(R.string.settings_close))
                }
            },
        )
}

@Composable
internal fun SettingsGroup(
    @StringRes title: Int,
    @DrawableRes icon: Int? = null,
    @StringRes description: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null)
                Icon(painterResource(icon), null, Modifier.size(18.dp), tint = TeplayPalette.Accent)
            Text(
                settingsString(title),
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TeplayPalette.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (description != null)
                SettingsInfoButton(settingsString(title), settingsString(description))
        }
        content()
    }
}

@Composable
internal fun SettingsRow(
    title: String,
    value: String,
    tag: String,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    info: String? = null,
    valueTag: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .testTag(tag)
            .semantics(mergeDescendants = true) {}
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null)
            Icon(
                painterResource(icon),
                null,
                Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        // The title takes whatever the value does not need: short values like "10 s" leave the
        // title its full width, so names such as "WebRTC 卡顿容忍时间" stay at the regular size.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = 11.sp,
                        maxFontSize = MaterialTheme.typography.bodyLarge.fontSize,
                    ),
            )
            if (info != null) SettingsInfoButton(title, info)
        }
        Text(
            value,
            // Not weighted: the value is measured first at its natural width and the title row
            // absorbs the rest, so a short value like "10 s" never squeezes a long title. The
            // width cap keeps a long value from claiming the whole row.
            modifier = Modifier.widthIn(max = 140.dp).let { if (valueTag != null) it.testTag(valueTag) else it },
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color =
                if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.outline,
        )
        Icon(
            painterResource(R.drawable.ic_settings_chevron),
            null,
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SettingsToggle(
    state: SettingsState,
    actions: SettingsActions,
    setting: ToggleSetting,
    @StringRes title: Int,
    @StringRes description: Int,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .testTag("toggle:${setting.name}")
            .toggleable(state.checked(setting), enabled = enabled, role = Role.Switch) {
                actions.toggle(setting, it)
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null)
            Icon(
                painterResource(icon),
                null,
                Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                settingsString(title),
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            SettingsInfoButton(settingsString(title), settingsString(description))
        }
        Switch(
            checked = state.checked(setting),
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TeplayPalette.OnAccent,
                checkedTrackColor = TeplayPalette.Accent,
                checkedBorderColor = TeplayPalette.Accent,
                uncheckedThumbColor = TeplayPalette.TextSecondary,
                uncheckedTrackColor = TeplayPalette.PanelElevated,
                uncheckedBorderColor = TeplayPalette.Divider,
            ),
        )
    }
}

@Composable
internal fun SettingsChoice(
    state: SettingsState,
    actions: SettingsActions,
    setting: ChoiceSetting,
    @StringRes title: Int,
    options: List<String>,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    @StringRes description: Int? = null,
    onSelected: (Int) -> Unit = { actions.choice(setting, it) },
) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        settingsString(title),
        options[state.selected(setting)].substringBefore(" · "),
        "choice:${setting.name}",
        enabled,
        icon,
        description?.let { settingsString(it) },
    ) {
        open = true
    }
    if (open)
        SettingsChoiceDialog(
            settingsString(title),
            options,
            state.selected(setting),
            { open = false },
        ) {
            open = false
            onSelected(it)
        }
}

/**
 * A stepped slider over an inclusive integer range. The row shows the current value like every
 * other option; the thumb only appears in the dialog, and the value is committed on save.
 */
@Composable
internal fun SettingsSlider(
    @StringRes title: Int,
    initial: Int,
    range: IntRange,
    step: Int,
    tag: String,
    valueLabel: (Int) -> String,
    onCommit: (Int) -> Unit,
    @DrawableRes icon: Int? = null,
    @StringRes description: Int? = null,
) {
    val stops = ((range.last - range.first) / step).coerceAtLeast(1)
    var index by rememberSaveable(title) {
        mutableIntStateOf(((initial - range.first) / step).coerceIn(0, stops))
    }
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        settingsString(title),
        valueLabel(range.first + index * step),
        tag,
        icon = icon,
        info = description?.let { settingsString(it) },
        valueTag = "$tag:value",
    ) {
        open = true
    }
    if (open)
        SettingsSliderDialog(
            title = settingsString(title),
            initialIndex = index,
            range = range,
            step = step,
            stops = stops,
            tag = tag,
            valueLabel = valueLabel,
            onDismiss = { open = false },
        ) { chosen ->
            open = false
            index = chosen
            onCommit(range.first + chosen * step)
        }
}

@Composable
private fun SettingsSliderDialog(
    title: String,
    initialIndex: Int,
    range: IntRange,
    step: Int,
    stops: Int,
    tag: String,
    valueLabel: (Int) -> String,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var pending by remember { mutableIntStateOf(initialIndex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    valueLabel(range.first + pending * step),
                    modifier = Modifier.fillMaxWidth().testTag("$tag:dialog-value"),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                // The default inactive track is nearly transparent and disappears into the dark
                // dialog, leaving the not-yet-reached stops unreadable.
                Slider(
                    value = pending.toFloat(),
                    modifier = Modifier.fillMaxWidth().testTag("$tag:control"),
                    onValueChange = { pending = it.roundToInt().coerceIn(0, stops) },
                    valueRange = 0f..stops.toFloat(),
                    steps = (stops - 1).coerceAtLeast(0),
                    colors =
                        SliderDefaults.colors(
                            inactiveTrackColor =
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            inactiveTickColor =
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        ),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        valueLabel(range.first),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        valueLabel(range.last),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(pending) }) {
                Text(settingsString(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(settingsString(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun SettingsChoiceDialog(
    title: String,
    options: List<String>,
    selected: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var pending by rememberSaveable(title) { mutableIntStateOf(selected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                options.forEachIndexed { index, option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .testTag("option:$index")
                            .selectable(pending == index, role = Role.RadioButton) {
                                pending = index
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(pending == index, onClick = null)
                        Text(option, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(pending) }) {
                Text(settingsString(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(settingsString(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun SettingsTextPreference(
    actions: SettingsActions,
    setting: TextSetting,
    @StringRes title: Int,
    value: String,
    enabled: Boolean = true,
    secret: Boolean = false,
    numeric: Boolean = false,
    displayValue: String = value,
    @DrawableRes icon: Int? = null,
    @StringRes description: Int? = null,
    descriptionArgs: List<Any> = emptyList(),
) {
    var open by remember { mutableStateOf(false) }
    SettingsRow(
        settingsString(title),
        displayValue,
        "text:${setting.name}",
        enabled,
        icon,
        description?.let { settingsString(it, *descriptionArgs.toTypedArray()) },
    ) {
        open = true
    }
    if (open)
        SettingsTextDialog(
            settingsString(title),
            value,
            secret,
            numeric,
            onDismiss = { open = false },
        ) {
            actions.text(setting, it)
        }
}

@Composable
internal fun SettingsTextDialog(
    title: String,
    initial: String,
    secret: Boolean = false,
    numeric: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    // Passwords stay in memory and are never written into saved-instance-state.
    var value by remember(title) { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var revealed by remember(title) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value,
                {
                    value = it
                    error = null
                },
                modifier = Modifier.fillMaxWidth().testTag("settings:text-input"),
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { message -> { Text(message) } },
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType =
                            if (secret) KeyboardType.Password
                            else if (numeric) KeyboardType.Number else KeyboardType.Text
                    ),
                visualTransformation =
                    if (secret && !revealed) PasswordVisualTransformation()
                    else VisualTransformation.None,
                trailingIcon = {
                    if (secret)
                        IconButton(
                            onClick = { revealed = !revealed },
                            modifier = Modifier.testTag("settings:password-visibility"),
                        ) {
                            Icon(
                                painterResource(
                                    if (revealed) R.drawable.ic_settings_password_hidden
                                    else R.drawable.ic_settings_password_visible
                                ),
                                null,
                            )
                        }
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    error = onSave(value)
                    if (error == null) onDismiss()
                }
            ) {
                Text(settingsString(R.string.settings_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(settingsString(R.string.settings_cancel)) }
        },
    )
}

@Composable
internal fun SettingsButton(
    @StringRes title: Int,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
    @StringRes description: Int? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        OutlinedButton(onClick, Modifier.padding(vertical = 4.dp), enabled = enabled) {
            if (icon != null) {
                Icon(painterResource(icon), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(settingsString(title))
        }
        if (description != null)
            SettingsInfoButton(settingsString(title), settingsString(description))
    }
}

@Composable
internal fun SettingsConfirmation(
    @StringRes title: Int,
    @StringRes message: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(settingsString(title)) },
        text = { Text(settingsString(message)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                }
            ) {
                Text(settingsString(R.string.settings_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(settingsString(R.string.settings_cancel)) }
        },
    )
}
