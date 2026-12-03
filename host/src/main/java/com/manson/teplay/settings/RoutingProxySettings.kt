// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import androidx.compose.runtime.Composable
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.network.TeslaHttpMode

/**
 * Optional routing proxy for browsers that refuse private network addresses: a rootless VPN or a
 * rooted hotspot route share the same local listener under a second access address.
 */
@Composable
internal fun RoutingProxySettings(state: SettingsState, actions: SettingsActions) {
    val config = state.tesla
    val enabled = !state.runtime.webBusy && !state.runtime.awaitingVpnConsent
    SettingsChoice(
        state,
        actions,
        ChoiceSetting.TESLA_MODE,
        R.string.settings_connection_mode,
        TeslaHttpMode.entries.map { settingsString(it.labelRes) },
        enabled,
        icon = R.drawable.ic_cfg_route,
    )
    if (config.mode == TeslaHttpMode.VPN) {
        SettingsToggle(
            state,
            actions,
            ToggleSetting.TESLA,
            R.string.settings_enable_vpn,
            R.string.settings_enable_vpn_description,
            enabled,
            icon = R.drawable.ic_cfg_route,
        )
        SettingsStatus(state.runtime.teslaStatus)
        SettingsTextPreference(
            actions,
            TextSetting.TESLA_ADDRESS,
            R.string.settings_access_ip,
            config.vpnAddress,
            enabled,
            icon = R.drawable.ic_cfg_route,
            description = R.string.settings_vpn_description,
            descriptionArgs = listOf(config.vpnAddress, state.httpPort),
        )
        SettingsButton(
            R.string.settings_retry_vpn,
            enabled,
            icon = R.drawable.ic_cfg_route,
            description = R.string.settings_vpn_ports_description,
        ) {
            actions.command(SettingsCommand.ENABLE_VPN)
        }
    } else {
        SettingsButton(
            R.string.settings_request_root,
            enabled && !state.runtime.rootChecking,
            icon = R.drawable.ic_cfg_route,
        ) {
            actions.command(SettingsCommand.REQUEST_ROOT)
        }
        SettingsStatus(state.runtime.rootStatus)
        if (state.runtime.rootGranted) {
            SettingsToggle(
                state,
                actions,
                ToggleSetting.TESLA,
                R.string.settings_enable_root,
                R.string.settings_enable_root_description,
                enabled,
                icon = R.drawable.ic_cfg_route,
            )
            SettingsStatus(state.runtime.teslaStatus)
            SettingsTextPreference(
                actions,
                TextSetting.HTTP_MAPPING,
                R.string.settings_http_mapping,
                config.httpMappingPort.toString(),
                enabled,
                numeric = true,
                displayValue = "${config.httpMappingPort} → ${state.httpPort}",
                icon = R.drawable.ic_cfg_route,
            )
            SettingsTextPreference(
                actions,
                TextSetting.HTTPS_MAPPING,
                R.string.settings_https_mapping,
                config.httpsMappingPort.toString(),
                enabled,
                numeric = true,
                displayValue =
                    "${config.httpsMappingPort} → " +
                        if (state.checked(ToggleSetting.HTTPS)) state.httpsPort.toString()
                        else settingsString(R.string.settings_https_disabled),
                icon = R.drawable.ic_cfg_route,
            )
            SettingsTextPreference(
                actions,
                TextSetting.TESLA_ADDRESS,
                R.string.settings_access_ip,
                config.address,
                enabled,
                icon = R.drawable.ic_cfg_route,
                description = R.string.settings_root_description,
            )
            SettingsButton(R.string.settings_retry_root, enabled, icon = R.drawable.ic_cfg_route) {
                actions.command(SettingsCommand.RETRY_ROOT)
            }
        }
    }
    SettingsButton(R.string.settings_open_hotspot, icon = R.drawable.ic_cfg_wifi) {
        actions.command(SettingsCommand.HOTSPOT_SETTINGS)
    }
}
