package com.manson.teplay

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.provider.Settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class TeplayBluetoothTest {
    @Test fun deniedPrivilegedPermissionSkipsAdapterAndKeepsOptionalSettingFallback() {
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun checkSelfPermission(permission: String) = PackageManager.PERMISSION_DENIED
            override fun getSystemService(name: String): Any? {
                check(name != Context.BLUETOOTH_SERVICE) { "Must not read the adapter without permission" }
                return super.getSystemService(name)
            }
        }
        Settings.Secure.putString(context.contentResolver, "bluetooth_address", "12:34:56:78:9A:BC")
        assertEquals("12:34:56:78:9A:BC", TeplayBluetooth.localAddress(context))
        Settings.Secure.putString(context.contentResolver, "bluetooth_address", "02:00:00:00:00:00")
        assertNull(TeplayBluetooth.localAddress(context))
        Settings.Secure.putString(context.contentResolver, "bluetooth_address", null)
        assertNull(TeplayBluetooth.localAddress(context))
    }

    @Test fun wirelessPreflightReadsAdapterOnlyAfterNearbyDevicesPermission() {
        val context = RuntimeEnvironment.getApplication()
        assertNull("permission not granted must ask before reading the adapter", TeplayBluetooth.isEnabled(context))

        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        val adapter = context.getSystemService(BluetoothManager::class.java)!!.adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_OFF)
        assertEquals(false, TeplayBluetooth.isEnabled(context))
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        assertEquals(true, TeplayBluetooth.isEnabled(context))
    }
}
