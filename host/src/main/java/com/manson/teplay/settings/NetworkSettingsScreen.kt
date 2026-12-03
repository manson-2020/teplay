// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import androidx.compose.runtime.Composable
import com.shilapi.xcertplay.host.R

/**
 * Everything about reaching this device from the head-unit browser: the listeners that serve the
 * page, and the optional routing proxy for browsers that block private network addresses.
 */
@Composable
internal fun NetworkSettingsScreen(state: SettingsState, actions: SettingsActions) {
    SettingsGroup(
        R.string.settings_web_listeners,
        icon = R.drawable.ic_cfg_globe,
        description = R.string.settings_web_description,
    ) {
        WebListenerSettings(state, actions)
    }
    SettingsGroup(
        R.string.settings_routing_proxy,
        icon = R.drawable.ic_cfg_route,
        description = R.string.settings_routing_proxy_description,
    ) {
        RoutingProxySettings(state, actions)
    }
}
