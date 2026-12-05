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

enum class BandEvent { CONNECTED, SCAN_DONE, SCAN_FAILED, SERVICE_MISSING, CONNECT_FAILED, LOST, WRITE_FAILED }

/** A Bluetooth Low Energy device seen during a search. */
data class FoundDevice(val address: String, val name: String, val rssi: Int, val isPathPulse: Boolean) {
    val signal: String get() = if (rssi >= -60) "Strong signal" else if (rssi >= -80) "Medium signal" else "Weak signal"
}

/**
 * Real Bluetooth Low Energy link to the Path Pulse wristband.
 * A search lists every nearby BLE device and marks the ones that are Path Pulse wristbands.
 * The state only becomes CONNECTED after the writable characteristic has been found on the device.
 * The caller must hold the Bluetooth permissions before calling [startScan] or [connectTo].
 */
@SuppressLint("MissingPermission")
class WristbandManager(
    private val context: Context,
    private val onState: (BandState) -> Unit,
    private val onEvent: (BandEvent) -> Unit,
    private val onDevices: (List<FoundDevice>) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val serviceUuid = UUID.fromString(WristbandBle.SERVICE_UUID)
    private val writeUuid = UUID.fromString(WristbandBle.WRITE_CHARACTERISTIC_UUID)

    private var gatt: BluetoothGatt? = null
    private var writer: BluetoothGattCharacteristic? = null
    private var userAskedToDisconnect = false
    private var lastSendAt = 0L
    private val found = LinkedHashMap<String, FoundDevice>()

    var state = BandState.DISCONNECTED
        private set

    /** Name and address of the device that is connected or being connected. */
    var deviceName: String = ""
        private set
    var deviceAddress: String = ""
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

    // ---------- Searching ----------

    private val scanTimeout = Runnable { finishScan() }

    private val connectTimeout = Runnable {
        if (state == BandState.CONNECTING) {
            userAskedToDisconnect = true
            try {
                gatt?.disconnect()
                gatt?.close()
            } catch (_: Exception) {
            }
            gatt = null
            writer = null
            setState(BandState.DISCONNECTED)
            event(BandEvent.CONNECT_FAILED)
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (state != BandState.SCANNING) return
            val record = result.scanRecord
            val name = (record?.deviceName ?: result.device.name ?: "").trim()
            val hasService = record?.serviceUuids?.contains(ParcelUuid(serviceUuid)) == true
            val isBand = hasService || name.equals(WristbandBle.DEVICE_NAME, ignoreCase = true) ||
                name.replace(" ", "").equals("PATHPULSE", ignoreCase = true)
            val address = result.device.address
            val before = found[address]
            // A later packet may carry less detail than an earlier one, so keep the best of both.
            found[address] = FoundDevice(
                address = address,
                name = name.ifEmpty { before?.name ?: "" },
                rssi = result.rssi,
                isPathPulse = isBand || before?.isPathPulse == true,
            )
            publishDevices()
        }

        override fun onScanFailed(errorCode: Int) {
            main.removeCallbacks(scanTimeout)
            setState(BandState.DISCONNECTED)
            event(BandEvent.SCAN_FAILED)
        }
    }

    private fun publishDevices() {
        val list = found.values.sortedWith(
            compareByDescending<FoundDevice> { it.isPathPulse }.thenByDescending { it.name.isNotEmpty() }.thenByDescending { it.rssi }
        )
        main.post { onDevices(list) }
    }

    /** Searches for every nearby BLE device. Ends with SCAN_DONE after [timeoutMs] or when [finishScan] is called. */
    fun startScan(timeoutMs: Long = 12_000): Boolean {
        if (state != BandState.DISCONNECTED) return false
        val scanner = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return false
        found.clear()
        publishDevices()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        setState(BandState.SCANNING)
        try {
            scanner.startScan(null, settings, scanCallback)
        } catch (_: Exception) {
            setState(BandState.DISCONNECTED)
            return false
        }
        main.postDelayed(scanTimeout, timeoutMs)
        return true
    }

    fun finishScan() {
        if (state != BandState.SCANNING) return
        main.removeCallbacks(scanTimeout)
        stopScan()
        setState(BandState.DISCONNECTED)
        event(BandEvent.SCAN_DONE)
    }

    private fun stopScan() {
        try {
            adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        } catch (_: Exception) {
        }
    }

    // ---------- Connecting ----------

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasConnected = state == BandState.CONNECTED
                val wasConnecting = state == BandState.CONNECTING
                main.removeCallbacks(connectTimeout)
                writer = null
                g.close()
                if (gatt == g) gatt = null
                setState(BandState.DISCONNECTED)
                if (wasConnected && !userAskedToDisconnect) event(BandEvent.LOST)
                else if (wasConnecting && !userAskedToDisconnect) event(BandEvent.CONNECT_FAILED)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.removeCallbacks(connectTimeout)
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

    /** Connects to one device by its address, then checks that it offers the Path Pulse service. */
    fun connectTo(address: String, name: String = "", timeoutMs: Long = 12_000): Boolean {
        if (state == BandState.SCANNING) {
            main.removeCallbacks(scanTimeout)
            stopScan()
            setState(BandState.DISCONNECTED)
        }
        if (state != BandState.DISCONNECTED) return false
        val a = adapter?.takeIf { it.isEnabled } ?: return false
        val device = try {
            a.getRemoteDevice(address)
        } catch (_: IllegalArgumentException) {
            return false
        }
        userAskedToDisconnect = false
        deviceAddress = address
        deviceName = name.ifEmpty { found[address]?.name ?: "" }.ifEmpty { WristbandBle.DEVICE_NAME }
        setState(BandState.CONNECTING)
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        main.postDelayed(connectTimeout, timeoutMs)
        return true
    }

    fun disconnect() {
        userAskedToDisconnect = true
        main.removeCallbacks(scanTimeout)
        main.removeCallbacks(connectTimeout)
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

    // ---------- Sending ----------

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
        if (!writeCompat(g, c, command.payload)) event(BandEvent.WRITE_FAILED)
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
