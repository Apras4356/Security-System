#include "LocalSoundManager.h"
#include "CloudManager.h"
#include "Globals.h"
#include "LocalBuiltinSounds.h"
#include <ArduinoJson.h>
#include <LittleFS.h>

#define SOUNDS_DIR "/sounds"
#define SOUNDS_INDEX "/sounds/index.json"
#define UPLOAD_TMP "/sounds/upload.tmp"
#define SECA_HEADER_BYTES 16
#define MAX_CUSTOM_SOUND_BYTES (400 * 1024)

static uint32_t crcTable[256];
static bool crcInit = false;

static void ensureCrcTable() {
  if (crcInit) return;
  for (uint32_t i = 0; i < 256; i++) {
    uint32_t c = i;
    for (int k = 0; k < 8; k++) c = (c & 1) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
    crcTable[i] = c;
  }
  crcInit = true;
}

static uint32_t crcUpdate(uint32_t crc, const uint8_t *data, size_t len) {
  for (size_t i = 0; i < len; i++) crc = crcTable[(crc ^ data[i]) & 0xFF] ^ (crc >> 8);
  return crc;
}

static String hexCrc(uint32_t v) {
  char buf[9];
  snprintf(buf, sizeof(buf), "%08x", (unsigned int)v);
  return String(buf);
}

static bool validateLocalSecaFile(const char *path, float &outDur, uint16_t &outSr, uint32_t &outSize, String &outCrc) {
  ensureCrcTable();
  File f = LittleFS.open(path, FILE_READ);
  if (!f) return false;
  outSize = f.size();
  if (outSize < SECA_HEADER_BYTES || outSize > MAX_CUSTOM_SOUND_BYTES) { f.close(); return false; }

  uint8_t h[SECA_HEADER_BYTES];
  if (f.read(h, SECA_HEADER_BYTES) != SECA_HEADER_BYTES) { f.close(); return false; }
  if (h[0] != 'S' || h[1] != 'E' || h[2] != 'C' || h[3] != 'A' || h[4] != 1 || h[5] != 1) {
    f.close();
    return false;
  }
  outSr = (uint16_t)(h[6] | (h[7] << 8));
  uint32_t totalSamples = (uint32_t)h[8] | ((uint32_t)h[9] << 8) | ((uint32_t)h[10] << 16) | ((uint32_t)h[11] << 24);
  uint32_t expectedCrc = (uint32_t)h[12] | ((uint32_t)h[13] << 8) | ((uint32_t)h[14] << 16) | ((uint32_t)h[15] << 24);
  if (outSr < 8000 || outSr > 48000) { f.close(); return false; }
  if (outSize - SECA_HEADER_BYTES < (totalSamples + 1) / 2) { f.close(); return false; }

  uint32_t crc = 0xFFFFFFFFu;
  uint8_t buf[512];
  while (f.available()) {
    size_t n = f.read(buf, sizeof(buf));
    if (n > 0) crc = crcUpdate(crc, buf, n);
  }
  f.close();
  crc ^= 0xFFFFFFFFu;
  if (crc != expectedCrc) return false;

  outDur = (float)totalSamples / (float)outSr;
  outCrc = hexCrc(crc);
  return true;
}

static bool loadIndex(JsonDocument &doc) {
  if (!LittleFS.exists(SOUNDS_INDEX)) {
    doc.to<JsonArray>();
    return true;
  }
  File f = LittleFS.open(SOUNDS_INDEX, FILE_READ);
  if (!f) { doc.to<JsonArray>(); return false; }
  DeserializationError err = deserializeJson(doc, f);
  f.close();
  if (err || !doc.is<JsonArray>()) { doc.to<JsonArray>(); return false; }
  return true;
}

static bool saveIndex(JsonDocument &doc) {
  File f = LittleFS.open(SOUNDS_INDEX, FILE_WRITE);
  if (!f) return false;
  serializeJson(doc, f);
  f.close();
  return true;
}

static String pendingSyncId = "";
static volatile bool hasPendingSync = false;

static File activeUploadFile;
static String activeUploadName = "";
static uint32_t activeUploadBytes = 0;

void setupLocalSounds() {
  ensureCrcTable();
  if (!LittleFS.exists(SOUNDS_DIR)) {
    LittleFS.mkdir(SOUNDS_DIR);
  }
}

static const LocalBuiltinSound *findBuiltin(const String &id) {
  for (size_t i = 0; i < LOCAL_BUILTIN_SOUND_COUNT; i++) {
    if (id == LOCAL_BUILTIN_SOUNDS[i].id) return &LOCAL_BUILTIN_SOUNDS[i];
  }
  return nullptr;
}

String localSoundsListJson() {
  JsonDocument doc;
  doc["activeSoundId"] = mouthSyncedSoundId;
  doc["activeSoundCrc"] = mouthSyncedSoundCrc;
  doc["syncStatus"] = mouthSyncStatus;
  doc["mouthBtConnected"] = (bool)mouthBtConnected;
  doc["fsUsed"] = (uint32_t)LittleFS.usedBytes();
  doc["fsTotal"] = (uint32_t)LittleFS.totalBytes();

  JsonArray arr = doc["sounds"].to<JsonArray>();
  for (size_t i = 0; i < LOCAL_BUILTIN_SOUND_COUNT; i++) {
    const LocalBuiltinSound &b = LOCAL_BUILTIN_SOUNDS[i];
    JsonObject o = arr.add<JsonObject>();
    o["id"] = b.id;
    o["name"] = b.name;
    o["nameEl"] = b.nameEl;
    o["builtin"] = true;
    o["dur"] = b.durationSec;
    o["size"] = (uint32_t)b.len;
    o["peak"] = b.peakPct;
    o["crc"] = b.crc32;
  }

  JsonDocument idxDoc;
  loadIndex(idxDoc);
  for (JsonObject c : idxDoc.as<JsonArray>()) {
    JsonObject o = arr.add<JsonObject>();
    o["id"] = c["id"].as<String>();
    o["name"] = c["name"].as<String>();
    o["nameEl"] = c["name"].as<String>();
    o["builtin"] = false;
    o["dur"] = c["dur"].as<float>();
    o["size"] = c["size"].as<uint32_t>();
    o["peak"] = c["peak"] | 99.0f;
    o["crc"] = c["crc"].as<String>();
  }

  String out;
  serializeJson(doc, out);
  return out;
}

bool localSoundServeAudio(WebServer &srv, const String &id) {
  const LocalBuiltinSound *b = findBuiltin(id);
  if (b != nullptr) {
    srv.sendHeader("X-Audio-CRC32", b->crc32);
    srv.sendHeader("Cache-Control", "private, max-age=3600");
    srv.send_P(200, "application/octet-stream", (const char *)b->data, b->len);
    return true;
  }

  String path = String(SOUNDS_DIR) + "/" + id + ".seca";
  if (!id.startsWith("loc_") || id.indexOf("..") >= 0 || !LittleFS.exists(path)) {
    return false;
  }
  File f = LittleFS.open(path, FILE_READ);
  if (!f) return false;
  srv.streamFile(f, "application/octet-stream");
  f.close();
  return true;
}

bool localSoundQueueSelect(const String &id) {
  if (findBuiltin(id) != nullptr) {
    pendingSyncId = id;
    hasPendingSync = true;
    mouthSyncStatus = "syncing";
    return true;
  }
  String path = String(SOUNDS_DIR) + "/" + id + ".seca";
  if (!id.startsWith("loc_") || !LittleFS.exists(path)) return false;
  pendingSyncId = id;
  hasPendingSync = true;
  mouthSyncStatus = "syncing";
  return true;
}

void processPendingLocalSoundSync() {
  if (!hasPendingSync || isAlarmActive) return;
  hasPendingSync = false;
  String id = pendingSyncId;
  pendingSyncId = "";

  const LocalBuiltinSound *b = findBuiltin(id);
  if (b != nullptr) {
    if (pushMemoryToMouth(b->id, b->crc32, b->data, b->len)) {
      notifyLocalSoundSelected(b->id, b->crc32);
    }
    return;
  }

  String path = String(SOUNDS_DIR) + "/" + id + ".seca";
  if (!LittleFS.exists(path)) {
    mouthSyncStatus = "error";
    return;
  }

  JsonDocument idxDoc;
  loadIndex(idxDoc);
  String crc = "";
  for (JsonObject c : idxDoc.as<JsonArray>()) {
    if (c["id"].as<String>() == id) {
      crc = c["crc"].as<String>();
      break;
    }
  }
  if (pushLittleFsFileToMouth(id, crc, path.c_str())) {
    notifyLocalSoundSelected(id, crc);
  }
}

bool localSoundDelete(const String &id) {
  if (findBuiltin(id) != nullptr || !id.startsWith("loc_") || id.indexOf("..") >= 0) return false;
  String path = String(SOUNDS_DIR) + "/" + id + ".seca";
  if (LittleFS.exists(path)) LittleFS.remove(path);

  JsonDocument idxDoc;
  loadIndex(idxDoc);
  JsonArray src = idxDoc.as<JsonArray>();
  JsonDocument outDoc;
  JsonArray dst = outDoc.to<JsonArray>();
  for (JsonObject c : src) {
    if (c["id"].as<String>() != id) dst.add(c);
  }
  saveIndex(outDoc);

  if (mouthSyncedSoundId == id) {
    localSoundQueueSelect("builtin-v1-siren");
  }
  return true;
}

bool localSoundBeginUpload(const String &rawName) {
  localSoundAbortUpload();
  setupLocalSounds();
  activeUploadName = rawName;
  activeUploadName.trim();
  if (activeUploadName.length() < 2) activeUploadName = "Custom Siren";
  if (activeUploadName.length() > 48) activeUploadName = activeUploadName.substring(0, 48);
  activeUploadBytes = 0;

  activeUploadFile = LittleFS.open(UPLOAD_TMP, FILE_WRITE);
  return (bool)activeUploadFile;
}

bool localSoundWriteUploadChunk(const uint8_t *buf, size_t len) {
  if (!activeUploadFile) return false;
  if (activeUploadBytes + len > MAX_CUSTOM_SOUND_BYTES) {
    localSoundAbortUpload();
    return false;
  }
  size_t w = activeUploadFile.write(buf, len);
  activeUploadBytes += w;
  return w == len;
}

void localSoundAbortUpload() {
  if (activeUploadFile) activeUploadFile.close();
  if (LittleFS.exists(UPLOAD_TMP)) LittleFS.remove(UPLOAD_TMP);
  activeUploadBytes = 0;
}

String localSoundFinalizeUpload(bool &outOk) {
  outOk = false;
  if (!activeUploadFile) return "{\"error\":\"No active upload\"}";
  activeUploadFile.close();

  float dur = 0;
  uint16_t sr = 0;
  uint32_t sz = 0;
  String crc;
  if (!validateLocalSecaFile(UPLOAD_TMP, dur, sr, sz, crc)) {
    LittleFS.remove(UPLOAD_TMP);
    return "{\"error\":\"Invalid SECA IMA-ADPCM or CRC32 mismatch\"}";
  }

  String id = "loc_" + String(millis(), HEX);
  String finalPath = String(SOUNDS_DIR) + "/" + id + ".seca";
  if (!LittleFS.rename(UPLOAD_TMP, finalPath)) {
    LittleFS.remove(UPLOAD_TMP);
    return "{\"error\":\"Failed to save file to LittleFS\"}";
  }

  JsonDocument idxDoc;
  loadIndex(idxDoc);
  JsonArray arr = idxDoc.as<JsonArray>();
  JsonObject o = arr.add<JsonObject>();
  o["id"] = id;
  o["name"] = activeUploadName;
  o["dur"] = dur;
  o["size"] = sz;
  o["peak"] = 99.0f;
  o["crc"] = crc;
  saveIndex(idxDoc);

  outOk = true;
  JsonDocument resp;
  resp["ok"] = true;
  resp["id"] = id;
  resp["crc"] = crc;
  resp["dur"] = dur;
  resp["size"] = sz;
  String out;
  serializeJson(resp, out);
  return out;
}
