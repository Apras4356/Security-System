#pragma once
#include <Arduino.h>
#include <WebServer.h>

void setupLocalSounds();
String localSoundsListJson();
bool localSoundServeAudio(WebServer &srv, const String &id);
bool localSoundQueueSelect(const String &id);
bool localSoundDelete(const String &id);
bool localSoundBeginUpload(const String &rawName);
bool localSoundWriteUploadChunk(const uint8_t *buf, size_t len);
String localSoundFinalizeUpload(bool &outOk);
void localSoundAbortUpload();
void processPendingLocalSoundSync();
