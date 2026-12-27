#include "CloudManager.h"
#include "Config.h"
#include "Globals.h"
#include "JammingManager.h"
#include "SecurityManager.h"
#include "TelegramManager.h"
#include <ArduinoJson.h>
#include <HTTPClient.h>
#include <LittleFS.h>
#include <WiFi.h>
#include <WiFiClient.h>
#include <WiFiClientSecure.h>
#include <esp_wifi.h>
#include <mbedtls/base64.h>

#define CACHED_ALARM_PATH "/cached_alarm.seca"
#define CLOUD_SYNC_INTERVAL_MS 4000

extern volatile float remoteBatteryVoltage;
extern int getBatteryPercentage(float voltage);

String cloudPortalUrl = "";
String cloudDeviceKey = "";
volatile bool cloudLastSyncOk = false;
volatile unsigned long lastCloudSyncSuccessMs = 0;
volatile bool mouthBtConnected = false;
String mouthSyncedSoundId = "";
String mouthSyncedSoundCrc = "";
String mouthSyncStatus = "pending";
SemaphoreHandle_t mouthSerialMutex = nullptr;

// Track last known cloud sound selection so local sound choices are never clobbered
static String lastObservedCloudSoundId = "";
static String lastObservedCloudSoundCrc = "";
static bool localSoundOverrideActive = false;

static unsigned long lastCloudSyncMs = 0;
static volatile bool syncNowFlag = true;
static volatile bool mouthUploadActive = false;

static void handleMouthLine(const String &line) {
  if (line == "T" || line == "t") {
    triggerSeinagermos("MANUAL TEST: Mouth ESP32 Button");
  } else if (line.startsWith("ST:")) {
    int btIdx = line.indexOf("BT=");
    if (btIdx >= 0) {
      mouthBtConnected = (line.charAt(btIdx + 3) == '1');
    }
    int idIdx = line.indexOf("ID=");
    int crcIdx = line.indexOf(",CRC=");
    if (idIdx >= 0 && crcIdx > idIdx) {
      mouthSyncedSoundId = line.substring(idIdx + 3, crcIdx);
    }
    if (crcIdx >= 0) {
      mouthSyncedSoundCrc = line.substring(crcIdx + 5);
      mouthSyncedSoundCrc.toLowerCase();
    }
  }
}

void setupCloud() {
  if (mouthSerialMutex == nullptr) {
    mouthSerialMutex = xSemaphoreCreateMutex();
  }
  mouthSerialSendLine("Q");
}

void requestCloudSyncNow() {
  syncNowFlag = true;
}

void notifyLocalSoundSelected(const String &soundId, const String &crcHex) {
  localSoundOverrideActive = true;
  (void)soundId;
  (void)crcHex;
}

void mouthSerialSendLine(const String &line) {
  if (mouthSerialMutex != nullptr && !mouthUploadActive) {
    if (xSemaphoreTake(mouthSerialMutex, pdMS_TO_TICKS(150)) == pdTRUE) {
      Serial2.println(line);
      xSemaphoreGive(mouthSerialMutex);
      return;
    }
  }
  if (line == "A" || line == "S") {
    Serial2.println(line);
  }
}

void pollMouthSerial() {
  if (mouthUploadActive || mouthSerialMutex == nullptr) return;
  if (xSemaphoreTake(mouthSerialMutex, pdMS_TO_TICKS(10)) != pdTRUE) return;

  while (Serial2.available()) {
    String line = Serial2.readStringUntil('\n');
    line.trim();
    if (line.length() > 0) handleMouthLine(line);
  }
  xSemaphoreGive(mouthSerialMutex);
}

static bool waitMouthReply(String &outLine, unsigned long timeoutMs) {
  unsigned long start = millis();
  while (millis() - start < timeoutMs) {
    if (Serial2.available()) {
      outLine = Serial2.readStringUntil('\n');
      outLine.trim();
      if (outLine.startsWith("ST:") || outLine == "T" || outLine == "t") {
        handleMouthLine(outLine);
        continue;
      }
      if (outLine.length() > 0) return true;
    }
    vTaskDelay(1 / portTICK_PERIOD_MS);
  }
  return false;
}

static bool sendChunkBase64ToMouth(const uint8_t *rawChunk, size_t n) {
  unsigned char b64Buf[420];
  size_t outLen = 0;
  if (mbedtls_base64_encode(b64Buf, sizeof(b64Buf) - 1, &outLen, rawChunk, n) != 0) {
    return false;
  }
  b64Buf[outLen] = '\0';
  Serial2.print("D:");
  Serial2.println((const char *)b64Buf);

  String reply;
  return waitMouthReply(reply, 1500) && reply == "K";
}

bool pushMemoryToMouth(const String &soundId, const String &crcHex, const uint8_t *data, size_t len) {
  if (isAlarmActive || data == nullptr || len < 16) return false;
  if (data[0] != 'S' || data[1] != 'E' || data[2] != 'C' || data[3] != 'A') return false;
  if (mouthSerialMutex == nullptr) return false;

  mouthSyncStatus = "syncing";
  if (xSemaphoreTake(mouthSerialMutex, pdMS_TO_TICKS(1500)) != pdTRUE) {
    mouthSyncStatus = "error";
    return false;
  }
  mouthUploadActive = true;
  while (Serial2.available()) Serial2.read();

  Serial2.printf("U:%s:%u:%s\n", soundId.c_str(), (unsigned int)len, crcHex.c_str());
  String reply;
  if (!waitMouthReply(reply, 2000) || reply != "OK_U") {
    mouthUploadActive = false;
    xSemaphoreGive(mouthSerialMutex);
    mouthSyncStatus = "error";
    return false;
  }

  bool ok = true;
  size_t offset = 0;
  while (offset < len) {
    if (isAlarmActive) { ok = false; break; }
    size_t n = (len - offset > 300) ? 300 : (len - offset);
    if (!sendChunkBase64ToMouth(data + offset, n)) {
      ok = false;
      break;
    }
    offset += n;
  }

  if (ok) {
    Serial2.println("E");
    if (waitMouthReply(reply, 5000) && reply.startsWith("DONE:")) {
      mouthSyncedSoundId = soundId;
      mouthSyncedSoundCrc = crcHex;
      mouthSyncStatus = "synced";
      Serial.println("Mouth synced from flash: " + reply);
    } else {
      mouthSyncStatus = "error";
      ok = false;
    }
  } else {
    mouthSyncStatus = "error";
  }

  mouthUploadActive = false;
  xSemaphoreGive(mouthSerialMutex);
  return ok;
}

bool pushLittleFsFileToMouth(const String &soundId, const String &crcHex, const char *path) {
  if (isAlarmActive || mouthSerialMutex == nullptr) return false;
  File f = LittleFS.open(path, FILE_READ);
  if (!f) {
    mouthSyncStatus = "error";
    return false;
  }
  uint32_t totalSize = f.size();
  if (totalSize < 16) {
    f.close();
    mouthSyncStatus = "error";
    return false;
  }
  uint8_t magic[4];
  f.read(magic, 4);
  if (magic[0] != 'S' || magic[1] != 'E' || magic[2] != 'C' || magic[3] != 'A') {
    f.close();
    mouthSyncStatus = "error";
    return false;
  }
  f.seek(0);

  mouthSyncStatus = "syncing";
  if (xSemaphoreTake(mouthSerialMutex, pdMS_TO_TICKS(1500)) != pdTRUE) {
    f.close();
    mouthSyncStatus = "error";
    return false;
  }
  mouthUploadActive = true;
  while (Serial2.available()) Serial2.read();

  Serial2.printf("U:%s:%u:%s\n", soundId.c_str(), (unsigned int)totalSize, crcHex.c_str());
  String reply;
  if (!waitMouthReply(reply, 2000) || reply != "OK_U") {
    f.close();
    mouthUploadActive = false;
    xSemaphoreGive(mouthSerialMutex);
    mouthSyncStatus = "error";
    return false;
  }

  uint8_t rawChunk[300];
  bool ok = true;
  while (f.available()) {
    if (isAlarmActive) { ok = false; break; }
    size_t n = f.read(rawChunk, sizeof(rawChunk));
    if (n == 0) break;
    if (!sendChunkBase64ToMouth(rawChunk, n)) {
      ok = false;
      break;
    }
  }
  f.close();

  if (ok) {
    Serial2.println("E");
    if (waitMouthReply(reply, 5000) && reply.startsWith("DONE:")) {
      mouthSyncedSoundId = soundId;
      mouthSyncedSoundCrc = crcHex;
      mouthSyncStatus = "synced";
      Serial.println("Mouth synced from LittleFS: " + reply);
    } else {
      mouthSyncStatus = "error";
      ok = false;
    }
  } else {
    mouthSyncStatus = "error";
  }

  mouthUploadActive = false;
  xSemaphoreGive(mouthSerialMutex);
  return ok;
}

static bool beginHttp(HTTPClient &http, WiFiClient &plainClient, WiFiClientSecure &secureClient, const String &url) {
  http.setTimeout(10000);
  if (url.startsWith("https://")) {
    secureClient.setInsecure();
    return http.begin(secureClient, url);
  }
  return http.begin(plainClient, url);
}

static String normalizeBaseUrl(const String &raw) {
  String u = raw;
  u.trim();
  while (u.endsWith("/")) u.remove(u.length() - 1);
  return u;
}

static bool downloadAndPushSoundToMouth(const String &baseUrl, const String &soundId,
                                        const String &crcHex, const String &downloadPath) {
  if (isAlarmActive) return false;
  mouthSyncStatus = "syncing";

  String fullUrl = baseUrl + downloadPath;
  Serial.printf("Cloud: Downloading alarm sound %s...\n", soundId.c_str());

  WiFiClient plainClient;
  WiFiClientSecure secureClient;
  HTTPClient http;
  if (!beginHttp(http, plainClient, secureClient, fullUrl)) {
    mouthSyncStatus = "error";
    return false;
  }
  http.addHeader("X-Device-Key", cloudDeviceKey);

  int code = http.GET();
  if (code != 200) {
    http.end();
    mouthSyncStatus = "error";
    return false;
  }

  File f = LittleFS.open(CACHED_ALARM_PATH, FILE_WRITE);
  if (!f) {
    http.end();
    mouthSyncStatus = "error";
    return false;
  }

  WiFiClient *stream = http.getStreamPtr();
  int contentLen = http.getSize();
  uint8_t buf[512];
  uint32_t totalRead = 0;
  unsigned long lastDataMs = millis();

  while (http.connected() && (contentLen < 0 || totalRead < (uint32_t)contentLen)) {
    size_t avail = stream->available();
    if (avail > 0) {
      size_t toRead = avail > sizeof(buf) ? sizeof(buf) : avail;
      int n = stream->readBytes(buf, toRead);
      if (n > 0) {
        f.write(buf, n);
        totalRead += n;
        lastDataMs = millis();
      }
    } else if (millis() - lastDataMs > 8000) {
      break;
    } else {
      vTaskDelay(5 / portTICK_PERIOD_MS);
    }
  }
  f.close();
  http.end();

  if (totalRead < 16 || (contentLen > 0 && totalRead != (uint32_t)contentLen)) {
    mouthSyncStatus = "error";
    return false;
  }

  return pushLittleFsFileToMouth(soundId, crcHex, CACHED_ALARM_PATH);
}

static void postCommandAcks(const String &baseUrl, JsonArray acks) {
  if (acks.size() == 0) return;
  JsonDocument doc;
  doc["results"] = acks;
  String body;
  serializeJson(doc, body);

  WiFiClient plainClient;
  WiFiClientSecure secureClient;
  HTTPClient http;
  if (!beginHttp(http, plainClient, secureClient, baseUrl + "/api/device/ack")) return;
  http.addHeader("Content-Type", "application/json");
  http.addHeader("X-Device-Key", cloudDeviceKey);
  http.POST(body);
  http.end();
}

void syncCloudTick() {
  if (cloudPortalUrl.length() < 8 || cloudDeviceKey.length() < 8) {
    cloudLastSyncOk = false;
    return;
  }
  if (WiFi.status() != WL_CONNECTED) {
    cloudLastSyncOk = false;
    return;
  }

  unsigned long now = millis();
  if (!syncNowFlag && (now - lastCloudSyncMs < CLOUD_SYNC_INTERVAL_MS)) return;
  syncNowFlag = false;
  lastCloudSyncMs = now;

  String baseUrl = normalizeBaseUrl(cloudPortalUrl);

  JsonDocument hb;
  hb["armed"] = (bool)systemArmed;
  hb["alarmActive"] = (bool)isAlarmActive;
  hb["alarmReason"] = isAlarmActive ? String(alarmReason) : "";
  hb["jammingDetected"] = (bool)jammingDetected;
  hb["jammingReason"] = jammingDetected ? String(jammingReason) : "";
  hb["deauthCount"] = (uint32_t)deauthCount;
  hb["radarOnline"] = (bool)radarOnline;
  hb["csiScore"] = (float)gaitDisturbanceScore;
  float dynThr = 0.85f - ((activeAPCount - 1) * 0.08f);
  if (dynThr < 0.55f) dynThr = 0.55f;
  hb["csiThreshold"] = dynThr;
  hb["activeApCount"] = activeAPCount;
  hb["outsideBatteryPct"] = getBatteryPercentage(remoteBatteryVoltage);
  hb["outsideBatteryV"] = (float)remoteBatteryVoltage;
  hb["mouthBtConnected"] = (bool)mouthBtConnected;
  hb["mouthTargetSpeaker"] = targetSpeaker;
  hb["mouthSyncedSoundId"] = mouthSyncedSoundId;
  hb["mouthSyncStatus"] = mouthSyncStatus;
  hb["localIp"] = WiFi.localIP().toString();

  JsonObject sensors = hb["sensors"].to<JsonObject>();
  sensors["laserEnabled"] = laserEnabled;
  sensors["smokeEnabled"] = smokeEnabled;
  sensors["wifiDetectionEnabled"] = wifiDetectionEnabled;
  sensors["jammingDetectionEnabled"] = jammingDetectionEnabled;

  String payload;
  serializeJson(hb, payload);

  setJammingPromiscuousPaused(true);
  esp_wifi_set_csi(false);

  WiFiClient plainClient;
  WiFiClientSecure secureClient;
  HTTPClient http;
  if (!beginHttp(http, plainClient, secureClient, baseUrl + "/api/device/heartbeat")) {
    cloudLastSyncOk = false;
    esp_wifi_set_csi(true);
    setJammingPromiscuousPaused(false);
    return;
  }
  http.addHeader("Content-Type", "application/json");
  http.addHeader("X-Device-Key", cloudDeviceKey);

  int code = http.POST(payload);
  if (code != 200) {
    cloudLastSyncOk = false;
    http.end();
    esp_wifi_set_csi(true);
    setJammingPromiscuousPaused(false);
    return;
  }

  String respStr = http.getString();
  http.end();

  cloudLastSyncOk = true;
  lastCloudSyncSuccessMs = millis();

  JsonDocument resp;
  if (deserializeJson(resp, respStr)) {
    esp_wifi_set_csi(true);
    setJammingPromiscuousPaused(false);
    return;
  }

  bool forceCloudSoundSync = false;
  JsonDocument ackDoc;
  JsonArray acks = ackDoc.to<JsonArray>();

  if (resp["pendingCommands"].is<JsonArray>()) {
    for (JsonObject cmd : resp["pendingCommands"].as<JsonArray>()) {
      String id = cmd["id"].as<String>();
      String type = cmd["type"].as<String>();
      JsonObject p = cmd["payload"].as<JsonObject>();
      bool ok = true;

      if (type == "arm") {
        if (!systemArmed && !isAlarmActive) resetSystemState();
      } else if (type == "disarm") {
        disarmSystem();
      } else if (type == "trigger_alarm") {
        triggerSeinagermos("Remote V2 Panic Alarm");
      } else if (type == "stop_alarm") {
        stopAlarmOnly();
      } else if (type == "set_sensors" && !p.isNull()) {
        if (p["laserEnabled"].is<bool>()) laserEnabled = p["laserEnabled"].as<bool>();
        if (p["smokeEnabled"].is<bool>()) smokeEnabled = p["smokeEnabled"].as<bool>();
        if (p["wifiDetectionEnabled"].is<bool>()) wifiDetectionEnabled = p["wifiDetectionEnabled"].as<bool>();
        if (p["jammingDetectionEnabled"].is<bool>()) jammingDetectionEnabled = p["jammingDetectionEnabled"].as<bool>();
        saveSensorPrefs();
      } else if (type == "test_sound") {
        mouthSerialSendLine("P");
      } else if (type == "select_sound") {
        forceCloudSoundSync = true;
        localSoundOverrideActive = false;
        mouthSyncStatus = "pending";
      } else {
        ok = false;
      }

      JsonObject a = acks.add<JsonObject>();
      a["id"] = id;
      a["status"] = ok ? "acked" : "failed";
      syncNowFlag = true;
    }
  }

  if (acks.size() > 0) postCommandAcks(baseUrl, acks);

  // Respect local sound choice unless user explicitly changed it on the cloud portal
  if (!isAlarmActive && resp["activeSound"].is<JsonObject>()) {
    JsonObject snd = resp["activeSound"].as<JsonObject>();
    String wantedId = snd["id"].as<String>();
    String wantedCrc = snd["crc32"].as<String>();
    wantedCrc.toLowerCase();
    String dlPath = snd["downloadUrl"].as<String>();

    bool cloudSelectionChanged =
        (lastObservedCloudSoundId.length() > 0) &&
        (wantedId != lastObservedCloudSoundId || wantedCrc != lastObservedCloudSoundCrc);

    lastObservedCloudSoundId = wantedId;
    lastObservedCloudSoundCrc = wantedCrc;

    if (cloudSelectionChanged || forceCloudSoundSync) {
      localSoundOverrideActive = false;
    }

    if (!localSoundOverrideActive && wantedId.length() > 0 && dlPath.length() > 0) {
      if (mouthSyncedSoundId.length() == 0) {
        mouthSerialSendLine("Q");
      } else if (mouthSyncedSoundId != wantedId || (wantedCrc.length() > 0 && mouthSyncedSoundCrc != wantedCrc)) {
        downloadAndPushSoundToMouth(baseUrl, wantedId, wantedCrc, dlPath);
        syncNowFlag = true;
      } else {
        mouthSyncStatus = "synced";
      }
    }
  }

  esp_wifi_set_csi(true);
  setJammingPromiscuousPaused(false);
}
