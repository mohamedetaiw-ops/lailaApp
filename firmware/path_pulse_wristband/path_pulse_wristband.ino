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
// NOTE: not yet tested on hardware.

#include <BLEDevice.h>
#include <BLEServer.h>

#define SERVICE_UUID "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define RX_UUID      "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"

const int MOTOR_PIN = 25;
const int SHORT_MS = 200;
const int LONG_MS  = 800;
const int GAP_MS   = 200;

volatile int  pulsesLeft = 0;
volatile int  pulseMs    = SHORT_MS;
volatile bool stopNow    = false;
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
  void onDisconnect(BLEServer* s) override {
    stopNow = true;                 // never leave the motor running
    BLEDevice::startAdvertising();  // be ready to reconnect
  }
};

void setup() {
  pinMode(MOTOR_PIN, OUTPUT);
  digitalWrite(MOTOR_PIN, LOW);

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
}

void loop() {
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
