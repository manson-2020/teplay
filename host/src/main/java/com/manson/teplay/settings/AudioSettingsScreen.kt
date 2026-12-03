// SPDX-License-Identifier: AGPL-3.0-only
package com.manson.teplay.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.manson.teplay.*
import com.shilapi.xcertplay.host.R

@Composable
internal fun AudioSettingsScreen(state: SettingsState, actions: SettingsActions) {
    val browserOutput =
        state.selected(ChoiceSetting.AUDIO_OUTPUT) == CarPlayAudioOutput.BROWSER.ordinal
    SettingsGroup(R.string.settings_group_sound_output, icon = R.drawable.ic_cfg_volume) {
        SettingsChoice(
            state,
            actions,
            ChoiceSetting.AUDIO_OUTPUT,
            R.string.settings_audio_output,
            CarPlayAudioOutput.entries.map { settingsString(it.labelRes) },
            icon = R.drawable.ic_cfg_volume,
            description = R.string.settings_audio_output_description,
        )
        SettingsStatus(state.runtime.audioStatus)
        // Both rows below only take effect while the browser plays the audio; with the Android
        // route selected there is no browser audio path at all, so they would be dead switches.
        if (browserOutput) {
            Text(
                settingsString(R.string.settings_browser_output_group),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingsToggle(
                state,
                actions,
                ToggleSetting.BROWSER_MEDIA,
                R.string.settings_browser_media,
                R.string.settings_browser_media_description,
                icon = R.drawable.ic_cfg_globe,
            )
            SettingsChoice(
                state,
                actions,
                ChoiceSetting.AUDIO_BUFFER,
                R.string.settings_audio_buffer,
                listOf(
                    settingsString(R.string.settings_buffer_default),
                    "500 ms",
                    settingsString(R.string.settings_buffer_stable),
                ),
                icon = R.drawable.ic_cfg_volume,
            )
        }
    }
    SettingsGroup(R.string.settings_group_microphone, icon = R.drawable.ic_cfg_mic) {
        SettingsChoice(
            state,
            actions,
            ChoiceSetting.MICROPHONE,
            R.string.settings_microphone,
            CarPlayMicrophoneSource.entries.map { settingsString(it.labelRes) },
            icon = R.drawable.ic_cfg_mic,
            description = R.string.settings_microphone_description,
        )
        SettingsStatus(state.runtime.microphoneStatus)
    }
}
