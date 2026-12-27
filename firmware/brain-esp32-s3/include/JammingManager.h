#pragma once
#include <Arduino.h>

void setupJamming();
void loopJammingDetection();
void handleRadarUdp();
void setJammingPromiscuousPaused(bool paused);
String getRfAnalyticsJson();
String runRfChannelScanJson();
