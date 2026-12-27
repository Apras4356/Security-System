#include <Adafruit_NeoPixel.h>
#include <Arduino.h>
#include <BluetoothA2DPSource.h>
#include <LittleFS.h>
#include <Preferences.h>
#include <mbedtls/base64.h>
#include "default_siren_adpcm.h"

#define RX2_PIN 16
#define TX2_PIN 17
#define BUTTON_PIN 0
#define MOUTH_UART_BAUD 115200

#define SECA_HEADER_BYTES 16
#define ADPCM_RING_SIZE 8192
#define ALARM_FILE_PATH "/alarm.seca"
#define ALARM_TMP_PATH "/alarm.tmp"

// Standard Intel/DVI IMA-ADPCM tables (matches web-portal/src/shared/adpcm.ts)
static const int8_t IMA_INDEX_TABLE[16] = {
    -1, -1, -1, -1, 2, 4, 6, 8,
    -1, -1, -1, -1, 2, 4, 6, 8,
};

static const int16_t IMA_STEP_TABLE[89] = {
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
    19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
    50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
    130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
    337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
    876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
    2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
    5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
    15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
};

static uint32_t crc32_table[256];
static void initCrc32Table() {
  for (uint32_t i = 0; i < 256; i++) {
    uint32_t c = i;
    for (int k = 0; k < 8; k++) {
      c = (c & 1) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
    }
    crc32_table[i] = c;
  }
}

static uint32_t crc32Update(uint32_t crc, const uint8_t *data, size_t len) {
  for (size_t i = 0; i < len; i++) {
    crc = crc32_table[(crc ^ data[i]) & 0xFF] ^ (crc >> 8);
  }
  return crc;
}

static String crc32ToHex(uint32_t crc) {
  char buf[9];
  snprintf(buf, sizeof(buf), "%08x", (unsigned int)crc);
  return String(buf);
}

struct SecaHeader {
  uint16_t sampleRate;
  uint32_t totalSamples;
  uint32_t payloadCrc32;
};

static bool parseSecaHeaderBytes(const uint8_t *hdr, size_t fileLen, SecaHeader &out) {
  if (fileLen < SECA_HEADER_BYTES) return false;
  if (hdr[0] != 'S' || hdr[1] != 'E' || hdr[2] != 'C' || hdr[3] != 'A') return false;
  if (hdr[4] != 1 || hdr[5] != 1) return false; // v1, mono
  out.sampleRate = (uint16_t)(hdr[6] | (hdr[7] << 8));
  out.totalSamples = (uint32_t)hdr[8] | ((uint32_t)hdr[9] << 8) | ((uint32_t)hdr[10] << 16) | ((uint32_t)hdr[11] << 24);
  out.payloadCrc32 = (uint32_t)hdr[12] | ((uint32_t)hdr[13] << 8) | ((uint32_t)hdr[14] << 16) | ((uint32_t)hdr[15] << 24);
  if (out.sampleRate < 8000 || out.sampleRate > 48000) return false;
  uint32_t expectedPayload = (out.totalSamples + 1) / 2;
  if (fileLen - SECA_HEADER_BYTES < expectedPayload) return false;
  return true;
}

static bool validateSecaFile(const char *path, SecaHeader &outHeader, uint32_t &outFileSize) {
  File f = LittleFS.open(path, FILE_READ);
  if (!f) return false;
  outFileSize = f.size();
  if (outFileSize < SECA_HEADER_BYTES) {
    f.close();
    return false;
  }
  uint8_t hdr[SECA_HEADER_BYTES];
  if (f.read(hdr, SECA_HEADER_BYTES) != SECA_HEADER_BYTES) {
    f.close();
    return false;
  }
  if (!parseSecaHeaderBytes(hdr, outFileSize, outHeader)) {
    f.close();
    return false;
  }
  uint32_t crc = 0xFFFFFFFFu;
  uint8_t buf[512];
  while (f.available()) {
    size_t n = f.read(buf, sizeof(buf));
    if (n > 0) crc = crc32Update(crc, buf, n);
  }
  f.close();
  crc ^= 0xFFFFFFFFu;
  return crc == outHeader.payloadCrc32;
}

// --- Hardware & BT ---
Adafruit_NeoPixel LED_RGB(1, 22, NEO_GRBW + NEO_KHZ800);
BluetoothA2DPSource a2dp_source;
Preferences preferences;

// --- Playback State ---
volatile bool isAlarmTriggered = false;
volatile bool isTestPlaying = false;
unsigned long testStartTime = 0;
bool testNeedsRebootAfter = false;

volatile bool btConnected = false;
volatile bool newlyConnected = false;
volatile bool newlyDisconnected = false;
unsigned long ledTurnOffTime = 0;
bool isLedGreen = false;

String targetSpeaker = "";
bool isBtStarted = false;
bool isArmed = false;
unsigned long lastHeartbeatTime = 0;
unsigned long lastButtonPress = 0;

// --- Active Sound Metadata ---
bool useFlashFile = false;
String activeSoundId = "";
String activeSoundCrc = "";
uint32_t activeTotalSamples = 0;
uint32_t activePayloadSize = 0;

// --- Lock-free Ring Buffer for LittleFS -> BT Callback ---
static uint8_t adpcmRing[ADPCM_RING_SIZE];
volatile uint32_t ringReadIdx = 0;
volatile uint32_t ringWriteIdx = 0;
volatile bool needDecoderReset = false;
File playbackFile;
uint32_t fileReadOffset = 0; // bytes read past SECA header

// --- IMA-ADPCM Decoder State (used only inside get_audio_data callback) ---
static int32_t adpcmPredictor = 0;
static int32_t adpcmStepIndex = 0;
static uint32_t decodedSampleCount = 0;
static uint32_t embeddedByteOffset = 0;
static bool haveHighNibble = false;
static uint8_t pendingHighNibble = 0;
static int16_t prevSample = 0;
static int16_t currSample = 0;
static bool upsampleHalf = false; // false = midpoint, true = new sample

static inline int16_t decodeImaNibble(uint8_t nibble) {
  int32_t step = IMA_STEP_TABLE[adpcmStepIndex];
  int32_t delta = step >> 3;
  if (nibble & 4) delta += step;
  if (nibble & 2) delta += step >> 1;
  if (nibble & 1) delta += step >> 2;

  adpcmPredictor += (nibble & 8) ? -delta : delta;
  if (adpcmPredictor > 32767) adpcmPredictor = 32767;
  else if (adpcmPredictor < -32768) adpcmPredictor = -32768;

  adpcmStepIndex += IMA_INDEX_TABLE[nibble & 0x0F];
  if (adpcmStepIndex < 0) adpcmStepIndex = 0;
  else if (adpcmStepIndex > 88) adpcmStepIndex = 88;

  return (int16_t)adpcmPredictor;
}

static inline void resetDecoderState() {
  adpcmPredictor = 0;
  adpcmStepIndex = 0;
  decodedSampleCount = 0;
  embeddedByteOffset = 0;
  haveHighNibble = false;
  pendingHighNibble = 0;
  prevSample = 0;
  currSample = 0;
  upsampleHalf = false;
}

static inline bool readNextAdpcmByte(uint8_t &outByte) {
  if (!useFlashFile) {
    if (embeddedByteOffset >= activePayloadSize) {
      resetDecoderState();
      if (activePayloadSize == 0) return false;
    }
    outByte = default_siren_adpcm[SECA_HEADER_BYTES + embeddedByteOffset];
    embeddedByteOffset++;
    return true;
  }

  uint32_t r = ringReadIdx;
  uint32_t w = ringWriteIdx;
  if (r == w) {
    return false; // momentary underrun; repeat sample rather than stalling callback
  }
  outByte = adpcmRing[r];
  ringReadIdx = (r + 1) % ADPCM_RING_SIZE;
  return true;
}

// Streams active SECA IMA-ADPCM (22.05kHz mono) linearly upsampled 2x to 44.1kHz stereo
int32_t get_audio_data(Frame *data, int32_t frameCount) {
  if (!isAlarmTriggered && !isTestPlaying) {
    memset(data, 0, frameCount * sizeof(Frame));
    return frameCount;
  }

  if (needDecoderReset) {
    resetDecoderState();
    needDecoderReset = false;
  }

  for (int i = 0; i < frameCount; i++) {
    int16_t outVal;
    if (!upsampleHalf) {
      // Midpoint interpolation between previous and current 22.05kHz sample
      outVal = (int16_t)(((int32_t)prevSample + (int32_t)currSample) >> 1);
      upsampleHalf = true;
    } else {
      prevSample = currSample;
      uint8_t nibble;
      if (haveHighNibble) {
        nibble = pendingHighNibble;
        haveHighNibble = false;
      } else {
        uint8_t packed = 0;
        if (readNextAdpcmByte(packed)) {
          nibble = packed & 0x0F;
          pendingHighNibble = (packed >> 4) & 0x0F;
          haveHighNibble = true;
        } else {
          nibble = 0;
        }
      }
      currSample = decodeImaNibble(nibble);
      decodedSampleCount++;
      if (decodedSampleCount >= activeTotalSamples) {
        resetDecoderState();
      }
      outVal = currSample;
      upsampleHalf = false;
    }
    data[i].channel1 = outVal;
    data[i].channel2 = outVal;
  }
  return frameCount;
}

void sendStatus() {
  Serial2.printf("ST:BT=%d,ID=%s,CRC=%s\n", btConnected ? 1 : 0, activeSoundId.c_str(), activeSoundCrc.c_str());
}

void connection_state_changed(esp_a2d_connection_state_t state, void *ptr) {
  if (state == ESP_A2D_CONNECTION_STATE_CONNECTED) {
    btConnected = true;
    newlyConnected = true;
  } else if (state == ESP_A2D_CONNECTION_STATE_DISCONNECTED) {
    btConnected = false;
    newlyDisconnected = true;
  }
}

static void openPlaybackFileFromStart() {
  if (playbackFile) playbackFile.close();
  if (!useFlashFile) return;
  playbackFile = LittleFS.open(ALARM_FILE_PATH, FILE_READ);
  if (playbackFile) {
    playbackFile.seek(SECA_HEADER_BYTES);
    fileReadOffset = 0;
  }
}

static void refillAdpcmRing() {
  if (!useFlashFile || (!isAlarmTriggered && !isTestPlaying)) return;
  if (!playbackFile) openPlaybackFileFromStart();
  if (!playbackFile) return;

  uint8_t chunk[256];
  while (true) {
    uint32_t w = ringWriteIdx;
    uint32_t r = ringReadIdx;
    uint32_t used = (w >= r) ? (w - r) : (ADPCM_RING_SIZE - r + w);
    uint32_t freeSpace = (ADPCM_RING_SIZE - 1) - used;
    if (freeSpace < 128) break;

    size_t toRead = freeSpace > sizeof(chunk) ? sizeof(chunk) : freeSpace;
    uint32_t remaining = (activePayloadSize > fileReadOffset) ? (activePayloadSize - fileReadOffset) : 0;
    if (remaining == 0) {
      playbackFile.seek(SECA_HEADER_BYTES);
      fileReadOffset = 0;
      remaining = activePayloadSize;
    }
    if (toRead > remaining) toRead = remaining;
    size_t n = playbackFile.read(chunk, toRead);
    if (n == 0) break;
    fileReadOffset += n;
    for (size_t i = 0; i < n; i++) {
      adpcmRing[w] = chunk[i];
      w = (w + 1) % ADPCM_RING_SIZE;
    }
    ringWriteIdx = w;
  }
}

static void preparePlaybackStart() {
  ringReadIdx = 0;
  ringWriteIdx = 0;
  if (useFlashFile) {
    openPlaybackFileFromStart();
    refillAdpcmRing();
  }
  needDecoderReset = true;
}

static void loadActiveSoundMetadata() {
  SecaHeader hdr;
  uint32_t fileSize = 0;
  if (LittleFS.exists(ALARM_FILE_PATH) && validateSecaFile(ALARM_FILE_PATH, hdr, fileSize)) {
    preferences.begin("audio_prefs", true);
    activeSoundId = preferences.getString("snd_id", "custom");
    preferences.end();
    activeSoundCrc = crc32ToHex(hdr.payloadCrc32);
    activeTotalSamples = hdr.totalSamples;
    activePayloadSize = fileSize - SECA_HEADER_BYTES;
    useFlashFile = true;
    Serial.printf("Loaded LittleFS alarm: id=%s crc=%s size=%u samples=%u\n",
                  activeSoundId.c_str(), activeSoundCrc.c_str(), fileSize, activeTotalSamples);
    return;
  }

  // Fallback to embedded remastered V1 siren (98.9% peak)
  if (parseSecaHeaderBytes(default_siren_adpcm, default_siren_adpcm_len, hdr)) {
    activeSoundId = DEFAULT_SIREN_ID;
    activeSoundCrc = DEFAULT_SIREN_CRC;
    activeTotalSamples = hdr.totalSamples;
    activePayloadSize = default_siren_adpcm_len - SECA_HEADER_BYTES;
    useFlashFile = false;
    Serial.printf("Using embedded default alarm: id=%s crc=%s size=%u\n",
                  activeSoundId.c_str(), activeSoundCrc.c_str(), (unsigned int)default_siren_adpcm_len);
  }
}

// --- Upload State Machine (U: / D: / E) ---
static bool isUploading = false;
static File uploadFile;
static String uploadId = "";
static String uploadExpectedCrc = "";
static uint32_t uploadExpectedSize = 0;
static uint32_t uploadBytesWritten = 0;

static void abortUpload() {
  if (uploadFile) uploadFile.close();
  isUploading = false;
  if (LittleFS.exists(ALARM_TMP_PATH)) LittleFS.remove(ALARM_TMP_PATH);
}

static void startAlarmNow() {
  if (isUploading) abortUpload();
  isTestPlaying = false;
  preparePlaybackStart();
  isAlarmTriggered = true;
  LED_RGB.setPixelColor(0, LED_RGB.Color(255, 0, 0));
  LED_RGB.show();
}

static void stopAlarmNow() {
  isAlarmTriggered = false;
  isTestPlaying = false;
  if (playbackFile) playbackFile.close();
  LED_RGB.clear();
  LED_RGB.show();
}

void setup() {
  Serial.begin(115200);
  Serial2.setRxBufferSize(2048);
  Serial2.begin(MOUTH_UART_BAUD, SERIAL_8N1, RX2_PIN, TX2_PIN);
  pinMode(BUTTON_PIN, INPUT_PULLUP);

  initCrc32Table();
  if (!LittleFS.begin(true)) {
    Serial.println("LittleFS mount failed! Using embedded siren fallback.");
  }

  preferences.begin("audio_prefs", false);
  targetSpeaker = preferences.getString("speaker", "");
  preferences.end();

  loadActiveSoundMetadata();

  LED_RGB.begin();
  LED_RGB.clear();
  LED_RGB.show();

  Serial.println("\n--- MOUTH ESP32 V2 BOOTING ---");
  Serial.println("Saved Speaker Name: [" + targetSpeaker + "]");

  a2dp_source.set_on_connection_state_changed(connection_state_changed);
  // TRUE maximum volume on ESP32-A2DP's 0..127 scale (V1 used 100!)
  a2dp_source.set_volume(127);

  sendStatus();
}

void loop() {
  // Handle BT connection edge
  if (newlyConnected) {
    newlyConnected = false;
    Serial.println(">>> BLUETOOTH CONNECTED (VOL 127/127 MAX) <<<");
    a2dp_source.set_volume(127);
    LED_RGB.setPixelColor(0, LED_RGB.Color(0, 255, 0));
    LED_RGB.show();
    isLedGreen = true;
    ledTurnOffTime = millis() + 1000;
    if (isTestPlaying && testStartTime == 0) {
      testStartTime = millis();
      preparePlaybackStart();
    }
    sendStatus();
  }

  if (newlyDisconnected) {
    newlyDisconnected = false;
    Serial.println(">>> BLUETOOTH DISCONNECTED <<<");
    sendStatus();
  }

  if (isLedGreen && millis() > ledTurnOffTime) {
    isLedGreen = false;
    if (!isAlarmTriggered && !isTestPlaying) {
      LED_RGB.clear();
      LED_RGB.show();
    }
  }

  // Keep LittleFS -> ring buffer topped up smoothly while playing
  if (useFlashFile && (isAlarmTriggered || isTestPlaying)) {
    refillAdpcmRing();
  }

  // 4-second full-volume speaker test auto-stop
  if (isTestPlaying && testStartTime > 0 && (millis() - testStartTime > 4000)) {
    Serial.println("Speaker test finished.");
    stopAlarmNow();
    testStartTime = 0;
    if (testNeedsRebootAfter && !isArmed) {
      testNeedsRebootAfter = false;
      delay(300);
      ESP.restart();
    }
  }

  // Manual BOOT button trigger
  if (digitalRead(BUTTON_PIN) == LOW) {
    if (millis() - lastButtonPress > 500) {
      lastButtonPress = millis();
      Serial.println("BOOT Button Pressed! Sending Trigger to Brain...");
      Serial2.println("T");
    }
  }

  // Handle UART commands from Brain
  while (Serial2.available()) {
    String command = Serial2.readStringUntil('\n');
    command.trim();
    if (command.length() == 0) continue;

    if (command == "A") {
      Serial.println("BRAIN SAID ALARM (MAX LOUDNESS)!");
      if (!isBtStarted && targetSpeaker != "") {
        a2dp_source.start(targetSpeaker.c_str(), get_audio_data);
        isBtStarted = true;
      }
      startAlarmNow();
    } else if (command == "S") {
      Serial.println("BRAIN SAID STOP.");
      stopAlarmNow();
    } else if (command == "P") {
      Serial.println("BRAIN REQUESTED 4s FULL-VOLUME SPEAKER TEST.");
      if (targetSpeaker != "") {
        if (!isBtStarted) {
          a2dp_source.start(targetSpeaker.c_str(), get_audio_data);
          isBtStarted = true;
          testNeedsRebootAfter = !isArmed;
          testStartTime = 0; // start counting once BT connects
        } else {
          testNeedsRebootAfter = false;
          testStartTime = btConnected ? millis() : 0;
        }
        preparePlaybackStart();
        isTestPlaying = true;
        LED_RGB.setPixelColor(0, LED_RGB.Color(0, 120, 255));
        LED_RGB.show();
      }
    } else if (command == "Q") {
      sendStatus();
    } else if (command.startsWith("H:")) {
      lastHeartbeatTime = millis();
      String state = command.substring(2);
      if (state == "ARMED") {
        if (!isBtStarted && targetSpeaker != "") {
          Serial.println("Brain ARMED! Starting Bluetooth A2DP (vol 127/127)...");
          a2dp_source.start(targetSpeaker.c_str(), get_audio_data);
          a2dp_source.set_volume(127);
          isBtStarted = true;
        }
        isArmed = true;
      } else if (state == "DISARMED") {
        if (isBtStarted && !isTestPlaying && !isAlarmTriggered && !isUploading) {
          Serial.println("Brain DISARMED! Rebooting to disable BT and return speaker to normal...");
          delay(500);
          ESP.restart();
        }
        isArmed = false;
      }
      sendStatus();
    } else if (command.startsWith("N:")) {
      String newSpeaker = command.substring(2);
      newSpeaker.trim();
      if (newSpeaker == targetSpeaker) {
        sendStatus();
        continue;
      }
      Serial.println("New Speaker Received: [" + newSpeaker + "]");
      preferences.begin("audio_prefs", false);
      preferences.putString("speaker", newSpeaker);
      preferences.end();
      delay(500);
      ESP.restart();
    } else if (command.startsWith("U:")) {
      // U:<soundId>:<sizeBytes>:<crc32Hex>
      if (isAlarmTriggered || isTestPlaying) {
        Serial2.println("ERR:busy");
        continue;
      }
      lastHeartbeatTime = millis();
      int firstColon = command.indexOf(':', 2);
      int secondColon = (firstColon > 0) ? command.indexOf(':', firstColon + 1) : -1;
      if (firstColon < 0 || secondColon < 0) {
        Serial2.println("ERR:bad_hdr");
        continue;
      }
      abortUpload();
      uploadId = command.substring(2, firstColon);
      uploadExpectedSize = (uint32_t)command.substring(firstColon + 1, secondColon).toInt();
      uploadExpectedCrc = command.substring(secondColon + 1);
      uploadExpectedCrc.toLowerCase();
      uploadBytesWritten = 0;

      if (uploadExpectedSize < SECA_HEADER_BYTES || uploadExpectedSize > 450000) {
        Serial2.println("ERR:bad_size");
        continue;
      }

      uploadFile = LittleFS.open(ALARM_TMP_PATH, FILE_WRITE);
      if (!uploadFile) {
        Serial2.println("ERR:fs_open");
        continue;
      }
      isUploading = true;
      Serial2.println("OK_U");
    } else if (command.startsWith("D:")) {
      if (!isUploading || !uploadFile) {
        Serial2.println("ERR:no_upload");
        continue;
      }
      lastHeartbeatTime = millis();
      String b64 = command.substring(2);
      uint8_t decoded[512];
      size_t outLen = 0;
      int rc = mbedtls_base64_decode(
          decoded, sizeof(decoded), &outLen,
          (const unsigned char *)b64.c_str(), b64.length());
      if (rc != 0 || outLen == 0) {
        abortUpload();
        Serial2.println("ERR:b64");
        continue;
      }
      if (uploadFile.write(decoded, outLen) != outLen) {
        abortUpload();
        Serial2.println("ERR:fs_write");
        continue;
      }
      uploadBytesWritten += outLen;
      Serial2.println("K");
    } else if (command == "E") {
      if (!isUploading || !uploadFile) {
        Serial2.println("ERR:no_upload");
        continue;
      }
      uploadFile.close();
      isUploading = false;

      SecaHeader hdr;
      uint32_t actualSize = 0;
      if (uploadBytesWritten != uploadExpectedSize || !validateSecaFile(ALARM_TMP_PATH, hdr, actualSize)) {
        LittleFS.remove(ALARM_TMP_PATH);
        Serial2.println("ERR:crc");
        continue;
      }
      String actualCrc = crc32ToHex(hdr.payloadCrc32);
      if (uploadExpectedCrc.length() > 0 && actualCrc != uploadExpectedCrc) {
        LittleFS.remove(ALARM_TMP_PATH);
        Serial2.println("ERR:crc_mismatch");
        continue;
      }

      if (playbackFile) playbackFile.close();
      if (LittleFS.exists(ALARM_FILE_PATH)) LittleFS.remove(ALARM_FILE_PATH);
      if (!LittleFS.rename(ALARM_TMP_PATH, ALARM_FILE_PATH)) {
        LittleFS.remove(ALARM_TMP_PATH);
        Serial2.println("ERR:rename");
        continue;
      }

      preferences.begin("audio_prefs", false);
      preferences.putString("snd_id", uploadId);
      preferences.putString("snd_crc", actualCrc);
      preferences.end();

      loadActiveSoundMetadata();
      Serial2.println("DONE:" + activeSoundId + ":" + activeSoundCrc);
      sendStatus();
    }
  }

  // Heartbeat timeout check (Brain disconnected/unplugged)
  if (isBtStarted && !isTestPlaying && !isUploading && (millis() - lastHeartbeatTime > 5000)) {
    Serial.println("Lost heartbeat from Brain! Rebooting to disable Bluetooth...");
    delay(500);
    ESP.restart();
  }

  delay(isUploading ? 1 : 5);
}
