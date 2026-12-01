// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.ui

/**
 * The whole console is one CarPlay link: a LAN endpoint for the car browser and one iPhone.
 * There is deliberately no source or session list here — teplay never offers another projection mode.
 */
internal enum class TeplayTab(val id: String) { CARPLAY("carplay"), SETTINGS("settings") }

internal enum class TeplayAction {
    OPEN_BROWSER,
    CONNECT_WIRELESS,
    CONNECT_USB,
    STOP_CARPLAY,
    CHOOSE_PHONE,
    SHOW_PHONE_DISPLAY,
    OPEN_HOTSPOT_SETTINGS,
    OPEN_AUTHENTICATION,
    STOP_SERVICE,
}

internal data class AddressUi(val description: String, val url: String)

internal data class ConnectionUi(
    val running: Boolean = false,
    val connecting: Boolean = false,
    val streaming: Boolean = false,
    val statusText: String = "",
    val viewerConnected: Boolean = false,
    val hasPhone: Boolean = false,
    val phoneName: String = "",
    val wirelessPreferred: Boolean = true,
    val hotspotHint: String? = null,
    val canConnect: Boolean = true,
    val phoneDisplayAvailable: Boolean = false,
    val phoneDisplayActive: Boolean = false,
)

internal data class TeplayUiState(
    val tab: TeplayTab = TeplayTab.CARPLAY,
    val address: String = "",
    val addressDetail: String = "",
    val otherAddresses: List<AddressUi> = emptyList(),
    val serverRunning: Boolean = false,
    val browserCanOpen: Boolean = false,
    val authenticationError: String? = null,
    val connection: ConnectionUi = ConnectionUi(),
) {
    val hasAuthentication: Boolean get() = authenticationError == null

    val primaryStatus: String
        get() = when {
            connection.streaming -> "CarPlay 已连接"
            connection.running -> "正在连接 iPhone…"
            !hasAuthentication -> "需要导入认证资源"
            serverRunning -> "服务已就绪"
            else -> "正在启动服务…"
        }

    val secondaryStatus: String
        get() = when {
            connection.streaming && connection.viewerConnected -> "iPhone 已连接 · 车机浏览器已接入"
            connection.streaming -> "iPhone 已连接 · 等待车机浏览器打开地址"
            connection.running -> "请在 iPhone 上确认 CarPlay 连接"
            !hasAuthentication -> "导入 identity.pk8 与 certificate.p7b 后即可连接"
            serverRunning -> "在车机浏览器打开上方地址即可开始"
            else -> "正在启动局域网服务…"
        }
}
