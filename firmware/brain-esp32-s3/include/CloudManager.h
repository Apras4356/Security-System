#pragma once
#include <Arduino.h>

void setupCloud();
void pollMouthSerial();
void mouthSerialSendLine(const String &line);
void syncCloudTick();
void requestCloudSyncNow();
bool pushMemoryToMouth(const String &soundId, const String &crcHex, const uint8_t *data, size_t len);
bool pushLittleFsFileToMouth(const String &soundId, const String &crcHex, const char *path);
void notifyLocalSoundSelected(const String &soundId, const String &crcHex);
