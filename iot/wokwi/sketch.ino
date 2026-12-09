#include <Arduino.h>
#include <WiFi.h>
#include <PubSubClient.h>
#include <Wire.h>
#include <Adafruit_SSD1306.h>
#include "DemoConfig.h"

constexpr int MAX_WIDTH = 2048;
WiFiClient transport;
PubSubClient mqtt(transport);
Adafruit_SSD1306 display(128, 64, &Wire, -1);
uint8_t bitmap[MAX_WIDTH * 8];
int imageWidth = 0, scrollX = 0;
uint16_t stepMs = 40;
unsigned long lastFrame = 0, lastConnect = 0, lastWifi = 0;
bool screenReady = false;
String commandTopic, statusTopic, clientId;

void showMessage(const String& text) {
  if (!screenReady) return;
  display.clearDisplay(); display.setTextSize(1);
  display.setTextColor(SSD1306_WHITE); display.setCursor(0, 0);
  display.println(text); display.display();
}
void status(const char* text) {
  Serial.println(text);
  mqtt.publish(statusTopic.c_str(), text, true);
}
void received(char*, byte* data, unsigned int size) {
  if (size < 7 || data[0] != 'B' || data[1] != 'T' || data[2] != 1) {
    status("ERROR: invalid header"); return;
  }
  int width = (data[3] << 8) | data[4];
  int speed = (data[5] << 8) | data[6];
  if (width < 1 || width > MAX_WIDTH || size != unsigned(7 + width * 8) || speed < 10 || speed > 500) {
    status("ERROR: invalid size or speed"); return;
  }
  memcpy(bitmap, data + 7, width * 8);
  imageWidth = width; scrollX = 0; stepMs = speed; lastFrame = 0;
  status(screenReady ? "DISPLAYED" : "RECEIVED: display not detected");
}
void setup() {
  Serial.begin(115200);
  commandTopic = String("bangtin/") + DEVICE_ID + "/command";
  statusTopic = String("bangtin/") + DEVICE_ID + "/status";
  // Random MQTT client ID avoids disconnecting another simulator session.
  clientId = String("wokwi-") + DEVICE_ID + "-" + String(uint32_t(esp_random()), HEX);
  Wire.begin(2, 1);
  Wire.beginTransmission(0x3C);
  if (Wire.endTransmission() == 0) screenReady = display.begin(SSD1306_SWITCHCAPVCC, 0x3C);
  showMessage(String("Wokwi ESP32-C3\nID: ") + DEVICE_ID + "\nConnecting Wi-Fi");
  Serial.println(String("Device: ") + DEVICE_ID);
  Serial.println(String("Broker: ") + MQTT_HOST + ":" + MQTT_PORT);
  Serial.println("Command: " + commandTopic);
  Serial.println(screenReady ? "OLED I2C: detected" : "OLED I2C: NOT detected");
  mqtt.setServer(MQTT_HOST, MQTT_PORT); mqtt.setCallback(received);
  if (!mqtt.setBufferSize(MAX_WIDTH * 8 + 256)) Serial.println("ERROR: MQTT buffer allocation");
  mqtt.setSocketTimeout(2);
  WiFi.mode(WIFI_STA); WiFi.begin("Wokwi-GUEST", "", 6); lastWifi = millis();
}
void loop() {
  if (WiFi.status() != WL_CONNECTED) {
    if (millis() - lastWifi > 20000) {
      lastWifi = millis(); Serial.println("Retrying Wokwi-GUEST...");
      WiFi.disconnect(); WiFi.begin("Wokwi-GUEST", "", 6);
    }
  } else {
    if (!mqtt.connected() && millis() - lastConnect >= 5000) {
      lastConnect = millis();
      Serial.println(String("Connecting MQTT: ") + MQTT_HOST);
      if (mqtt.connect(clientId.c_str(), statusTopic.c_str(), 1, true, "OFFLINE")) {
        mqtt.subscribe(commandTopic.c_str(), 1); status("ONLINE");
        if (!imageWidth) showMessage(String("Wokwi ESP32-C3\nID: ") + DEVICE_ID + "\nMQTT connected\nSend from Java");
      } else Serial.println(String("MQTT error: ") + mqtt.state());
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
      for (int y = 0; y < 64; y++)
        if (bitmap[source * 8 + y / 8] & (1 << (y % 8))) display.drawPixel(x, y, SSD1306_WHITE);
    }
    display.display();
    if (imageWidth > 128) scrollX = (scrollX + 1) % (imageWidth + 24);
  }
  delay(1);
}
