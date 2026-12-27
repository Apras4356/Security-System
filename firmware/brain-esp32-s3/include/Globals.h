#pragma once
#include <Arduino.h>
#include <Preferences.h>
#include <WebServer.h>
#include <LittleFS.h>
#include <Update.h>
#include <freertos/semphr.h>

#include "Config.h"

extern bool devModeActive;
extern volatile bool isAlarmActive;
extern volatile bool systemArmed;
extern volatile bool isEnrollMode;
extern volatile int pendingArmTimer;
extern String pendingUID;
extern bool isGreek;
extern int armingDelaySeconds;
extern String sinricAppKey;
extern String sinricAppSecret;
extern String sinricDeviceId;
extern String webAdminUser;
extern String webAdminPass;
extern uint8_t pairedOutsideMac[6];
extern bool hasPairedOutsideMac;
extern uint32_t lastRemoteCounter;
extern uint8_t router_mac[6];

extern volatile bool pendingAlarmNotification;
extern char alarmReason[128];
extern bool laserEnabled;
extern bool smokeEnabled;
extern bool wifiDetectionEnabled;
extern bool jammingDetectionEnabled;

// --- V2 Jamming & Radar Presence Telemetry ---
extern volatile bool jammingDetected;
extern char jammingReason[128];
extern volatile uint32_t deauthCount;
extern volatile bool radarOnline;
extern volatile unsigned long lastRadarPacketMs;
extern volatile uint16_t radarPacketsPerSec;
extern volatile float gaitDisturbanceScore;
extern int activeAPCount;
extern volatile int lastGasValue;
extern volatile bool lastLaserState;

// --- V2 Remote Cloud Portal & Mouth Sync ---
extern String cloudPortalUrl;
extern String cloudDeviceKey;
extern volatile bool cloudLastSyncOk;
extern volatile unsigned long lastCloudSyncSuccessMs;
extern volatile bool mouthBtConnected;
extern String mouthSyncedSoundId;
extern String mouthSyncedSoundCrc;
extern String mouthSyncStatus;
extern SemaphoreHandle_t mouthSerialMutex;

extern String autoArmTime;
extern String autoDisarmTime;
extern bool autoScheduleEnabled;
extern bool autoArmAllDay;
extern uint8_t activeWeekdays;
extern String specificArmDates;
extern int lastAutoArmDay;
extern int lastAutoDisarmDay;

extern WebServer server;
extern Preferences preferences;

struct AccessZone {
  String name;
  int ssPin;
  int relayPin;
  bool isActive;
};

struct RFIDCard {
  String uid;
  String name;
  bool isActive;
  uint32_t allowedZones;
};

typedef struct {
  uint8_t mac[6];
  float lastScore;
  bool active;
  float static_background[CSI_CHANNELS];
} SensingAP;

extern SensingAP sensingTable[MAX_SENSING_APS];

extern RFIDCard enrolledCards[MAX_CARDS];
extern String rfidLogs[MAX_LOGS];

extern int cardCount;
extern int logIndex;

void resetSystemState();
void disarmSystem();
void stopAlarmOnly();
void triggerSeinagermos(String reason);
void saveCards();
void loadCards();
void saveSensorPrefs();
