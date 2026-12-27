#include "JammingManager.h"
#include "Config.h"
#include "Globals.h"
#include "TelegramManager.h"
#include <WiFi.h>
#include <WiFiUdp.h>
#include <esp_wifi.h>
#include <esp_wifi_types.h>

#define DEAUTH_WINDOW_MS 3000
#define DEAUTH_THRESHOLD 12
#define BLACKOUT_GRACE_MS 12000
#define RADAR_ONLINE_TIMEOUT_MS 6000
#define RADAR_UDP_PORT 8888

volatile bool jammingDetected = false;
char jammingReason[128] = "";
volatile uint32_t deauthCount = 0;
volatile bool radarOnline = false;
volatile unsigned long lastRadarPacketMs = 0;

static volatile uint32_t rawDeauthCounter = 0;
static uint8_t brainStaMac[6] = {0};
static bool promiscuousReady = false;
static bool promiscuousPaused = false;

static WiFiUDP radarUdp;
static unsigned long windowStartMs = 0;
static unsigned long wifiLostSinceMs = 0;
static unsigned long wifiStableSinceMs = 0;
static unsigned long lastDisarmedAlertMs = 0;
static unsigned long lastBlackoutScanMs = 0;

static inline bool macEquals(const uint8_t *a, const uint8_t *b) {
  return memcmp(a, b, 6) == 0;
}

static inline bool isBroadcastMac(const uint8_t *a) {
  return a[0] == 0xFF && a[1] == 0xFF && a[2] == 0xFF &&
         a[3] == 0xFF && a[4] == 0xFF && a[5] == 0xFF;
}

// Keep callback ultra-fast and allocation-free (executes in Wi-Fi RX context)
static void IRAM_ATTR mgmtPromiscuousRxCb(void *buf, wifi_promiscuous_pkt_type_t type) {
  if (type != WIFI_PKT_MGMT || buf == NULL) return;
  const wifi_promiscuous_pkt_t *pkt = (const wifi_promiscuous_pkt_t *)buf;
  if (pkt->rx_ctrl.sig_len < 24) return;

  const uint8_t *hdr = pkt->payload;
  uint8_t frameTypeSubtype = hdr[0];
  // 0xC0 = Deauthentication, 0xA0 = Disassociation
  if (frameTypeSubtype != 0xC0 && frameTypeSubtype != 0xA0) return;

  const uint8_t *addr1 = hdr + 4;  // Destination
  const uint8_t *addr2 = hdr + 10; // Source
  const uint8_t *addr3 = hdr + 16; // BSSID

  bool targetsUs =
      macEquals(addr1, brainStaMac) ||
      isBroadcastMac(addr1) ||
      macEquals(addr2, router_mac) ||
      macEquals(addr3, router_mac);

  if (targetsUs) {
    rawDeauthCounter++;
  }
}

void setJammingPromiscuousPaused(bool paused) {
  if (!promiscuousReady || promiscuousPaused == paused) return;
  promiscuousPaused = paused;
  esp_wifi_set_promiscuous(paused ? false : jammingDetectionEnabled);
}

void setupJamming() {
  WiFi.macAddress(brainStaMac);
  radarUdp.begin(RADAR_UDP_PORT);

  wifi_promiscuous_filter_t filter = {
      .filter_mask = WIFI_PROMIS_FILTER_MASK_MGMT,
  };
  esp_wifi_set_promiscuous_filter(&filter);
  esp_wifi_set_promiscuous_rx_cb(mgmtPromiscuousRxCb);
  esp_wifi_set_promiscuous(jammingDetectionEnabled);

  promiscuousReady = true;
  windowStartMs = millis();
  if (WiFi.status() == WL_CONNECTED) wifiStableSinceMs = millis();
  Serial.println("Wi-Fi Jamming Protection Engine Started (Deauth + 2.4GHz Blackout).");
}

void handleRadarUdp() {
  int pktSize = radarUdp.parsePacket();
  while (pktSize > 0) {
    char buf[96];
    int len = radarUdp.read(buf, sizeof(buf) - 1);
    if (len > 0) {
      buf[len] = 0;
      if (strncmp(buf, "PING", 4) == 0 ||
          strcmp(buf, "RADAR_HB:" RADAR_UDP_TOKEN) == 0) {
        lastRadarPacketMs = millis();
        radarOnline = true;
      }
    }
    pktSize = radarUdp.parsePacket();
  }

  if (lastRadarPacketMs > 0 && (millis() - lastRadarPacketMs > RADAR_ONLINE_TIMEOUT_MS)) {
    radarOnline = false;
  }
}

void loopJammingDetection() {
  if (!promiscuousReady) return;

  // Toggle promiscuous mode live if user flipped Jamming Protection setting
  if (!promiscuousPaused) {
    static bool lastEnabled = true;
    if (lastEnabled != jammingDetectionEnabled) {
      lastEnabled = jammingDetectionEnabled;
      esp_wifi_set_promiscuous(jammingDetectionEnabled);
    }
  }

  unsigned long now = millis();

  // --- Layer 1: Rolling 3s Deauth/Disassoc Flood Detector ---
  if (now - windowStartMs >= DEAUTH_WINDOW_MS) {
    uint32_t count = rawDeauthCounter;
    rawDeauthCounter = 0;
    deauthCount = count;
    windowStartMs = now;

    if (jammingDetectionEnabled && count >= DEAUTH_THRESHOLD) {
      jammingDetected = true;
      snprintf(jammingReason, sizeof(jammingReason),
               "Wi-Fi Deauth Flood (%u frames/3s)", (unsigned int)count);
      Serial.printf("!!! JAMMING: %s\n", jammingReason);

      if (systemArmed && !isAlarmActive) {
        triggerSeinagermos(String(jammingReason));
      } else if (!systemArmed && (now - lastDisarmedAlertMs > 60000)) {
        lastDisarmedAlertMs = now;
        sendTelegramMessage("⚠️ *Wi-Fi Deauth Flood Detected* (" + String(count) + " frames/3s) while disarmed.", "Markdown");
      }
    }
  }

  // --- Layer 2: Broadband 2.4GHz RF Blackout Heuristic ---
  if (WiFi.status() == WL_CONNECTED) {
    wifiLostSinceMs = 0;
    if (wifiStableSinceMs == 0) wifiStableSinceMs = now;
    // Clear jamming state automatically once Wi-Fi has been stable for 15s and deauth quiet
    if (jammingDetected && !isAlarmActive && deauthCount < DEAUTH_THRESHOLD && (now - wifiStableSinceMs > 15000)) {
      jammingDetected = false;
      jammingReason[0] = 0;
    }
  } else {
    wifiStableSinceMs = 0;
    if (wifiLostSinceMs == 0) wifiLostSinceMs = now;

    if (jammingDetectionEnabled && systemArmed && !isAlarmActive &&
        (now - wifiLostSinceMs >= BLACKOUT_GRACE_MS) &&
        (now - lastBlackoutScanMs >= 15000)) {
      lastBlackoutScanMs = now;
      Serial.println("Wi-Fi lost while armed >12s. Running quick 2.4GHz RF blackout scan...");

      bool wasPaused = promiscuousPaused;
      setJammingPromiscuousPaused(true);
      int nets = WiFi.scanNetworks(false, true, false, 150);
      WiFi.scanDelete();
      setJammingPromiscuousPaused(wasPaused);

      bool hadRecentRadar = (lastRadarPacketMs > 0) && (now - lastRadarPacketMs < 60000);
      bool radarStarved = hadRecentRadar && (now - lastRadarPacketMs > BLACKOUT_GRACE_MS);

      if (nets == 0 || (radarStarved && nets <= 1)) {
        jammingDetected = true;
        snprintf(jammingReason, sizeof(jammingReason),
                 "2.4GHz RF Blackout Detected (APs=%d, radarStarved=%d)", nets, radarStarved ? 1 : 0);
        triggerSeinagermos(String(jammingReason));
      } else {
        Serial.printf("Scan saw %d APs — likely router/internet outage, attempting reconnect.\n", nets);
        WiFi.reconnect();
      }
    }
  }
}
