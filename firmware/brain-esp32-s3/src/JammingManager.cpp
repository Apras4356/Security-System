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
#define DEAUTH_HISTORY_LEN 60
#define BLACKOUT_GRACE_MS 12000
#define RADAR_ONLINE_TIMEOUT_MS 6000
#define RADAR_UDP_PORT 8888

volatile bool jammingDetected = false;
char jammingReason[128] = "";
volatile uint32_t deauthCount = 0;
volatile bool radarOnline = false;
volatile unsigned long lastRadarPacketMs = 0;
volatile uint16_t radarPacketsPerSec = 0;

// Detailed RF Analytics
static volatile uint32_t rawDeauthOnlyCounter = 0;
static volatile uint32_t rawDisassocOnlyCounter = 0;
static volatile uint8_t lastAttackerMac[6] = {0};
static volatile bool hasAttackerMac = false;
static volatile int8_t lastAttackerRssi = 0;

static uint16_t deauthHistory[DEAUTH_HISTORY_LEN] = {0};
static uint16_t disassocHistory[DEAUTH_HISTORY_LEN] = {0};
static int historyHead = 0;
static uint32_t lastDeauthWindowVal = 0;
static uint32_t lastDisassocWindowVal = 0;
static uint32_t lifetimeDeauth = 0;
static uint32_t lifetimeDisassoc = 0;
static uint32_t wifiDisconnectCount = 0;
static bool wasWifiConnected = true;
static int lastScanApCount = -1;

// Radar Hz calculation
static unsigned long radarRateWindowStartMs = 0;
static uint16_t radarRateCount = 0;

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

// Ultra-fast allocation-free Wi-Fi RX callback
static void IRAM_ATTR mgmtPromiscuousRxCb(void *buf, wifi_promiscuous_pkt_type_t type) {
  if (type != WIFI_PKT_MGMT || buf == NULL) return;
  const wifi_promiscuous_pkt_t *pkt = (const wifi_promiscuous_pkt_t *)buf;
  if (pkt->rx_ctrl.sig_len < 24) return;

  const uint8_t *hdr = pkt->payload;
  uint8_t frameTypeSubtype = hdr[0];
  // 0xC0 = Deauthentication, 0xA0 = Disassociation
  if (frameTypeSubtype != 0xC0 && frameTypeSubtype != 0xA0) return;

  const uint8_t *addr1 = hdr + 4;  // Destination
  const uint8_t *addr2 = hdr + 10; // Source / Transmitter
  const uint8_t *addr3 = hdr + 16; // BSSID

  bool targetsUs =
      macEquals(addr1, brainStaMac) ||
      isBroadcastMac(addr1) ||
      macEquals(addr2, router_mac) ||
      macEquals(addr3, router_mac);

  if (targetsUs) {
    if (frameTypeSubtype == 0xC0) rawDeauthOnlyCounter++;
    else rawDisassocOnlyCounter++;
    for (int i = 0; i < 6; i++) lastAttackerMac[i] = addr2[i];
    lastAttackerRssi = pkt->rx_ctrl.rssi;
    hasAttackerMac = true;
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
  radarRateWindowStartMs = windowStartMs;
  wasWifiConnected = (WiFi.status() == WL_CONNECTED);
  if (wasWifiConnected) wifiStableSinceMs = windowStartMs;
  Serial.println("Wi-Fi Jamming Protection & RF Analytics Engine Started.");
}

void handleRadarUdp() {
  unsigned long now = millis();
  int pktSize = radarUdp.parsePacket();
  while (pktSize > 0) {
    char buf[96];
    int len = radarUdp.read(buf, sizeof(buf) - 1);
    if (len > 0) {
      buf[len] = 0;
      if (strncmp(buf, "PING", 4) == 0 ||
          strcmp(buf, "RADAR_HB:" RADAR_UDP_TOKEN) == 0) {
        lastRadarPacketMs = now;
        radarOnline = true;
        radarRateCount++;
      }
    }
    pktSize = radarUdp.parsePacket();
  }

  if (now - radarRateWindowStartMs >= 1000) {
    radarPacketsPerSec = radarRateCount;
    radarRateCount = 0;
    radarRateWindowStartMs = now;
  }

  if (lastRadarPacketMs > 0 && (now - lastRadarPacketMs > RADAR_ONLINE_TIMEOUT_MS)) {
    radarOnline = false;
    radarPacketsPerSec = 0;
  }
}

void loopJammingDetection() {
  if (!promiscuousReady) return;

  if (!promiscuousPaused) {
    static bool lastEnabled = true;
    if (lastEnabled != jammingDetectionEnabled) {
      lastEnabled = jammingDetectionEnabled;
      esp_wifi_set_promiscuous(jammingDetectionEnabled);
    }
  }

  unsigned long now = millis();

  // Track disconnect transitions
  bool connectedNow = (WiFi.status() == WL_CONNECTED);
  if (wasWifiConnected && !connectedNow) {
    wifiDisconnectCount++;
  }
  wasWifiConnected = connectedNow;

  // --- Layer 1: Rolling 3s Deauth/Disassoc Flood Detector ---
  if (now - windowStartMs >= DEAUTH_WINDOW_MS) {
    uint32_t dCount = rawDeauthOnlyCounter;
    uint32_t aCount = rawDisassocOnlyCounter;
    rawDeauthOnlyCounter = 0;
    rawDisassocOnlyCounter = 0;
    uint32_t total = dCount + aCount;

    lastDeauthWindowVal = dCount;
    lastDisassocWindowVal = aCount;
    lifetimeDeauth += dCount;
    lifetimeDisassoc += aCount;
    deauthCount = total;

    deauthHistory[historyHead] = (uint16_t)(dCount > 65535 ? 65535 : dCount);
    disassocHistory[historyHead] = (uint16_t)(aCount > 65535 ? 65535 : aCount);
    historyHead = (historyHead + 1) % DEAUTH_HISTORY_LEN;
    windowStartMs = now;

    if (jammingDetectionEnabled && total >= DEAUTH_THRESHOLD) {
      jammingDetected = true;
      snprintf(jammingReason, sizeof(jammingReason),
               "Wi-Fi Deauth Flood (%u frames/3s)", (unsigned int)total);
      Serial.printf("!!! JAMMING: %s\n", jammingReason);

      if (systemArmed && !isAlarmActive) {
        triggerSeinagermos(String(jammingReason));
      } else if (!systemArmed && (now - lastDisarmedAlertMs > 60000)) {
        lastDisarmedAlertMs = now;
        sendTelegramMessage("⚠️ *Wi-Fi Deauth Flood Detected* (" + String(total) + " frames/3s) while disarmed.", "Markdown");
      }
    }
  }

  // --- Layer 2: Broadband 2.4GHz RF Blackout Heuristic ---
  if (connectedNow) {
    wifiLostSinceMs = 0;
    if (wifiStableSinceMs == 0) wifiStableSinceMs = now;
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
      lastScanApCount = nets;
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

static String jsonEscape(const String &in) {
  String out;
  out.reserve(in.length() + 4);
  for (size_t i = 0; i < in.length(); i++) {
    char c = in[i];
    if (c == '"' || c == '\\') { out += '\\'; out += c; }
    else if (c < 0x20) out += ' ';
    else out += c;
  }
  return out;
}

String getRfAnalyticsJson() {
  char macStr[18] = "None";
  if (hasAttackerMac) {
    snprintf(macStr, sizeof(macStr), "%02X:%02X:%02X:%02X:%02X:%02X",
             lastAttackerMac[0], lastAttackerMac[1], lastAttackerMac[2],
             lastAttackerMac[3], lastAttackerMac[4], lastAttackerMac[5]);
  }
  char bssidStr[18];
  snprintf(bssidStr, sizeof(bssidStr), "%02X:%02X:%02X:%02X:%02X:%02X",
           router_mac[0], router_mac[1], router_mac[2],
           router_mac[3], router_mac[4], router_mac[5]);

  String j = "{";
  j += "\"enabled\":" + String(jammingDetectionEnabled ? "true" : "false") + ",";
  j += "\"jammingDetected\":" + String(jammingDetected ? "true" : "false") + ",";
  j += "\"jammingReason\":\"" + jsonEscape(String(jammingReason)) + "\",";
  j += "\"threshold\":" + String(DEAUTH_THRESHOLD) + ",";
  j += "\"deauthWindow\":" + String(lastDeauthWindowVal) + ",";
  j += "\"disassocWindow\":" + String(lastDisassocWindowVal) + ",";
  j += "\"totalWindow\":" + String(deauthCount) + ",";
  j += "\"lifetimeDeauth\":" + String(lifetimeDeauth) + ",";
  j += "\"lifetimeDisassoc\":" + String(lifetimeDisassoc) + ",";
  j += "\"attackerMac\":\"" + String(macStr) + "\",";
  j += "\"attackerRssi\":" + String((int)lastAttackerRssi) + ",";
  j += "\"hasAttacker\":" + String(hasAttackerMac ? "true" : "false") + ",";
  j += "\"routerBssid\":\"" + String(bssidStr) + "\",";
  j += "\"rssi\":" + String(WiFi.status() == WL_CONNECTED ? WiFi.RSSI() : 0) + ",";
  j += "\"channel\":" + String(WiFi.channel()) + ",";
  j += "\"disconnects\":" + String(wifiDisconnectCount) + ",";
  j += "\"lastScanApCount\":" + String(lastScanApCount) + ",";
  j += "\"radarOnline\":" + String(radarOnline ? "true" : "false") + ",";
  j += "\"radarHz\":" + String((unsigned int)radarPacketsPerSec) + ",";
  j += "\"deauthHist\":[";
  for (int i = 0; i < DEAUTH_HISTORY_LEN; i++) {
    if (i > 0) j += ",";
    int idx = (historyHead + i) % DEAUTH_HISTORY_LEN;
    j += String(deauthHistory[idx]);
  }
  j += "],\"disassocHist\":[";
  for (int i = 0; i < DEAUTH_HISTORY_LEN; i++) {
    if (i > 0) j += ",";
    int idx = (historyHead + i) % DEAUTH_HISTORY_LEN;
    j += String(disassocHistory[idx]);
  }
  j += "]}";
  return j;
}

static const char *authModeName(wifi_auth_mode_t m) {
  switch (m) {
    case WIFI_AUTH_OPEN: return "OPEN";
    case WIFI_AUTH_WEP: return "WEP";
    case WIFI_AUTH_WPA_PSK: return "WPA";
    case WIFI_AUTH_WPA2_PSK: return "WPA2";
    case WIFI_AUTH_WPA_WPA2_PSK: return "WPA/WPA2";
    case WIFI_AUTH_WPA3_PSK: return "WPA3";
    case WIFI_AUTH_WPA2_WPA3_PSK: return "WPA2/WPA3";
    default: return "OTHER";
  }
}

String runRfChannelScanJson() {
  bool wasPaused = promiscuousPaused;
  setJammingPromiscuousPaused(true);
  esp_wifi_set_csi(false);

  int n = WiFi.scanNetworks(false, true, false, 150);
  lastScanApCount = n;

  uint16_t chCounts[14] = {0};
  int8_t chMaxRssi[14];
  for (int c = 0; c < 14; c++) chMaxRssi[c] = -100;

  String aps = "[";
  int emitted = 0;
  for (int i = 0; i < n; i++) {
    int ch = WiFi.channel(i);
    int rssi = WiFi.RSSI(i);
    if (ch >= 1 && ch <= 13) {
      chCounts[ch]++;
      if (rssi > chMaxRssi[ch]) chMaxRssi[ch] = (int8_t)rssi;
    }
    if (emitted < 25) {
      if (emitted > 0) aps += ",";
      String ssid = WiFi.SSID(i);
      if (ssid.length() == 0) ssid = "(hidden)";
      aps += "{\"ssid\":\"" + jsonEscape(ssid) + "\",";
      aps += "\"bssid\":\"" + WiFi.BSSIDstr(i) + "\",";
      aps += "\"ch\":" + String(ch) + ",";
      aps += "\"rssi\":" + String(rssi) + ",";
      aps += "\"auth\":\"" + String(authModeName(WiFi.encryptionType(i))) + "\"}";
      emitted++;
    }
  }
  aps += "]";

  WiFi.scanDelete();
  esp_wifi_set_csi(true);
  setJammingPromiscuousPaused(wasPaused);

  String j = "{\"total\":" + String(n < 0 ? 0 : n) + ",\"channels\":[";
  for (int c = 1; c <= 13; c++) {
    if (c > 1) j += ",";
    j += "{\"ch\":" + String(c) + ",\"count\":" + String(chCounts[c]) + ",\"maxRssi\":" + String((int)chMaxRssi[c]) + "}";
  }
  j += "],\"aps\":" + aps + "}";
  return j;
}
