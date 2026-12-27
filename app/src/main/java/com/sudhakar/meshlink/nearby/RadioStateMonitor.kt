package com.sudhakar.meshlink.nearby

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Actively tracks whether both Wi-Fi and Bluetooth radios are enabled.
 * Nearby Connections no longer toggles these radios on automatically.
 */
class RadioStateMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val _radioStatus = MutableStateFlow(readCurrentStatus())
    val radioStatus: StateFlow<RadioStatus> = _radioStatus.asStateFlow()

    private var isRegistered = false

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                BluetoothAdapter.ACTION_STATE_CHANGED -> refresh()
            }
        }
    }

    fun start() {
        refresh()
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(
            appContext,
            stateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        runCatching { appContext.unregisterReceiver(stateReceiver) }
        isRegistered = false
    }

    fun refresh() {
        _radioStatus.value = readCurrentStatus()
    }

    private fun readCurrentStatus(): RadioStatus {
        val isWifiOn = try {
            wifiManager?.isWifiEnabled == true
        } catch (_: SecurityException) {
            false
        }
        val bluetoothAdapter = try {
            bluetoothManager?.adapter
        } catch (_: SecurityException) {
            null
        }
        val isBtSupported = bluetoothAdapter != null
        val isBtOn = try {
            bluetoothAdapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
        return RadioStatus(
            isWifiEnabled = isWifiOn,
            isBluetoothEnabled = isBtOn,
            isBluetoothSupported = isBtSupported
        )
    }
}
