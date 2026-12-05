package com.pathpulse.core

/** Bluetooth Low Energy settings of the Path Pulse wristband. These values are fixed by the project spec. */
object WristbandBle {
    const val DEVICE_NAME = "PATH PULSE"
    const val SERVICE_UUID = "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
    const val WRITE_CHARACTERISTIC_UUID = "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"

    /** Shortest time between two commands so vibration patterns never overlap. */
    const val MIN_COMMAND_GAP_MS = 1500L
}

enum class Turn { LEFT, RIGHT, STRAIGHT }

/**
 * One-character commands understood by the wristband firmware.
 * L, R and S come from the spec. C, A and W are additions.
 * [phonePattern] is the same signal as an Android vibration pattern (off, on, off, on... in milliseconds).
 */
enum class VibrationCommand(val code: Char, val spokenName: String, val phonePattern: LongArray) {
    LEFT('L', "left, 2 short pulses", longArrayOf(0, 200, 200, 200)),
    RIGHT('R', "right, 3 short pulses", longArrayOf(0, 200, 200, 200, 200, 200)),
    STOP('S', "stop", longArrayOf()),
    CONFIRM('C', "confirmation, 1 short pulse", longArrayOf(0, 200)),
    ARRIVED('A', "arrived, 1 long pulse", longArrayOf(0, 800)),
    ATTENTION('W', "attention, 2 long pulses", longArrayOf(0, 800, 200, 800));

    val payload: ByteArray get() = byteArrayOf(code.code.toByte())

    companion object {
        /** Straight ahead has no vibration: silence means keep going. */
        fun forTurn(turn: Turn): VibrationCommand? = when (turn) {
            Turn.LEFT -> LEFT
            Turn.RIGHT -> RIGHT
            Turn.STRAIGHT -> null
        }
    }
}
