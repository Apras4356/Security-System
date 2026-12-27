#include <Arduino.h>
#include <WiFi.h>
#include <WiFiUdp.h>
#include <WiFiManager.h>

const char* brainIP = "255.255.255.255"; // Broadcast so the Brain can hear it anywhere
#define RADAR_UDP_TOKEN "SecSys_Radar_2026"
WiFiUDP udp;
WiFiUDP stateUdp;
unsigned long lastPing = 0;
unsigned long lastPresenceHb = 0;
unsigned long lastArmedSignal = 0;
unsigned long wifiLostSince = 0;
bool isArmed = false;

void setup() {
  Serial.begin(115200);
  delay(1000);

  Serial.println("\n--- Starting Radar Access Point Node V2 ---");

  WiFiManager wm;
  Serial.println("Connecting to Wi-Fi...");
  bool res = wm.autoConnect("RadarNode-Setup", "SecuredRadarSetup!");

  if (!res) {
    Serial.println("Failed to connect to Wi-Fi! Rebooting...");
    delay(3000);
    ESP.restart();
  }

  Serial.println("\nWiFi Connected!");
  Serial.print("My MAC Address is: ");
  Serial.println(WiFi.macAddress());

  udp.begin(8888);
  stateUdp.begin(8889);
}

void loop() {
  // Auto-reconnect guard if Wi-Fi drops transiently
  if (WiFi.status() != WL_CONNECTED) {
    if (wifiLostSince == 0) {
      wifiLostSince = millis();
    } else if (millis() - wifiLostSince > 15000) {
      Serial.println("Wi-Fi lost >15s, reconnecting...");
      WiFi.reconnect();
      wifiLostSince = millis();
    }
    delay(100);
    return;
  }
  wifiLostSince = 0;

  int packetSize = stateUdp.parsePacket();
  if (packetSize) {
    char packetBuffer[255];
    int len = stateUdp.read(packetBuffer, 254);
    if (len > 0) packetBuffer[len] = 0;
    String msg = String(packetBuffer);
    if (msg == "STATE:ARMED:" RADAR_UDP_TOKEN) {
      lastArmedSignal = millis();
      if (!isArmed) {
        Serial.println("System ARMED. Starting 20Hz radar PING...");
        isArmed = true;
      }
    } else if (msg == "STATE:DISARMED:" RADAR_UDP_TOKEN) {
      if (isArmed) {
        Serial.println("System DISARMED. Entering low-power standby mode...");
      }
      isArmed = false;
    }
  }

  // If we haven't heard from Brain in 5 seconds, drop out of 20Hz mode
  if (isArmed && (millis() - lastArmedSignal > 5000)) {
    Serial.println("Lost heartbeat from Brain. Entering standby...");
    isArmed = false;
  }

  // Always send a lightweight 1Hz presence heartbeat so Brain can detect RF starvation
  if (millis() - lastPresenceHb > 1000) {
    udp.beginPacket(brainIP, 8888);
    udp.print("RADAR_HB:" RADAR_UDP_TOKEN);
    udp.endPacket();
    lastPresenceHb = millis();
  }

  if (isArmed) {
    // Send a CSI sensing packet every 50ms (20Hz)
    if (millis() - lastPing > 50) {
      udp.beginPacket(brainIP, 8888);
      udp.write((const uint8_t*)"PING", 4);
      udp.endPacket();
      lastPing = millis();
    }
  } else {
    delay(50);
  }
}
