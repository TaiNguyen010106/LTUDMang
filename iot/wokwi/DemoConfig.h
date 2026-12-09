#pragma once
#include <stdint.h>
// Same ID and broker as java-client/wokwi.properties.
// Demo data only: this public broker is shared with other Internet users.
constexpr char DEVICE_ID[] = "B15A0C";
constexpr char MQTT_HOST[] = "broker.hivemq.com";
constexpr uint16_t MQTT_PORT = 1883;
