// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.shilapi.xcertplay.host.R

@Composable
internal fun HelpSettingsScreen(state: SettingsState, actions: SettingsActions) {
    var fingerprint by remember { mutableStateOf(false) }
    SettingsGroup(
        R.string.settings_permissions_help,
        icon = R.drawable.ic_cfg_shield,
        description = R.string.settings_permissions_description,
    ) {
        SettingsRow(
            settingsString(R.string.settings_fingerprint),
            settingsString(R.string.settings_fingerprint_description),
            "settings:fingerprint",
            icon = R.drawable.ic_cfg_shield,
        ) {
            fingerprint = true
        }
        SettingsButton(R.string.settings_app_permissions, icon = R.drawable.ic_cfg_shield) {
            actions.command(SettingsCommand.APP_PERMISSIONS)
        }
        SettingsButton(R.string.settings_bluetooth_settings, icon = R.drawable.ic_cfg_wifi) {
            actions.command(SettingsCommand.BLUETOOTH_SETTINGS)
        }
        SettingsButton(R.string.settings_wireless_help, icon = R.drawable.ic_cfg_wifi) {
            actions.command(SettingsCommand.WIRELESS_HELP)
        }
    }
    SettingsGroup(
        R.string.settings_about_diagnostics,
        icon = R.drawable.ic_cfg_info,
        description = R.string.settings_licenses,
    ) {
        Text(
            "${settingsString(R.string.app_name)} · ${state.runtime.version}",
            style = MaterialTheme.typography.bodyLarge,
        )
        SettingsButton(
            if (state.runtime.exporting) R.string.settings_exporting else R.string.settings_export,
            !state.runtime.exporting,
            icon = R.drawable.ic_cfg_info,
            description =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) R.string.settings_export_downloads
                else R.string.settings_export_document,
        ) {
            actions.command(SettingsCommand.EXPORT_REPORT)
        }
    }
    SettingsGroup(R.string.settings_open_source, icon = R.drawable.ic_cfg_code) {
        SettingsRow(
            settingsString(R.string.settings_source),
            "github.com/manson/teplay",
            "settings:source",
            icon = R.drawable.ic_cfg_code,
        ) {
            actions.command(SettingsCommand.SOURCE)
        }
    }
    if (fingerprint)
        AlertDialog(
            onDismissRequest = { fingerprint = false },
            title = { Text(settingsString(R.string.settings_fingerprint)) },
            text = {
                Text(
                    if (!state.checked(ToggleSetting.HTTPS))
                        settingsString(R.string.settings_fingerprint_disabled)
                    else
                        state.runtime.fingerprint?.let {
                            settingsString(R.string.settings_fingerprint_value, it)
                        } ?: settingsString(R.string.settings_fingerprint_pending)
                )
            },
            confirmButton = {
                TextButton(onClick = { fingerprint = false }) {
                    Text(settingsString(R.string.settings_close))
                }
            },
        )
}
