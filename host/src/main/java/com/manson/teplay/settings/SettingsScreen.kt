// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import com.manson.teplay.ui.theme.TeplayTheme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shilapi.xcertplay.host.R
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun SettingsRoute(
    model: SettingsViewModel,
    actions: SettingsActions,
    dialogs: SettingsDialogHost,
    showDialogs: Boolean = true,
    onExit: (() -> Unit)? = null,
    onScroll: (Int) -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    TeplayTheme {
        SettingsScreen(state, actions, model::open, model::scrollPosition, onExit) { category, offset ->
            model.rememberScroll(category, offset)
            onScroll(offset)
        }
        if (showDialogs) SettingsPlatformDialog(dialogs)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    state: SettingsState,
    actions: SettingsActions,
    onCategory: (SettingsCategory?) -> Unit,
    initialScroll: (SettingsCategory?) -> Int,
    onExit: (() -> Unit)? = null,
    onScroll: (SettingsCategory?, Int) -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints {
            val gutter = maxOf(if (maxWidth < 360.dp) 16.dp else 24.dp, (maxWidth - 760.dp) / 2)
            key(state.category) {
                val category = state.category
                val scroll = rememberScrollState(initialScroll(category))
                LaunchedEffect(scroll) {
                    snapshotFlow { scroll.value }
                        .distinctUntilChanged()
                        .collect { onScroll(category, it) }
                }
                DisposableEffect(scroll) { onDispose { onScroll(category, scroll.value) } }
                Column(Modifier.fillMaxSize()) {
                    if (category != null) {
                        TopAppBar(
                            title = { Text(settingsString(category.title)) },
                            navigationIcon = {
                                IconButton(
                                    onClick = { onCategory(null) },
                                    modifier = Modifier.testTag("settings:back"),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_settings_back),
                                        settingsString(R.string.settings_back),
                                    )
                                }
                            },
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        )
                    } else if (onExit != null) {
                        TopAppBar(
                            title = { Text(settingsString(R.string.settings_title)) },
                            navigationIcon = {
                                IconButton(
                                    onClick = onExit,
                                    modifier = Modifier.testTag("settings:exit"),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_settings_back),
                                        settingsString(R.string.settings_back),
                                    )
                                }
                            },
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        )
                    }
                    Column(
                        Modifier.weight(1f)
                            .fillMaxWidth()
                            .testTag("settings:page")
                            .verticalScroll(scroll)
                            .padding(horizontal = gutter)
                            .padding(
                                top = if (category == null && onExit == null) 24.dp else 8.dp,
                                bottom = 32.dp,
                            )
                    ) {
                        if (category == null) {
                            if (onExit == null)
                                Text(
                                    settingsString(R.string.settings_title),
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                            SettingsIndexScreen(state, onCategory)
                        } else {
                            when (category) {
                                SettingsCategory.CONNECTION ->
                                    ConnectionSettingsScreen(state, actions)
                                SettingsCategory.DISPLAY -> DisplaySettingsScreen(state, actions)
                                SettingsCategory.AUDIO -> AudioSettingsScreen(state, actions)
                                SettingsCategory.VEHICLE -> VehicleSettingsScreen(state, actions)
                                SettingsCategory.BROWSER -> BrowserSettingsScreen(state, actions)
                                SettingsCategory.NETWORK -> NetworkSettingsScreen(state, actions)
                                SettingsCategory.AUTHENTICATION ->
                                    AuthenticationSettingsScreen(state, actions)
                                SettingsCategory.HELP -> HelpSettingsScreen(state, actions)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsIndexScreen(
    state: SettingsState,
    onCategory: (SettingsCategory?) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                settingsString(R.string.settings_upstream_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                state.runtime.version,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Column(Modifier.padding(top = 12.dp)) {
        SettingsCategory.entries.forEachIndexed { index, category ->
            if (index > 0)
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            val authError =
                category == SettingsCategory.AUTHENTICATION &&
                    state.runtime.authenticationError != null
            Row(
                Modifier.fillMaxWidth()
                    .testTag("category:${category.name}")
                    .clickable(role = Role.Button) { onCategory(category) }
                    .heightIn(min = 56.dp)
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    painterResource(category.icon),
                    null,
                    Modifier.size(22.dp),
                    tint =
                        if (authError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    settingsString(category.title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (authError)
                    Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                Icon(
                    painterResource(R.drawable.ic_settings_chevron),
                    null,
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val SettingsCategory.icon: Int
    get() = when (this) {
        SettingsCategory.CONNECTION -> R.drawable.ic_cfg_phone
        SettingsCategory.DISPLAY -> R.drawable.ic_cfg_display
        SettingsCategory.AUDIO -> R.drawable.ic_cfg_volume
        SettingsCategory.VEHICLE -> R.drawable.ic_cfg_car
        SettingsCategory.BROWSER -> R.drawable.ic_cfg_devices
        SettingsCategory.NETWORK -> R.drawable.ic_cfg_globe
        SettingsCategory.AUTHENTICATION -> R.drawable.ic_cfg_key
        SettingsCategory.HELP -> R.drawable.ic_cfg_help
    }

@Preview(name = "Settings", locale = "zh", widthDp = 360, heightDp = 800)
@Preview(
    name = "Settings large text",
    locale = "zh",
    widthDp = 320,
    heightDp = 640,
    fontScale = 1.3f,
)
@Composable
private fun SettingsIndexPreview() {
    TeplayTheme { SettingsScreen(SettingsState(), previewActions, {}, { 0 }, onScroll = { _, _ -> }) }
}

@Preview(name = "Audio", locale = "zh", widthDp = 360, heightDp = 800)
@Composable
private fun AudioSettingsPreview() {
    TeplayTheme {
        SettingsScreen(
            SettingsState(
                category = SettingsCategory.AUDIO,
                choices = ChoiceSetting.entries.associateWith { 0 },
                toggles = ToggleSetting.entries.associateWith { false },
            ),
            previewActions,
            {},
            { 0 },
            onScroll = { _, _ -> },
        )
    }
}

private val previewActions =
    SettingsActions(
        choice = { _, _ -> },
        toggle = { _, _ -> },
        text = { _, _ -> null },
        credentials = { _, _ -> null },
        margins = { _, _ -> },
        physicalWidth = {},
        resetBranding = {},
        command = {},
        renameBrowser = { _, _ -> },
        removeBrowser = {},
        selectScreen = {},
        removeScreen = {},
    )
