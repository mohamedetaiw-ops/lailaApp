# Path Pulse wristband firmware

For the ESP-WROOM-32 (ESP32-S) development board with the CP2102 USB chip.

## What you need

- The ESP32 board and a USB data cable (some cables only charge).
- Arduino IDE 2.
- One small vibration motor, one NPN transistor (for example 2N2222) or logic-level MOSFET, one 1 k resistor and one diode (for example 1N4148).

## Flash the board

1. In Arduino IDE open File, Preferences and add this to "Additional boards manager URLs":
   `https://espressif.github.io/arduino-esp32/package_esp32_index.json`
2. Open Tools, Board, Boards Manager, search for "esp32" by Espressif Systems and install it.
3. Plug in the board. If no port shows up under Tools, Port, install the Silicon Labs CP210x USB driver and plug it in again.
4. Choose Tools, Board, ESP32 Arduino, "ESP32 Dev Module", then choose the port.
5. Open `path_pulse_wristband/path_pulse_wristband.ino` and press Upload.
6. If the upload stops at "Connecting....", hold the BOOT button on the board until the upload starts.
7. Open Tools, Serial Monitor at 115200 baud. You should see "Advertising as PATH PULSE". The blue LED on the board blinks while it waits for the phone.

## Wire the motor

Never connect the motor straight to a pin. The pin cannot supply enough current.

- GPIO 25 to the 1 k resistor, resistor to the transistor base.
- Transistor emitter to GND.
- Motor between 3.3 V and the transistor collector.
- Diode across the motor, stripe towards 3.3 V.

The firmware can be tested without the motor: the Serial Monitor prints every command it receives.

## Connect from the phone

Do not pair the board in Android's Bluetooth settings. It uses Bluetooth Low Energy and is connected inside the app:

1. Open Path Pulse, go to Wristband and tap "Search for wristbands".
2. Allow the Bluetooth permission (and Location on Android 11 and older) when Android asks.
3. Tap PATH PULSE in the list. The blue LED stays on and the Serial Monitor prints "Phone connected".
4. Tap "Test signal". The Serial Monitor prints "Command received: C".

The app saves the wristband, so next time it reconnects without searching.

## Commands

| Letter | Meaning | Pattern |
|---|---|---|
| L | Turn left | 2 short |
| R | Turn right | 3 short |
| S | Stop | motor off at once |
| C | Confirmation | 1 short |
| A | Arrived | 1 long |
| W | Attention | 2 long |
