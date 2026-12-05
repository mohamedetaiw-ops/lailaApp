package com.pathpulse.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import com.pathpulse.core.VibrationCommand
import com.pathpulse.core.WristbandBle
import java.util.UUID

enum class BandState { DISCONNECTED, SCANNING, CONNECTING, CONNECTED }

enum class BandEvent { CONNECTED, NOT_FOUND, SERVICE_MISSING, CONNECT_FAILED, LOST, WRITE_FAILED }

/**
 * Real Bluetooth Low Energy link to the Path Pulse wristband.
 * The state only becomes CONNECTED after the writable characteristic has been found.
 * The caller must hold the Bluetooth permissions before calling [connect].
 */
@SuppressLint("MissingPermission")
class WristbandManager(
    private val context: Context,
    private val onState: (BandState) -> Unit,
    private val onEvent: (BandEvent) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val serviceUuid = UUID.fromString(WristbandBle.SERVICE_UUID)
    private val writeUuid = UUID.fromString(WristbandBle.WRITE_CHARACTERISTIC_UUID)

    private var gatt: BluetoothGatt? = null
    private var writer: BluetoothGattCharacteristic? = null
    private var userAskedToDisconnect = false
    private var lastSendAt = 0L

    var state = BandState.DISCONNECTED
        private set

    val adapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private fun setState(s: BandState) {
        state = s
        main.post { onState(s) }
    }

    private fun event(e: BandEvent) {
        main.post { onEvent(e) }
    }

    private val stopScanTask = Runnable {
        if (state == BandState.SCANNING) {
            stopScan()
            setState(BandState.DISCONNECTED)
            event(BandEvent.NOT_FOUND)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (state != BandState.SCANNING) return
            stopScan()
            main.removeCallbacks(stopScanTask)
            setState(BandState.CONNECTING)
            gatt = result.device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        }

        override fun onScanFailed(errorCode: Int) {
            main.removeCallbacks(stopScanTask)
            setState(BandState.DISCONNECTED)
            event(BandEvent.CONNECT_FAILED)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasConnected = state == BandState.CONNECTED
                val wasConnecting = state == BandState.CONNECTING
                writer = null
                g.close()
                if (gatt == g) gatt = null
                setState(BandState.DISCONNECTED)
                if (wasConnected && !userAskedToDisconnect) event(BandEvent.LOST)
                else if (wasConnecting) event(BandEvent.CONNECT_FAILED)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val characteristic = g.getService(serviceUuid)?.getCharacteristic(writeUuid)
            if (status != BluetoothGatt.GATT_SUCCESS || characteristic == null) {
                event(BandEvent.SERVICE_MISSING)
                userAskedToDisconnect = true
                g.disconnect()
                return
            }
            writer = characteristic
            setState(BandState.CONNECTED)
            event(BandEvent.CONNECTED)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) event(BandEvent.WRITE_FAILED)
        }
    }

    /** Scans for the wristband and connects to the first one found. Reports NOT_FOUND after [timeoutMs]. */
    fun connect(timeoutMs: Long = 10_000) {
        if (state != BandState.DISCONNECTED) return
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        if (scanner == null) {
            event(BandEvent.CONNECT_FAILED)
            return
        }
        userAskedToDisconnect = false
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(serviceUuid)).build(),
            ScanFilter.Builder().setDeviceName(WristbandBle.DEVICE_NAME).build(),
        )
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        setState(BandState.SCANNING)
        scanner.startScan(filters, settings, scanCallback)
        main.postDelayed(stopScanTask, timeoutMs)
    }

    private fun stopScan() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
    }

    fun disconnect() {
        userAskedToDisconnect = true
        main.removeCallbacks(stopScanTask)
        main.removeCallbacksAndMessages(SEND_TOKEN)
        if (state == BandState.SCANNING) {
            stopScan()
            setState(BandState.DISCONNECTED)
            return
        }
        val g = gatt
        if (g == null) {
            setState(BandState.DISCONNECTED)
            return
        }
        if (state == BandState.CONNECTED) write(VibrationCommand.STOP)
        g.disconnect()
    }

    /**
     * Sends one command. Stop goes out at once. Other commands keep a minimum gap so patterns never overlap.
     * Returns false when the wristband is not connected.
     */
    fun send(command: VibrationCommand): Boolean {
        if (state != BandState.CONNECTED || writer == null) return false
        if (command == VibrationCommand.STOP) {
            main.removeCallbacksAndMessages(SEND_TOKEN)
            write(command)
            return true
        }
        val now = SystemClock.uptimeMillis()
        val at = maxOf(now, lastSendAt + WristbandBle.MIN_COMMAND_GAP_MS)
        lastSendAt = at
        main.postAtTime({ write(command) }, SEND_TOKEN, at)
        return true
    }

    private fun write(command: VibrationCommand) {
        val g = gatt
        val c = writer
        if (g == null || c == null || state != BandState.CONNECTED) return
        val ok = writeCompat(g, c, command.payload)
        if (!ok) event(BandEvent.WRITE_FAILED)
    }

    @Suppress("DEPRECATION")
    private fun writeCompat(g: BluetoothGatt, c: BluetoothGattCharacteristic, bytes: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == 0
        }
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = bytes
        return g.writeCharacteristic(c)
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
        stopScan()
        userAskedToDisconnect = true
        try {
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
        writer = null
    }

    private companion object {
        val SEND_TOKEN = Any()
    }
}
