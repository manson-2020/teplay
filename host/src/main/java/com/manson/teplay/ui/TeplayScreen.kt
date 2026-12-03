// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.manson.teplay.settings.SettingsInfoButton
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
            contentWindowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            ),
            snackbarHost = {
                SnackbarHost(snackbar) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = RoundedCornerShape(12.dp),
                        containerColor = TeplayPalette.PanelElevated,
                        contentColor = TeplayPalette.TextPrimary,
                    )
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                val savedPages = rememberSaveableStateHolder()
                savedPages.SaveableStateProvider(state.tab.id) {
                    if (state.tab == TeplayTab.SETTINGS) {
                        SettingsRoute(
                            settings,
                            settingsActions,
                            settingsDialogs,
                            showDialogs = false,
                            onExit = { onTab(TeplayTab.CARPLAY) },
                        ) {}
                    } else {
                        CarPlayPage(state, snackbar, dispatch) { onTab(TeplayTab.SETTINGS) }
                    }
                }
            }
        }
        SettingsPlatformDialog(settingsDialogs)
        TeplayDialog(dialogs)
    }
}

@Composable
private fun CarPlayPage(
    state: TeplayUiState,
    snackbar: SnackbarHostState,
    dispatch: TeplayDispatch,
    onSettings: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gutter = maxOf(if (maxWidth < 360.dp) 16.dp else 20.dp, (maxWidth - 720.dp) / 2)
        Box(
            Modifier.fillMaxSize().drawBehind {
                // Ambient floor light so the lower half reads as a lit stage, not dead space.
                val center = Offset(size.width / 2f, size.height * 0.96f)
                val radius = size.width * 0.95f
                drawCircle(
                    Brush.radialGradient(
                        colors = listOf(TeplayPalette.Accent.copy(alpha = 0.14f), Color.Transparent),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = gutter)) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().testTag("page:carplay")
                        .verticalScroll(rememberScrollState())
                        .padding(top = 14.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Header(state, onSettings)
                    BrowserCard(state, snackbar, dispatch)
                    ConnectionCard(state, dispatch)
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
                }
                HorizontalDivider(color = TeplayPalette.Divider.copy(alpha = 0.5f))
                TextButton(
                    onClick = { dispatch(TeplayAction.STOP_SERVICE) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)
                        .testTag("action:stop-service"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_cfg_power),
                            null,
                            Modifier.size(18.dp),
                            tint = TeplayPalette.Danger,
                        )
                        Text(stringResource(R.string.teplay_stop_service), color = TeplayPalette.Danger)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(state: TeplayUiState, onSettings: () -> Unit) {
    val tone = when {
        state.connection.streaming -> TeplayPalette.Success
        state.connection.running -> TeplayPalette.Warning
        !state.hasAuthentication -> TeplayPalette.Danger
        else -> TeplayPalette.Accent
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "TEPLAY",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = TeplayPalette.TextPrimary,
        )
        StatusPill(tone, statusText(state))
        Spacer(Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = TeplayPalette.Panel.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, TeplayPalette.Divider.copy(alpha = 0.6f)),
        ) {
            IconButton(
                onClick = onSettings,
                modifier = Modifier.size(38.dp).testTag("action:settings"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_server_settings),
                    stringResource(R.string.teplay_tab_settings),
                    Modifier.size(20.dp),
                    tint = TeplayPalette.TextPrimary,
                )
            }
        }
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
private fun StatusPill(tone: Color, text: String) {
    Row(
        Modifier.clip(CircleShape)
            .background(TeplayPalette.Panel.copy(alpha = 0.9f))
            .border(1.dp, TeplayPalette.Divider, CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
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
    @DrawableRes icon: Int? = null,
    info: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = TeplayPalette.Panel.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, TeplayPalette.Divider.copy(alpha = 0.6f), RoundedCornerShape(24.dp)),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (title != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (icon != null)
                        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = TeplayPalette.Accent)
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TeplayPalette.TextPrimary,
                    )
                    if (info != null) {
                        Spacer(Modifier.weight(1f))
                        SettingsInfoButton(title, info)
                    }
                }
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
    var showOthers by rememberSaveable { mutableStateOf(false) }
    val info =
        listOf(
            stringResource(R.string.teplay_card_browser_hint),
            state.addressDetail,
            stringResource(R.string.teplay_audio_note),
        ).filter { it.isNotBlank() }.joinToString("\n\n")
    PanelCard(stringResource(R.string.teplay_card_browser), R.drawable.ic_cfg_globe, info) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TeplayPalette.PanelSubtle,
            // The ripple is drawn by the click modifier, outside the Surface's own clip, so the
            // rounded shape has to be clipped here as well or the press highlight is rectangular.
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).testTag("home:address").clickable {
                if (state.address.isNotBlank()) {
                    clipboard.setText(AnnotatedString(state.address))
                    scope.launch { snackbar.showSnackbar(copied) }
                }
            },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    state.address.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // Addresses vary in length (192.168.x.x forms are longer than hostnames), so
                    // the size steps down only when the full URL would not otherwise fit.
                    autoSize =
                        TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 20.sp),
                    color = if (state.serverRunning) TeplayPalette.TextPrimary else TeplayPalette.TextSecondary,
                )
                Icon(
                    painterResource(R.drawable.ic_settings_copy),
                    stringResource(R.string.teplay_copy_address),
                    Modifier.size(18.dp),
                    tint = TeplayPalette.TextTertiary,
                )
            }
        }
        PrimaryAction(stringResource(R.string.teplay_open_here), "action:open-browser", state.browserCanOpen) {
            dispatch(TeplayAction.OPEN_BROWSER)
        }
        if (state.otherAddresses.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable { showOthers = !showOthers }
                    .padding(vertical = 8.dp).testTag("home:other-addresses"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.teplay_other_addresses),
                    style = MaterialTheme.typography.labelLarge,
                    color = TeplayPalette.TextSecondary,
                )
                Text(
                    state.otherAddresses.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = TeplayPalette.TextTertiary,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    painterResource(R.drawable.ic_settings_chevron),
                    null,
                    Modifier.size(20.dp).rotate(if (showOthers) -90f else 90f),
                    tint = TeplayPalette.TextTertiary,
                )
            }
            AnimatedVisibility(showOthers) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.otherAddresses.forEach { entry ->
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = TeplayPalette.TextSecondary)
                            Text(entry.url, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = TeplayPalette.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(state: TeplayUiState, dispatch: TeplayDispatch) {
    val connection = state.connection
    val info =
        listOf(
            stringResource(R.string.teplay_wireless_hint),
            stringResource(R.string.teplay_usb_hint),
        ).joinToString("\n\n")
    PanelCard(stringResource(R.string.teplay_card_connection), R.drawable.ic_cfg_phone, info) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .clickable { dispatch(TeplayAction.CHOOSE_PHONE) }
                .padding(vertical = 8.dp).testTag("action:choose-phone"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_server_phone), null, Modifier.size(22.dp), tint = TeplayPalette.TextSecondary)
            Text(
                if (connection.hasPhone) stringResource(R.string.teplay_phone_paired, connection.phoneName)
                else stringResource(R.string.teplay_phone_none),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = TeplayPalette.TextPrimary,
            )
            Icon(painterResource(R.drawable.ic_settings_chevron), null, Modifier.size(20.dp), tint = TeplayPalette.TextTertiary)
        }
        if (connection.running) {
            // One session at a time: while it is alive the only actions are to disconnect or to
            // mirror CarPlay onto this phone.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryAction(
                    stringResource(R.string.teplay_disconnect),
                    "action:disconnect",
                    true,
                    modifier = Modifier.weight(1f),
                ) { dispatch(TeplayAction.STOP_CARPLAY) }
                if (connection.phoneDisplayAvailable) {
                    SecondaryAction(
                        stringResource(R.string.teplay_show_on_phone),
                        "action:phone-display",
                        connection.phoneDisplayActive,
                        modifier = Modifier.weight(1f),
                        tone = TeplayPalette.Accent,
                    ) { dispatch(TeplayAction.SHOW_PHONE_DISPLAY) }
                }
            }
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
        }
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
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 10.dp),
        modifier = modifier.heightIn(min = 52.dp).testTag(tag),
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
    tone: Color? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val tint = tone?.takeIf { enabled }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = tint?.copy(alpha = 0.18f) ?: TeplayPalette.PanelElevated,
            contentColor = tint ?: TeplayPalette.TextPrimary,
            disabledContainerColor = TeplayPalette.PanelSubtle,
            disabledContentColor = TeplayPalette.TextTertiary,
        ),
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 10.dp),
        modifier = modifier
            .heightIn(min = 52.dp)
            .then(if (tint != null) Modifier.border(1.dp, tint.copy(alpha = 0.45f), shape) else Modifier)
            .testTag(tag),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
