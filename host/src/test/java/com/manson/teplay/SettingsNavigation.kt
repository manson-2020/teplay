package com.manson.teplay

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.manson.teplay.settings.SettingsCategory

internal object SettingsNavigation {
    fun views(view: View): List<View> =
        listOf(view) +
            if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
            else emptyList()

    fun open(activity: TeplayActivity, category: String, compose: ComposeTestRule) {
        val selected = SettingsCategory.entries.single { activity.getString(it.title) == category }
        // Settings open from the home gear; inside a category the index row is not composed.
        if (compose.onAllNodesWithTag("action:settings").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("action:settings").performClick()
            compose.waitForIdle()
        }
        if (compose.onAllNodesWithTag("category:${selected.name}").fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithTag("settings:back").performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithTag("category:${selected.name}").performScrollTo().performClick()
    }
}
