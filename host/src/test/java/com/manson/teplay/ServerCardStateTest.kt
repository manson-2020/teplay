package com.manson.teplay

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import androidx.compose.ui.test.*
import com.shilapi.xcertplay.web.WebSession
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.net.Socket
import java.time.Duration

/**
 * The console is a single CarPlay page: an address card, two connection actions and a disconnect
 * action. There is no pairing code, QR entry or source picker to assert against any more.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "zh-rCN-w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ServerCardStateTest : ComposeSettingsTest() {
    @Before fun reset() {
        CarPlayBackgroundSession.clear(); WebSession.stop()
        val identity = SyntheticMfiIdentity.create()
        val app = RuntimeEnvironment.getApplication()
        MfiAssetStore(app.noBackupFilesDir).installFiles({ identity.key.inputStream() }, { identity.certificate.inputStream() })
        app.getSharedPreferences("teplay", 0).edit().clear().commit()
    }

    @After fun cleanup() { CarPlayBackgroundSession.clear(); WebSession.stop() }

    private fun refresh() {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        compose.waitForIdle()
    }

    private fun waitUntil(predicate: () -> Boolean) {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (!predicate() && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(predicate())
    }

    @Test fun connectionDialogLaunchKeepsTheConsoleOnCarPlay() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        try {
            val activity = controller.get()
            compose.onNodeWithTag("page:carplay").assertExists()
            ReflectionHelpers.callInstanceMethod<Unit>(activity, "openProjection")
            val launch = shadowOf(activity).nextStartedActivity
            assertEquals("carplay", launch.getStringExtra("return_page"))
            assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TOP,
                activity.packageManager.getActivityInfo(launch.component!!, 0).launchMode)
            compose.onNodeWithTag("action:connect-wireless").assertExists()
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun usbAttachRoutesThroughConsoleAndRequestsWiredConnectionOnlyOnce() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java,
            android.content.Intent("android.hardware.usb.action.USB_DEVICE_ATTACHED")).setup()
        try {
            val activity = controller.get()
            val launch = shadowOf(activity).nextStartedActivity
            assertEquals(CarPlayHostActivity::class.java.name, launch.component!!.className)
            assertFalse(AirPlayPersistence.loadWirelessEnabled(activity))
            assertNull(activity.intent.action)
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun consoleShowsTheBrowserAddressWithoutPairingControls() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        try {
            WebSession.start(controller.get()); refresh()
            compose.onNodeWithTag("home:address").assertExists()
            compose.onNodeWithText(WebSession.code).assertDoesNotExist()
            Socket("127.0.0.1", 8080).use { socket ->
                socket.soTimeout = 2000
                socket.getOutputStream().write(("GET /stream?code=${WebSession.code} HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:8080\r\nOrigin: http://127.0.0.1:8080\r\n" +
                    "Upgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\n" +
                    "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n").toByteArray())
                val headers = StringBuilder()
                while (!headers.endsWith("\r\n\r\n")) {
                    val next = socket.getInputStream().read(); check(next >= 0); headers.append(next.toChar())
                }
                assertTrue(headers.startsWith("HTTP/1.1 101"))
                waitUntil { WebSession.hasViewer }
                refresh()
                compose.onNodeWithTag("home:address").assertExists()
                compose.onNodeWithText(WebSession.code).assertDoesNotExist()
            }
            waitUntil { !WebSession.hasViewer }; refresh()
            compose.onNodeWithText(WebSession.code).assertDoesNotExist()
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun selectedPhoneCanConnectAndRunningSessionsShowDisconnect() {
        val controller = Robolectric.buildActivity(TeplayActivity::class.java).setup()
        val activity = controller.get()
        try {
            compose.onNodeWithTag("action:disconnect").assertDoesNotExist()
            TeplayPreferences.savePhone(activity, "00:11:22:33:44:55", "测试 iPhone")
            AirPlayPersistence.saveWirelessHotspotMode(activity, com.shilapi.xcertplay.orchestration.WirelessHotspotMode.WIFI_P2P)
            // The wireless preflight now checks adapter state before starting a projection.
            shadowOf(activity.getSystemService(BluetoothManager::class.java).adapter)
                .setState(BluetoothAdapter.STATE_ON)
            refresh()
            compose.onNodeWithTag("action:connect-wireless").assertIsEnabled().performScrollTo().performClick()
            assertEquals(CarPlayHostActivity::class.java.name, shadowOf(activity).nextStartedActivity.component!!.className)
            ReflectionHelpers.setField(CarPlayBackgroundSession, "stopAction", { completion: () -> Unit ->
                CarPlayBackgroundSession.clear(); completion()
            })
            ReflectionHelpers.callInstanceMethod<Unit>(activity, "refreshUiState")
            compose.waitForIdle()
            compose.onNodeWithTag("action:connect-wireless").assertDoesNotExist()
            compose.onNodeWithTag("action:disconnect").assertExists().performScrollTo().performClick()
            refresh()
            compose.onNodeWithTag("action:connect-wireless").assertExists()
            compose.onNodeWithTag("action:disconnect").assertDoesNotExist()
        } finally { controller.pause().stop().destroy() }
    }
}
