#include <Arduino.h>
#include <WiFi.h>
#include <WebServer.h>
#include <Preferences.h>
#include <PubSubClient.h>
#include <Wire.h>
#include <Adafruit_SSD1306.h>

// User wiring. Power the OLED from 3V3; ESP GPIO is not 5V tolerant.
constexpr int SDA_PIN = 2, SCL_PIN = 1;
constexpr int MAX_WIDTH = 2048;
constexpr char AP_PASSWORD[] = "bangtin32";
Preferences prefs;
WebServer server(80);
WiFiClient socketClient;
PubSubClient mqtt(socketClient);
Adafruit_SSD1306 display(128, 64, &Wire, -1);
String deviceId, commandTopic, statusTopic, broker;
uint16_t brokerPort = 1883;
uint8_t bitmap[MAX_WIDTH * 8];
int imageWidth = 0, scrollX = 0;
uint16_t stepMs = 40;
bool screenReady = false, restartPending = false, setupMode = false;
unsigned long restartAt = 0, lastFrame = 0, lastMqtt = 0, wifiStarted = 0;
unsigned long bootHeldAt = 0;

void showMessage(const char* text) {
  if (!screenReady) return;
  display.clearDisplay(); display.setCursor(0, 0); display.setTextSize(1);
  display.setTextColor(SSD1306_WHITE); display.println(text); display.display();
}
void status(const char* text) { mqtt.publish(statusTopic.c_str(), text, true); }
void received(char*, byte* data, unsigned int size) {
  if (size < 7 || data[0] != 'B' || data[1] != 'T' || data[2] != 1) { status("ERROR: invalid header"); return; }
  int width = (data[3] << 8) | data[4];
  int speed = (data[5] << 8) | data[6];
  if (width < 1 || width > MAX_WIDTH || size != unsigned(7 + width * 8) || speed < 10 || speed > 500) {
    status("ERROR: invalid size or speed"); return;
  }
  memcpy(bitmap, data + 7, width * 8);
  imageWidth = width; stepMs = speed; scrollX = 0; lastFrame = 0;
  status(screenReady ? "DISPLAYED" : "RECEIVED: display not detected");
}
void startSetup() {
  if (setupMode) return;
  setupMode = true;
  WiFi.mode(WIFI_AP_STA);
  String ap = "ESP-SETUP-" + deviceId;
  WiFi.softAP(ap.c_str(), AP_PASSWORD);
  Serial.println("Setup Wi-Fi: " + ap + " / http://192.168.4.1");
  showMessage("Wi-Fi setup\n192.168.4.1");
}
void setup() {
  Serial.begin(115200);
  pinMode(9, INPUT_PULLUP); // ESP32-C3 Super Mini BOOT button
  WiFi.mode(WIFI_STA);
  deviceId = WiFi.macAddress(); deviceId.replace(":", ""); deviceId = deviceId.substring(6);
  commandTopic = "bangtin/" + deviceId + "/command";
  statusTopic = "bangtin/" + deviceId + "/status";
  Wire.begin(SDA_PIN, SCL_PIN);
  // Probe first: SSD1306 begin() alone does not prove that hardware responded.
  for (uint8_t address : {uint8_t(0x3C), uint8_t(0x3D)}) {
    Wire.beginTransmission(address);
    if (Wire.endTransmission() == 0) { screenReady = display.begin(SSD1306_SWITCHCAPVCC, address); break; }
  }
  Serial.println(screenReady ? "OLED detected (SSD1306 driver)" : "OLED not detected: check SDA=2, SCL=1, 3V3 and GND");
  showMessage("Starting...");
  prefs.begin("bangtin", false);
  broker = prefs.getString("broker", ""); brokerPort = prefs.getUShort("port", 1883);
  server.on("/info", HTTP_GET, []() {
    server.send(200, "text/plain", "device=" + deviceId + "\ncommand=" + commandTopic + "\nstatus=" + statusTopic + "\n");
  });
  server.on("/configure", HTTP_POST, []() {
    String ssid = server.arg("ssid"), password = server.arg("password"), host = server.arg("broker");
    int port = server.arg("port").toInt();
    if (ssid.length() < 1 || ssid.length() > 32 || password.length() > 63 || host.length() < 1 || host.length() > 253 || port < 1 || port > 65535) {
      server.send(400, "text/plain", "Invalid SSID, password, broker or port"); return;
    }
    prefs.putString("ssid", ssid); prefs.putString("password", password);
    prefs.putString("broker", host); prefs.putUShort("port", port);
    server.send(200, "text/plain", "Saved. ESP will restart and try Wi-Fi. Device: " + deviceId);
    restartPending = true; restartAt = millis();
  });
  server.begin();
  mqtt.setServer(broker.c_str(), brokerPort); mqtt.setCallback(received);
  mqtt.setBufferSize(MAX_WIDTH * 8 + 256); mqtt.setSocketTimeout(2);
  WiFi.mode(WIFI_STA);
  String ssid = prefs.getString("ssid", "");
  if (ssid.isEmpty()) startSetup();
  else { WiFi.begin(ssid.c_str(), prefs.getString("password", "").c_str()); wifiStarted = millis(); }
  Serial.println("Device: " + deviceId + " topic: " + commandTopic);
}
void loop() {
  server.handleClient();
  if (Serial.available() && Serial.read() == '?') {
    Serial.println("Device: " + deviceId);
    Serial.println(screenReady ? "OLED I2C: detected" : "OLED I2C: NOT detected");
    Serial.println("Wi-Fi status: " + String(WiFi.status()));
    Serial.println("IP: " + WiFi.localIP().toString());
    Serial.println(setupMode ? "Setup AP: ESP-SETUP-" + deviceId : "Setup AP: off");
    Serial.println(mqtt.connected() ? "MQTT: connected" : "MQTT: disconnected");
  }
  if (digitalRead(9) == LOW) {
    if (!bootHeldAt) bootHeldAt = millis();
    if (millis() - bootHeldAt > 3000) startSetup();
  } else bootHeldAt = 0;
  if (restartPending && millis() - restartAt > 1000) ESP.restart();
  if (WiFi.status() != WL_CONNECTED) {
    if (!setupMode && millis() - wifiStarted > 20000) startSetup();
  } else {
    // Keep the AP reachable during this setup session, including after a failed configuration.
    if (!mqtt.connected() && !broker.isEmpty() && millis() - lastMqtt > 5000) {
      lastMqtt = millis();
      String clientId = "bangtin-" + deviceId;
      if (mqtt.connect(clientId.c_str(), statusTopic.c_str(), 1, true, "OFFLINE")) {
        mqtt.subscribe(commandTopic.c_str(), 1); status("ONLINE");
        if (imageWidth == 0) showMessage(("ID: " + deviceId + "\nIP: " + WiFi.localIP().toString() + "\nMQTT connected").c_str());
      }
    }
    mqtt.loop();
  }
  if (screenReady && imageWidth && millis() - lastFrame >= stepMs) {
    lastFrame = millis(); display.clearDisplay();
    int origin = imageWidth <= 128 ? (128 - imageWidth) / 2 : -scrollX;
    for (int x = 0; x < 128; x++) {
      int source = x - origin;
      if (imageWidth > 128) source = (source % (imageWidth + 24) + imageWidth + 24) % (imageWidth + 24);
      if (source < 0 || source >= imageWidth) continue;
      for (int y = 0; y < 64; y++) if (bitmap[source * 8 + y / 8] & (1 << (y % 8))) display.drawPixel(x, y, SSD1306_WHITE);
    }
    display.display();
    if (imageWidth > 128) scrollX = (scrollX + 1) % (imageWidth + 24);
  }
  delay(1);
}
