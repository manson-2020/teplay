package com.manson.teplay

import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import com.shilapi.xcertplay.web.WebSession
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServerNavigationTest : ComposeSettingsTest() {
    @Before fun provision() {
        val context = RuntimeEnvironment.getApplication()
        val identity = SyntheticMfiIdentity.create()
        MfiAssetStore(context.noBackupFilesDir).installFiles({ identity.key.inputStream() }, { identity.certificate.inputStream() })
        TeplayPreferences.saveAutoConnect(context, false)
    }
    @Test fun settingsRoundTripKeepsOneComposeHostAndNeverStartAnActivity() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        val activity = controller.get()
        try {
            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            val root = content.getChildAt(0)
            repeat(3) {
                clickTag("action:settings")
                compose.onNodeWithTag("settings:page").assertExists()
                assertEquals(1, content.childCount); assertSame(root, content.getChildAt(0))
                assertNull(shadowOf(activity).nextStartedActivity)
                clickTag("settings:exit")
                compose.onNodeWithTag("page:carplay").assertExists()
                assertEquals(1, content.childCount); assertSame(root, content.getChildAt(0))
                assertNull(shadowOf(activity).nextStartedActivity)
            }
        } finally { controller.pause().stop().destroy(); WebSession.stop() }
    }
    @Test fun settingsKeepSavedValuesAcrossVisits() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        val activity = controller.get()
        try {
            SettingsNavigation.open(activity, "iPhone 连接", compose)
            val enabled = !TeplayPreferences.autoConnect(activity)
            clickTag("toggle:AUTO_CONNECT"); assertEquals(enabled, TeplayPreferences.autoConnect(activity))
            clickTag("settings:back"); clickTag("settings:exit"); clickTag("action:settings")
            clickTag("category:CONNECTION")
            compose.onNodeWithTag("toggle:AUTO_CONNECT").assertExists()
        } finally { controller.pause().stop().destroy(); WebSession.stop() }
    }
    @Test fun pageScrollSurvivesSettingsVisitsAndRecreation() {
        // A short window forces the console to scroll.
        RuntimeEnvironment.setQualifiers("zh-rCN-w360dp-h500dp-mdpi")
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        try {
            compose.onNodeWithTag("page:carplay")
                .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 300f) }
            fun scroll() = compose.onNodeWithTag("page:carplay").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val offset = scroll(); assertTrue(offset > 0)
            // The gear scrolls into view with the page, so a tap must not go through clickTag's
            // performScrollTo: that would move the page before it is left for settings.
            compose.onNodeWithTag("action:settings").performSemanticsAction(SemanticsActions.OnClick)
            clickTag("settings:exit")
            compose.waitForIdle()
            assertEquals(offset, scroll())
            controller.recreate(); compose.waitForIdle()
            assertEquals(offset, scroll())
        } finally {
            controller.pause().stop().destroy(); WebSession.stop()
            RuntimeEnvironment.setQualifiers("zh-rCN-w360dp-h800dp-mdpi")
        }
    }
    @Test fun composeNavigationAndPagesRenderInNarrowAndLandscapeWindows() {
        try {
            for ((width, height) in listOf(320 to 640, 800 to 400)) {
                RuntimeEnvironment.setQualifiers("zh-rCN-w${width}dp-h${height}dp-mdpi")
                val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
                try {
                    val activity = controller.get()
                    captureSettings(activity, "shell-carplay-$width")
                    compose.onNodeWithTag("action:settings").assertIsDisplayed()
                    clickTag("action:settings")
                    captureSettings(activity, "shell-settings-$width")
                    compose.onNodeWithTag("settings:page").assertIsDisplayed()
                    compose.onNodeWithTag("settings:exit").assertIsDisplayed()
                    clickTag("settings:exit")
                    compose.onNodeWithTag("page:carplay").assertExists()
                } finally { controller.pause().stop().destroy(); WebSession.stop() }
            }
        } finally { RuntimeEnvironment.setQualifiers("zh-rCN-w360dp-h800dp-mdpi") }
    }
}
