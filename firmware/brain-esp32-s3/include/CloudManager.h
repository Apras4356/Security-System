#pragma once
#include <Arduino.h>

void setupCloud();
void pollMouthSerial();
void mouthSerialSendLine(const String &line);
void syncCloudTick();
void requestCloudSyncNow();
