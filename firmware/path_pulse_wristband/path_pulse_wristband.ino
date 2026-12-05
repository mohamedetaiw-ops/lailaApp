// Path Pulse wristband firmware for an ESP32 development board (Arduino ESP32 core).
// Advertises as "PATH PULSE", accepts one-character commands over Bluetooth Low Energy
// and plays vibration patterns on one motor without blocking, so Stop is immediate.
//
// Commands:  L = left (2 short)   R = right (3 short)   S = stop
//            C = confirmation (1 short)   A = arrived (1 long)   W = attention (2 long)
//
// Wiring: MOTOR_PIN drives a transistor (for example 2N2222 with a 1 k resistor on the base,
// or a logic-level MOSFET). The motor sits between 3.3 V and the transistor, with a diode
// across the motor. Never connect the motor straight to the pin.
//
// Board: ESP-WROOM-32 / ESP32-S development board with CP2102 (Arduino board "ESP32 Dev Module").
// The blue onboard LED (GPIO 2) blinks while waiting and stays on while the phone is connected.
// Open the Serial Monitor at 115200 baud to see what the wristband is doing.
// See firmware/README.md for flashing steps.
//
// NOTE: not yet tested on hardware.

#include <BLEDevice.h>
#include <BLEServer.h>

#define SERVICE_UUID "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define RX_UUID      "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"

const int MOTOR_PIN = 25;
const int LED_PIN   = 2;    // onboard LED on most ESP-WROOM-32 boards
const int SHORT_MS = 200;
const int LONG_MS  = 800;
const int GAP_MS   = 200;

volatile int  pulsesLeft = 0;
volatile int  pulseMs    = SHORT_MS;
volatile bool stopNow    = false;
volatile bool connected  = false;
volatile char lastCmd    = 0;
bool motorOn = false;
unsigned long nextChange = 0;

void startPattern(int count, int ms) {
  pulseMs = ms;
  pulsesLeft = count;
}

class RxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* c) override {
    auto v = c->getValue();
    if (v.length() == 0) return;
    lastCmd = v[0];
    switch (v[0]) {
      case 'L': startPattern(2, SHORT_MS); break;
      case 'R': startPattern(3, SHORT_MS); break;
      case 'C': startPattern(1, SHORT_MS); break;
      case 'A': startPattern(1, LONG_MS);  break;
      case 'W': startPattern(2, LONG_MS);  break;
      case 'S': stopNow = true;            break;
      default: break;  // unknown commands are ignored
    }
  }
};

class ServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* s) override {
    connected = true;
  }
  void onDisconnect(BLEServer* s) override {
    connected = false;
    stopNow = true;                 // never leave the motor running
    BLEDevice::startAdvertising();  // be ready to reconnect
  }
};

void setup() {
  pinMode(MOTOR_PIN, OUTPUT);
  digitalWrite(MOTOR_PIN, LOW);
  pinMode(LED_PIN, OUTPUT);
  Serial.begin(115200);
  Serial.println("Path Pulse wristband starting");

  BLEDevice::init("PATH PULSE");
  BLEServer* server = BLEDevice::createServer();
  server->setCallbacks(new ServerCallbacks());
  BLEService* service = server->createService(SERVICE_UUID);
  BLECharacteristic* rx = service->createCharacteristic(
      RX_UUID,
      BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rx->setCallbacks(new RxCallbacks());
  service->start();

  BLEAdvertising* adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(SERVICE_UUID);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();
  Serial.println("Advertising as PATH PULSE. Open the Path Pulse app and search for wristbands.");
}

void loop() {
  static bool wasConnected = false;
  if (connected != wasConnected) {
    wasConnected = connected;
    Serial.println(connected ? "Phone connected" : "Phone disconnected, advertising again");
  }
  if (lastCmd) {
    Serial.print("Command received: ");
    Serial.println((char)lastCmd);
    lastCmd = 0;
  }
  digitalWrite(LED_PIN, connected ? HIGH : ((millis() / 500) % 2 ? HIGH : LOW));

  if (stopNow) {
    stopNow = false;
    pulsesLeft = 0;
    motorOn = false;
    digitalWrite(MOTOR_PIN, LOW);
  }
  unsigned long now = millis();
  if (now >= nextChange) {
    if (motorOn) {
      digitalWrite(MOTOR_PIN, LOW);
      motorOn = false;
      nextChange = now + GAP_MS;
    } else if (pulsesLeft > 0) {
      pulsesLeft--;
      digitalWrite(MOTOR_PIN, HIGH);
      motorOn = true;
      nextChange = now + pulseMs;
    }
  }
}
