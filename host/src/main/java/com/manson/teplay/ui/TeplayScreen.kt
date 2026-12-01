// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manson.teplay.settings.SettingsActions
import com.manson.teplay.settings.SettingsDialogHost
import com.manson.teplay.settings.SettingsPlatformDialog
import com.manson.teplay.settings.SettingsRoute
import com.manson.teplay.settings.SettingsViewModel
import com.manson.teplay.ui.theme.TeplayTheme
import com.shilapi.xcertplay.host.R
import kotlinx.coroutines.launch

internal typealias TeplayDispatch = (TeplayAction) -> Unit

/**
 * CarWithin-inspired console: one near-black canvas, inset frosted panels, a status pill, and a
 * single accent action per card. The layout is intentionally shallow — the address and the two
 * connection actions are readable at a glance, which matters while parked in a car.
 */
@Composable
internal fun TeplayScreen(
    state: TeplayUiState,
    settings: SettingsViewModel,
    settingsActions: SettingsActions,
    settingsDialogs: SettingsDialogHost,
    dialogs: TeplayDialogs,
    snackbar: SnackbarHostState,
    dispatch: TeplayDispatch,
    onTab: (TeplayTab) -> Unit,
) {
    TeplayTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = { TeplayBottomBar(state.tab, onTab) },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                val savedPages = rememberSaveableStateHolder()
                savedPages.SaveableStateProvider(state.tab.id) {
                    if (state.tab == TeplayTab.SETTINGS) {
                        SettingsRoute(settings, settingsActions, settingsDialogs, showDialogs = false) {}
                    } else {
                        CarPlayPage(state, snackbar, dispatch)
                    }
                }
            }
        }
        SettingsPlatformDialog(settingsDialogs)
        TeplayDialog(dialogs)
    }
}

@Composable
private fun TeplayBottomBar(tab: TeplayTab, onTab: (TeplayTab) -> Unit) {
    Surface(color = TeplayPalette.PanelSubtle, tonalElevation = 0.dp) {
        NavigationBar(
            containerColor = TeplayPalette.PanelSubtle,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars,
        ) {
            listOf(
                Triple(TeplayTab.CARPLAY, R.string.teplay_tab_carplay, R.drawable.ic_carplay),
                Triple(TeplayTab.SETTINGS, R.string.teplay_tab_settings, R.drawable.ic_server_settings),
            ).forEach { (target, label, icon) ->
                NavigationBarItem(
                    selected = tab == target,
                    onClick = { onTab(target) },
                    icon = { Icon(painterResource(icon), null, Modifier.size(24.dp)) },
                    label = { Text(stringResource(label), fontSize = 12.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = TeplayPalette.Accent,
                        selectedTextColor = TeplayPalette.Accent,
                        unselectedIconColor = TeplayPalette.TextTertiary,
                        unselectedTextColor = TeplayPalette.TextTertiary,
                        indicatorColor = TeplayPalette.Accent.copy(alpha = 0.14f),
                    ),
                    modifier = Modifier.testTag("tab:${target.id}"),
                )
            }
        }
    }
}

@Composable
private fun CarPlayPage(state: TeplayUiState, snackbar: SnackbarHostState, dispatch: TeplayDispatch) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = maxOf(if (maxWidth < 360.dp) 16.dp else 20.dp, (maxWidth - 720.dp) / 2)
        Column(
            Modifier.fillMaxSize().testTag("page:carplay").verticalScroll(rememberScrollState())
                .padding(horizontal = gutter).padding(top = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(state)
            BrowserCard(state, snackbar, dispatch)
            ConnectionCard(state, dispatch)
            if (state.connection.phoneDisplayAvailable) PhoneDisplayCard(state, dispatch)
            if (state.connection.hotspotHint != null) {
                NoticeCard(state.connection.hotspotHint, stringResource(R.string.teplay_open_hotspot)) {
                    dispatch(TeplayAction.OPEN_HOTSPOT_SETTINGS)
                }
            }
            state.authenticationError?.let { error ->
                NoticeCard(error, stringResource(R.string.teplay_import_authentication), tone = TeplayPalette.Warning) {
                    dispatch(TeplayAction.OPEN_AUTHENTICATION)
                }
            }
            Text(
                stringResource(R.string.teplay_audio_note),
                style = MaterialTheme.typography.bodySmall,
                color = TeplayPalette.TextTertiary,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
            TextButton(
                onClick = { dispatch(TeplayAction.STOP_SERVICE) },
                modifier = Modifier.fillMaxWidth().testTag("action:stop-service"),
            ) {
                Text(stringResource(R.string.teplay_stop_service), color = TeplayPalette.Danger)
            }
        }
    }
}

@Composable
private fun Header(state: TeplayUiState) {
    val tone = when {
        state.connection.streaming -> TeplayPalette.Success
        state.connection.running -> TeplayPalette.Warning
        !state.hasAuthentication -> TeplayPalette.Danger
        else -> TeplayPalette.Accent
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "teplay",
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = TeplayPalette.TextPrimary,
            )
            Spacer(Modifier.weight(1f))
            StatusPill(tone, statusText(state))
        }
        Text(state.secondaryHint(), style = MaterialTheme.typography.bodyMedium, color = TeplayPalette.TextSecondary)
        Text(
            stringResource(R.string.teplay_tagline),
            style = MaterialTheme.typography.bodySmall,
            color = TeplayPalette.TextTertiary,
        )
    }
}

@Composable
private fun statusText(state: TeplayUiState): String = stringResource(
    when {
        state.connection.streaming -> R.string.teplay_status_streaming
        state.connection.running -> R.string.teplay_status_connecting
        !state.hasAuthentication -> R.string.teplay_status_auth
        state.serverRunning -> R.string.teplay_status_ready
        else -> R.string.teplay_status_starting
    }
)

@Composable
private fun TeplayUiState.secondaryHint(): String = stringResource(
    when {
        connection.streaming && connection.viewerConnected -> R.string.teplay_hint_streaming_viewer
        connection.streaming -> R.string.teplay_hint_streaming
        connection.running -> R.string.teplay_hint_connecting
        !hasAuthentication -> R.string.teplay_hint_auth
        serverRunning -> R.string.teplay_hint_ready
        else -> R.string.teplay_hint_starting
    }
)

@Composable
private fun StatusPill(tone: Color, text: String) {
    Row(
        Modifier.clip(CircleShape)
            .background(TeplayPalette.Panel.copy(alpha = 0.9f))
            .border(1.dp, TeplayPalette.Divider, CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(tone))
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = TeplayPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PanelCard(
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TeplayPalette.Panel.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, TeplayPalette.Divider.copy(alpha = 0.6f), RoundedCornerShape(22.dp)),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TeplayPalette.TextPrimary)
            }
            content()
        }
    }
}

@Composable
private fun BrowserCard(state: TeplayUiState, snackbar: SnackbarHostState, dispatch: TeplayDispatch) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.teplay_address_copied)
    PanelCard(stringResource(R.string.teplay_card_browser)) {
        Text(
            stringResource(R.string.teplay_card_browser_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TeplayPalette.TextSecondary,
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TeplayPalette.PanelSubtle,
            modifier = Modifier.fillMaxWidth().testTag("home:address").clickable {
                if (state.address.isNotBlank()) {
                    clipboard.setText(AnnotatedString(state.address))
                    scope.launch { snackbar.showSnackbar(copied) }
                }
            },
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    state.address.ifBlank { "—" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (state.serverRunning) TeplayPalette.Accent else TeplayPalette.TextSecondary,
                )
                if (state.addressDetail.isNotBlank()) {
                    Text(state.addressDetail, style = MaterialTheme.typography.bodySmall, color = TeplayPalette.TextTertiary)
                }
            }
        }
        PrimaryAction(stringResource(R.string.teplay_open_here), "action:open-browser", state.browserCanOpen) {
            dispatch(TeplayAction.OPEN_BROWSER)
        }
        if (state.otherAddresses.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.teplay_other_addresses),
                    style = MaterialTheme.typography.labelMedium,
                    color = TeplayPalette.TextTertiary,
                )
                state.otherAddresses.forEach { entry ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(vertical = 4.dp)) {
                        Text(entry.description, style = MaterialTheme.typography.bodySmall, color = TeplayPalette.TextSecondary)
                        Text(entry.url, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = TeplayPalette.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(state: TeplayUiState, dispatch: TeplayDispatch) {
    val connection = state.connection
    PanelCard(stringResource(R.string.teplay_card_connection)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .clickable { dispatch(TeplayAction.CHOOSE_PHONE) }
                .padding(vertical = 2.dp).testTag("action:choose-phone"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_server_phone), null, Modifier.size(22.dp), tint = TeplayPalette.TextSecondary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (connection.hasPhone) stringResource(R.string.teplay_phone_paired, connection.phoneName)
                    else stringResource(R.string.teplay_phone_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TeplayPalette.TextPrimary,
                )
                Text(
                    stringResource(R.string.teplay_wireless_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = TeplayPalette.TextTertiary,
                )
            }
            Icon(painterResource(R.drawable.ic_settings_chevron), null, Modifier.size(20.dp), tint = TeplayPalette.TextTertiary)
        }
        if (connection.running) {
            // One session at a time: while it is alive the only action is to disconnect.
            SecondaryAction(
                stringResource(R.string.teplay_disconnect),
                "action:disconnect",
                true,
                modifier = Modifier.fillMaxWidth(),
            ) { dispatch(TeplayAction.STOP_CARPLAY) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryAction(
                    stringResource(R.string.teplay_connect_wireless),
                    "action:connect-wireless",
                    connection.canConnect,
                    modifier = Modifier.weight(1f),
                ) { dispatch(TeplayAction.CONNECT_WIRELESS) }
                SecondaryAction(
                    stringResource(R.string.teplay_connect_usb),
                    "action:connect-usb",
                    connection.canConnect,
                    modifier = Modifier.weight(1f),
                ) { dispatch(TeplayAction.CONNECT_USB) }
            }
            Text(stringResource(R.string.teplay_usb_hint), style = MaterialTheme.typography.bodySmall,
                color = TeplayPalette.TextTertiary)
        }
        if (connection.statusText.isNotBlank()) {
            Text(connection.statusText, style = MaterialTheme.typography.bodySmall, color = TeplayPalette.TextSecondary)
        }
    }
}

@Composable
private fun PhoneDisplayCard(state: TeplayUiState, dispatch: TeplayDispatch) {
    PanelCard(stringResource(R.string.teplay_card_phone_display)) {
        Text(
            stringResource(R.string.teplay_phone_display_hint),
            style = MaterialTheme.typography.bodySmall,
            color = TeplayPalette.TextSecondary,
        )
        SecondaryAction(
            stringResource(R.string.teplay_show_on_phone),
            "action:phone-display",
            state.connection.phoneDisplayActive,
            modifier = Modifier.fillMaxWidth(),
        ) { dispatch(TeplayAction.SHOW_PHONE_DISPLAY) }
    }
}

@Composable
private fun NoticeCard(text: String, action: String, tone: Color = TeplayPalette.Accent, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = tone.copy(alpha = 0.10f),
        modifier = Modifier.fillMaxWidth().border(1.dp, tone.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = TeplayPalette.TextPrimary)
            TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) {
                Text(action, color = tone, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun PrimaryAction(
    label: String,
    tag: String,
    enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TeplayPalette.Accent,
            contentColor = TeplayPalette.OnAccent,
            disabledContainerColor = TeplayPalette.PanelElevated,
            disabledContentColor = TeplayPalette.TextTertiary,
        ),
        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 18.dp),
        modifier = modifier.heightIn(min = 50.dp).testTag(tag),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SecondaryAction(
    label: String,
    tag: String,
    enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = TeplayPalette.PanelElevated,
            contentColor = TeplayPalette.TextPrimary,
            disabledContainerColor = TeplayPalette.PanelSubtle,
            disabledContentColor = TeplayPalette.TextTertiary,
        ),
        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 18.dp),
        modifier = modifier.heightIn(min = 50.dp).testTag(tag),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
