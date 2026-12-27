#pragma once

#include <Arduino.h>
#include <IRsend.h>
#include <Preferences.h>
#include <WebServer.h>
#include <WiFi.h>

#include "Globals.h"
#include "IRManager.h"
#include "JammingManager.h"
#include "LocalAnalyticsPages.h"
#include "RFIDManager.h"
#include "SecurityManager.h"
#include "TelegramManager.h"

extern bool devModeActive;
extern WebServer server;
extern Preferences preferences;
extern volatile bool isEnrollMode;
extern bool isGreek;
extern void saveCards();
extern volatile float remoteBatteryVoltage;
extern int getBatteryPercentage(float voltage);
extern volatile bool isAlarmActive;
// --- MISSING EXTERN DECLARATIONS ADDED HERE ---
extern int zoneCount;
extern AccessZone systemZones[MAX_ZONES];
extern void initZoneReader(int index);
extern int webSoundSensitivity;
extern String telegramToken;
extern String telegramChatID;
extern String callMeBotUser;
extern String targetSpeaker;
extern String activeLearningButton;
extern void sendIRCommand(String btn);
// ----------------------------------------------

inline String T(String en, String el) { return isGreek ? el : en; }

extern String webAdminUser;
extern String webAdminPass;

inline bool isWebAuthorized() {
  String u = (webAdminUser.length() > 0) ? webAdminUser : "admin";
  String p = (webAdminPass.length() > 0) ? webAdminPass : "admin";
  return server.authenticate(u.c_str(), p.c_str());
}

inline bool requireAuth() {
  if (!isWebAuthorized()) {
    server.requestAuthentication(BASIC_AUTH, "Security System", "Access Denied: Authentication Required");
    return false;
  }
  return true;
}

inline String getStyles() {
  String s = "<style>";
  s += ":root{--bg:#f7f6f2;--surface:#fff;--sub:#f0eee8;--bd:#e4e0d8;--bds:#d4cfc5;--ink:#161614;--muted:#5f5d57;--green:#15803d;--green-bg:#f0fdf4;--green-bd:#bbf7d0;--amber:#b45309;--amber-bg:#fffbeb;--amber-bd:#fde68a;--red:#b91c1c;--red-bg:#fef2f2;--red-bd:#fecaca;--ink-bg:#161614;--ink-fg:#fff;--sw-off:#dedad1;}";
  s += ":root[data-theme='dark']{color-scheme:dark;--bg:#111110;--surface:#181816;--sub:#22221f;--bd:#2a2a26;--bds:#3a3a35;--ink:#f2f0ea;--muted:#a19e95;--green:#22c55e;--green-bg:rgba(34,197,94,.12);--green-bd:rgba(34,197,94,.28);--amber:#f59e0b;--amber-bg:rgba(245,158,11,.12);--amber-bd:rgba(245,158,11,.28);--red:#ef4444;--red-bg:rgba(239,68,68,.12);--red-bd:rgba(239,68,68,.3);--ink-bg:#f2f0ea;--ink-fg:#111110;--sw-off:#353530;}";
  s += "*{box-sizing:border-box}body{margin:0;padding:14px;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:var(--bg);color:var(--ink);text-align:center;}";
  s += ".wrap{max-width:980px;margin:0 auto;text-align:left;display:flex;flex-direction:column;gap:14px;}";
  s += ".hdr{display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:10px;padding-bottom:12px;border-bottom:1px solid var(--bd);}";
  s += ".brand strong{font-size:1.1rem;display:block}.sub{font-size:12px;color:var(--muted)}.hdr-actions{display:flex;gap:8px;align-items:center;flex-wrap:wrap;}";
  s += ".nav-bar{display:flex;gap:6px;flex-wrap:wrap;padding:6px 0;border-bottom:1px solid var(--bd);}";
  s += ".btn{display:inline-flex;align-items:center;justify-content:center;gap:5px;padding:9px 15px;font-size:14px;font-weight:600;border-radius:6px;border:1px solid var(--bds);background:var(--surface);color:var(--ink);text-decoration:none;cursor:pointer;margin:3px;}";
  s += ".btn:hover{background:var(--sub)}.btn-sm{padding:6px 10px;font-size:12px;margin:0;}";
  s += ".btn-ink{background:var(--ink-bg);border-color:var(--ink-bg);color:var(--ink-fg)}.btn-ink:hover{opacity:.88}";
  s += ".btn-green{background:var(--green);border-color:var(--green);color:#fff}.btn-red{background:var(--red);border-color:var(--red);color:#fff}";
  s += ".btn-blue{background:#1d4ed8;border-color:#1d4ed8;color:#fff}.btn-orange{background:#b45309;border-color:#b45309;color:#fff}.btn-gray{background:var(--sub);color:var(--ink)}";
  s += ".icon-btn{padding:6px 10px;border:1px solid var(--bds);border-radius:6px;background:var(--surface);color:var(--ink);cursor:pointer;font-size:14px;}";
  s += ".panel{background:var(--surface);border:1px solid var(--bd);border-radius:8px;overflow:hidden;text-align:left;}";
  s += ".panel-hdr{padding:11px 14px;border-bottom:1px solid var(--bd);display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;}.panel-hdr h3{margin:0;font-size:14px;}";
  s += ".panel-pad{padding:12px 14px;}";
  s += ".banner{border-radius:8px;border:1px solid var(--bd);padding:16px;display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:12px;}";
  s += ".status-armed{background:var(--green-bg);border-color:var(--green-bd)}.status-disarmed{background:var(--amber-bg);border-color:var(--amber-bd)}.status-alarm{background:var(--red-bg);border-color:var(--red-bd)}.status-offline{background:var(--sub);border-color:var(--bds)}";
  s += ".eyebrow{font-size:11px;font-weight:700;letter-spacing:.08em;text-transform:uppercase;color:var(--muted)}.st-title{margin:4px 0 0;font-size:24px;font-weight:800}.st-desc{margin:4px 0 0;font-size:13px;color:var(--muted)}";
  s += ".kpi-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(135px,1fr));gap:10px;}";
  s += ".kpi{background:var(--surface);border:1px solid var(--bd);border-radius:8px;padding:10px 12px;}.kpi-l{font-size:11px;color:var(--muted);text-transform:uppercase;letter-spacing:.04em}.kpi-v{font-size:16px;font-weight:700;margin-top:3px;font-variant-numeric:tabular-nums;}";
  s += ".grid-2{display:grid;grid-template-columns:repeat(auto-fit,minmax(290px,1fr));gap:12px;}";
  s += ".list-row{display:flex;justify-content:space-between;align-items:center;gap:10px;padding:10px 14px;border-bottom:1px solid var(--bd);flex-wrap:wrap;}.list-row:last-child{border-bottom:none}.list-row-act{background:var(--green-bg)}";
  s += ".kv-line{display:flex;justify-content:space-between;gap:10px;padding:6px 0;border-bottom:1px solid var(--bd);font-size:13px;}.kv-line:last-child{border-bottom:none}";
  s += ".sw{width:40px;height:22px;border-radius:999px;background:var(--sw-off);border:none;position:relative;cursor:pointer;padding:0;flex-shrink:0}.sw::after{content:'';position:absolute;top:3px;left:3px;width:16px;height:16px;border-radius:50%;background:#fff;transition:.14s}.sw.on{background:var(--green)}.sw.on::after{transform:translateX(18px)}";
  s += ".tag{display:inline-block;padding:2px 7px;border-radius:999px;font-size:11px;font-weight:600;border:1px solid var(--bd);background:var(--sub);color:var(--muted)}.tag-green{background:var(--green-bg);border-color:var(--green-bd);color:var(--green)}.tag-red{background:var(--red-bg);border-color:var(--red-bd);color:var(--red)}";
  s += ".alert{padding:9px 12px;border-radius:6px;border:1px solid var(--green-bd);background:var(--green-bg);color:var(--ink);font-size:13px;}";
  s += ".chart-canvas{width:100%;height:auto;border:1px solid var(--bd);border-radius:6px;display:block;background:var(--bg);}";
  s += ".tbl-wrap{overflow-x:auto}.tbl,table{width:100%;border-collapse:collapse;font-size:13px;background:var(--surface);margin:10px auto;}th,td{padding:9px 8px;border:1px solid var(--bd);text-align:left;}th{background:var(--sub);font-size:11px;text-transform:uppercase;color:var(--muted);}";
  s += "input[type='text'],input[type='password'],input[type='number'],input[type='time'],.input{width:100%;max-width:320px;padding:9px 10px;border-radius:6px;border:1px solid var(--bds);background:var(--surface);color:var(--ink);font-size:14px;}";
  s += "input[type='range']{accent-color:var(--ink);}";
  s += ".remote-box{background:var(--surface);border:1px solid var(--bd);border-radius:8px;padding:14px;text-align:center;}";
  s += ".btn-ir{width:46%;margin:4px;padding:10px 6px;font-size:13px;border-radius:6px;font-weight:600;cursor:pointer;border:1px solid var(--bds);color:#fff;}";
  s += "#learnOverlay{display:none;position:fixed;inset:0;background:rgba(0,0,0,.82);z-index:1000;color:#fbbf24;padding-top:35vh;font-size:22px;font-weight:700;text-align:center;}";
  s += ".mono{font-family:ui-monospace,SFMono-Regular,Menlo,monospace}.muted{color:var(--muted)}";
  s += "</style>";
  return s;
}

inline void handleSetLang() {
  if (!requireAuth()) return;
  isGreek = !isGreek;
  server.sendHeader("Location", "/");
  server.send(302, "text/plain", "");
}

inline void handleRoot() {
  if (!requireAuth()) return;
  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", "");

  server.sendContent(
      "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
      "<meta name='viewport' content='width=device-width,initial-scale=1'>"
      "<title>Security System V2 — Local Control</title>"
      "<script>try{if(localStorage.getItem('brain_local_theme')==='dark')document.documentElement.dataset.theme='dark';}catch(e){}</script>"
      + getStyles() + "</head><body><div class='wrap'>");

  server.sendContent(
      "<header class='hdr'><div class='brand'><strong>" +
      T("Security System V2 — Local", "Σύστημα Ασφαλείας V2 — Τοπικό") +
      "</strong><span class='sub'>" + WiFi.localIP().toString() + " · " +
      T("Full offline control & analytics", "Πλήρης offline έλεγχος & αναλυτικά") +
      "</span></div><div class='hdr-actions'>"
      "<button class='icon-btn' onclick='toggleTheme()' title='Theme'>◐</button>"
      "<a class='btn btn-sm' href='/setlang'>" + T("EL", "EN") + "</a></div></header>");

  server.sendContent(
      "<nav class='nav-bar'>"
      "<a class='btn btn-sm btn-ink' href='/'>" + T("Dashboard", "Πίνακας") + "</a>"
      "<a class='btn btn-sm' href='/radar'>" + T("3D CSI Radar", "3D Ραντάρ CSI") + "</a>"
      "<a class='btn btn-sm' href='/jamming'>" + T("RF & Jamming", "RF & Jamming") + "</a>"
      "<a class='btn btn-sm' href='/sounds'>" + T("Alarm Sounds", "Ήχοι Σειρήνας") + "</a>"
      "<a class='btn btn-sm' href='/logs'>" + T("Logs", "Ιστορικό") + "</a>"
      "<a class='btn btn-sm' href='/cards'>" + T("Cards", "Κάρτες") + "</a>"
      "<a class='btn btn-sm' href='/zones'>" + T("Zones", "Ζώνες") + "</a>"
      "<a class='btn btn-sm' href='/scanner'>" + T("QR", "QR") + "</a>"
      "<a class='btn btn-sm' href='/settings'>" + T("Setup", "Ρυθμίσεις") + "</a>"
      "<a class='btn btn-sm' href='/ota'>OTA</a>"
      "<a class='btn btn-sm' href='/help'>" + T("Help", "Βοήθεια") + "</a></nav>");

  server.sendContent(
      "<section class='banner status-disarmed' id='heroBanner'><div>"
      "<div class='eyebrow' id='heroEye'>LOCAL STATUS</div>"
      "<h2 class='st-title' id='heroTitle'>Loading...</h2>"
      "<p class='st-desc' id='heroDesc'>Connecting to Brain ESP32-S3 telemetry.</p></div>"
      "<div style='display:flex;gap:8px;flex-wrap:wrap;align-items:center'>"
      "<input type='number' id='armTimer' value='" + String(armingDelaySeconds) + "' min='1' max='120' style='width:68px;margin:0' title='Arm delay (s)'>"
      "<button class='btn btn-green' onclick='armSystem()'>" + T("Arm", "Όπλιση") + "</button>"
      "<button class='btn btn-ink' onclick='toggleAlarm(\"stop\")'>" + T("Disarm", "Αφόπλιση") + "</button>"
      "<button class='btn btn-red' onclick='toggleAlarm(\"start\")'>" + T("Panic", "Συναγερμός") + "</button>"
      "</div></section>");

  server.sendContent(
      "<div class='kpi-grid'>"
      "<div class='kpi'><div class='kpi-l'>Gate Battery</div><div class='kpi-v' id='kBatt'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Mouth BT / Sync</div><div class='kpi-v' id='kMouth'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Deauth / 3s</div><div class='kpi-v' id='kDeauth'>0</div></div>"
      "<div class='kpi'><div class='kpi-l'>Radar Node</div><div class='kpi-v' id='kRadar'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>MQ-2 Gas ADC</div><div class='kpi-v' id='kGas'>0</div></div>"
      "<div class='kpi'><div class='kpi-l'>Laser Beam</div><div class='kpi-v' id='kLaser'>OK</div></div>"
      "<div class='kpi'><div class='kpi-l'>Wi-Fi RSSI</div><div class='kpi-v' id='kRssi'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Cloud Portal</div><div class='kpi-v' id='kCloud'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Free Heap</div><div class='kpi-v' id='kHeap'>—</div></div>"
      "<div class='kpi'><div class='kpi-l'>Uptime</div><div class='kpi-v' id='kUp'>—</div></div>"
      "</div>");

  server.sendContent(
      "<div class='grid-2'>"
      "<section class='panel'><div class='panel-hdr'><h3>" + T("Sensor Toggles (Live)", "Διακόπτες Αισθητήρων") + "</h3>"
      "<span class='muted mono' id='kCsi'>CSI: 0.00</span></div>"
      "<div class='list-row'><span>" + T("Laser Tripwire", "Δέσμη Laser") + "</span><button id='sw_laser' class='sw' onclick='togS(\"laser\")'></button></div>"
      "<div class='list-row'><span>" + T("Smoke / Gas (MQ-2)", "Καπνός / Αέριο") + "</span><button id='sw_smoke' class='sw' onclick='togS(\"smoke\")'></button></div>"
      "<div class='list-row'><span>" + T("Wi-Fi CSI Radar", "Ραντάρ Wi-Fi CSI") + "</span><button id='sw_wifi' class='sw' onclick='togS(\"wifi\")'></button></div>"
      "<div class='list-row'><span>" + T("Wi-Fi Jamming Protection", "Προστασία Jamming") + "</span><button id='sw_jamming' class='sw' onclick='togS(\"jamming\")'></button></div>"
      "<div class='panel-pad' style='border-top:1px solid var(--bd)'>"
      "<div style='font-size:12px;font-weight:600;color:var(--muted)'>" + T("Mic Sensitivity", "Ευαισθησία Μικροφώνου") + "</div>"
      "<input type='range' min='10' max='250' value='" + String(webSoundSensitivity) + "' onchange='fetch(\"/set_sens?val=\"+this.value)' style='width:100%'>"
      "<div style='margin-top:8px'><a href='/toggle_dev' class='btn btn-sm " + String(devModeActive ? "btn-red" : "btn-gray") + "'>" +
      (devModeActive ? T("Disable Dev Mode", "Απενεργ. Dev Mode") : T("Enable Dev Mode", "Ενεργοπ. Dev Mode")) + "</a></div></div></section>");

  server.sendContent(
      "<section class='remote-box' id='remoteBox'><h3 style='margin:0 0 10px;font-size:14px'>" +
      T("Speaker Remote (IR)", "Τηλεχειριστήριο Ηχείου (IR)") + "</h3>"
      "<button class='btn-ir' style='background:#b91c1c' onclick='sendIR(\"power\")'>Power</button>"
      "<button class='btn-ir' style='background:#b45309' onclick='sendIR(\"mute\")'>Mute</button><br>"
      "<button class='btn-ir' style='background:#1d4ed8' onclick='sendIR(\"voldown\")'>Vol -</button>"
      "<button class='btn-ir' style='background:#1d4ed8' onclick='sendIR(\"volup\")'>Vol +</button><br>"
      "<button class='btn-ir' style='background:#6d28d9' onclick='sendIR(\"pcin\")'>PC In</button>"
      "<button class='btn-ir' style='background:#6d28d9' onclick='sendIR(\"btin\")'>BT In</button><br>"
      "<button class='btn-ir' style='background:#15803d;width:94%;margin-top:6px' onclick='sendIR(\"playpause\")'>Play / Pause</button>"
      "<div style='margin-top:10px;display:flex;gap:6px;justify-content:center;flex-wrap:wrap'>"
      "<button id='learnBtn' class='btn btn-sm btn-orange' onclick='toggleLearnMode()'>" + T("Learn IR", "Εκμάθηση IR") + "</button>"
      "<button class='btn btn-sm btn-ink' onclick='fetch(\"/api/local_sounds/test\",{method:\"POST\"})'>" + T("Test Siren (4s)", "Δοκιμή Σειρήνας") + "</button>"
      "</div></section></div>");

  server.sendContent(
      "<div id='learnOverlay'>Point IR remote at Brain ESP32-S3 and press button...</div>"
      "<script>"
      "let isLearningMode=false;"
      "function toggleTheme(){const n=document.documentElement.dataset.theme==='dark'?'light':'dark';document.documentElement.dataset.theme=n;localStorage.setItem('brain_local_theme',n);}"
      "function armSystem(){const t=document.getElementById('armTimer').value||10;fetch('/arm_mesh?t='+t).then(()=>setTimeout(refreshStatus,400));}"
      "function toggleAlarm(a){fetch(a==='start'?'/alarm':'/stop').then(()=>setTimeout(refreshStatus,250));}"
      "function togS(k){fetch('/api/toggle_sensor?key='+k,{method:'POST'}).then(()=>refreshStatus());}"
      "function refreshStatus(){fetch('/status_data').then(r=>r.json()).then(d=>{"
      "  const b=document.getElementById('heroBanner');"
      "  b.className='banner '+(d.alarmActive||d.jammingDetected?'status-alarm':d.armed?'status-armed':'status-disarmed');"
      "  document.getElementById('heroTitle').textContent=d.alarmActive?'ALARM TRIGGERED':d.jammingDetected?'WI-FI JAMMING':d.armed?'ARMED':'DISARMED';"
      "  document.getElementById('heroDesc').textContent=d.alarmActive?(d.alarmReason||'Alarm active'):d.jammingDetected?(d.jammingReason||'RF anomaly'):('Siren sound: '+(d.mouthSyncedSoundId||'—')+' · Mic loud: '+(d.siren?'YES':'NO'));"
      "  document.getElementById('kBatt').textContent=d.voltage>0?(d.battPct+'% ('+d.voltage.toFixed(2)+'V)'):'Waiting';"
      "  document.getElementById('kMouth').textContent=(d.mouthBtConnected?'BT ON':'BT Standby')+' · '+d.mouthSyncStatus;"
      "  document.getElementById('kDeauth').textContent=d.deauthCount;"
      "  document.getElementById('kRadar').textContent=d.radarOnline?(d.radarHz+' Hz'):'Offline';"
      "  document.getElementById('kGas').textContent=d.gasValue;"
      "  document.getElementById('kLaser').textContent=d.laserTripped?'TRIPPED':'Clear';"
      "  document.getElementById('kRssi').textContent=(d.rssi?d.rssi+' dBm':'—')+' C'+d.channel;"
      "  document.getElementById('kCloud').textContent=d.cloudConfigured?(d.cloudConnected?'OK ('+d.cloudLastAgoSec+'s)':'Retry'):'Local only';"
      "  document.getElementById('kHeap').textContent=Math.round(d.freeHeap/1024)+' KB';"
      "  document.getElementById('kUp').textContent=Math.floor(d.uptimeSec/3600)+'h '+Math.floor((d.uptimeSec%3600)/60)+'m';"
      "  document.getElementById('kCsi').textContent='CSI: '+d.csiScore.toFixed(2)+' / '+d.csiThreshold.toFixed(2);"
      "  if(d.sensors){['laser','smoke','wifi','jamming'].forEach(k=>{const el=document.getElementById('sw_'+k);if(el)el.className='sw'+(d.sensors[k]?' on':'');});}"
      "}).catch(()=>{});}"
      "function toggleLearnMode(){isLearningMode=!isLearningMode;learnBtn.textContent=isLearningMode?'Cancel Learn':'Learn IR';remoteBox.style.borderColor=isLearningMode?'#f59e0b':'var(--bd)';}"
      "function sendIR(c){if(isLearningMode){fetch('/api/learn?btn='+c).then(()=>{learnOverlay.style.display='block';const iv=setInterval(()=>fetch('/api/learn_status').then(r=>r.text()).then(t=>{if(t==='DONE'){clearInterval(iv);learnOverlay.style.display='none';toggleLearnMode();alert('IR code saved!');}}),1000);});}else{fetch('/api/ir?cmd='+c);}}"
      "refreshStatus();setInterval(refreshStatus,2500);"
      "</script></div></body></html>");
}

inline void handleResetWiFi() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles();
  html += "</head><body>";
  html +=
      "<h1 style='color:#e74c3c;'>" +
      T("WiFi Erased! Rebooting...", "Το WiFi διαγράφηκε! Επανεκκίνηση...") +
      "</h1>";
  html += "<h2>" +
          T("Look for 'SecuritySystem-Setup' on your phone.",
            "Ψάξτε το δίκτυο 'SecuritySystem-Setup' στο κινητό σας.") +
          "</h2>";
  html += "</body></html>";

  server.send(200, "text/html", html);
  delay(2000);
  WiFi.disconnect(true, true);
  delay(1000);
  ESP.restart();
}

inline void handleResetRemote() {
  if (!requireAuth()) return;
  preferences.begin("sys_prefs", false);
  preferences.remove("out_mac");
  preferences.remove("rem_counter");
  preferences.end();
  hasPairedOutsideMac = false;
  memset(pairedOutsideMac, 0, 6);
  lastRemoteCounter = 0;
  server.sendHeader("Location", "/settings");
  server.send(303);
}

inline void handleSettings() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles();
  html += "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/flatpickr/dist/flatpickr.min.css'>";
  html += "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/flatpickr/dist/themes/dark.css'>";
  html += "<script src='https://cdn.jsdelivr.net/npm/flatpickr'></script>";
  html += "</head><body>";
  html += "<h1>" + T("System Configuration", "Ρυθμίσεις Συστήματος") + "</h1>";
  html += "<div style='background:#333; padding:20px; max-width: 400px; "
          "margin: 0 auto; border-radius: 8px;'>";
  String currentSSID = WiFi.SSID();
  if (currentSSID == "")
    currentSSID = T("Unknown", "Άγνωστο");
  html += "<h3 style='color:#2ecc71; margin-bottom: 5px;'>" +
          T("📡 Connected to: ", "📡 Συνδεδεμένο στο: ") + currentSSID +
          "</h3>";
  html += "<div style='background:#333; padding:20px; max-width: 400px; "
          "margin: 20px auto 0 auto; border-radius: 8px;'>";
  html += "<form action='/savesettings' method='POST'>";

  html += "<h3 style='color:#3498db;'>" + T("Web Administrator Access", "Ασφάλεια Διαχειριστή") + "</h3>";
  if (webAdminPass == "admin") {
    html += "<div style='background:#c0392b; color:#fff; padding:8px 12px; border-radius:6px; margin-bottom:12px; font-weight:bold; font-size:14px;'>" +
            T("⚠️ Default password 'admin' is active! Please set a custom password below.",
              "⚠️ Ο προεπιλεγμένος κωδικός 'admin' είναι ενεργός! Ορίστε νέο κωδικό παρακάτω.") + "</div>";
  }
  html += "<strong>" + T("Admin Username", "Όνομα Χρήστη Διαχειριστή") + "</strong><br>";
  html += "<input type='text' name='web_user' value='" + webAdminUser + "' required><br><br>";
  html += "<strong>" + T("Admin Password (leave blank to keep current)", "Κωδικός Διαχειριστή (αφήστε κενό για διατήρηση)") + "</strong><br>";
  html += "<input type='password' name='web_pass' placeholder='••••••••••••'><br><br>";
  html += "<hr style='border-color:#555; margin: 20px 0;'>";

  html += "<h3 style='color:#e67e22;'>" +
          T("Telegram Settings", "Ρυθμίσεις Telegram") + "</h3>";
  html += "<strong>" + T("Bot Token", "Bot Token") + "</strong><br>";
  String botTokenPlaceholder = (telegramToken.length() > 0)
      ? T("Saved (Leave blank to keep current)", "Αποθηκευμένο (Αφήστε κενό)")
      : T("Enter Bot Token", "Εισάγετε Bot Token");
  html += "<input type='password' name='bot_token' placeholder='" + botTokenPlaceholder + "'><br>";
  html += "<strong>" + T("Chat ID", "Chat ID") + "</strong><br>";
  html += "<input type='text' name='chat_id' value='" + telegramChatID +
          "' placeholder='Chat ID'><br><br>";
  html += "<strong>" + T("CallMeBot Username", "Όνομα Χρήστη CallMeBot") +
          "</strong><br>";
  html += "<input type='text' name='cmb_user' value='" + callMeBotUser +
          "' placeholder='@YourUsername' required><br><br>";
  html += "<strong>" + T("Arming Delay (seconds)", "Χρόνος Οπλισης (δευτ.)") +
          "</strong><br>";
  html += "<input type='number' name='arm_delay' value='" +
          String(armingDelaySeconds) + "' min='1' max='120' required><br><br>";
  html += "<hr style='border-color:#555; margin: 20px 0;'>";
  html += "<h3 style='color:#3498db;'>" + T("Scheduled Arming", "Χρονοδιάγραμμα") + "</h3>";
  
  String schChecked = autoScheduleEnabled ? "checked" : "";
  html += "<label style='display: flex; align-items: center; cursor: pointer;'><input type='checkbox' name='auto_sch_en' value='1' style='width: 25px; height: 25px; margin-right: 15px;' " + schChecked + "><strong>" + T("Enable Scheduling", "Ενεργοποίηση") + "</strong></label><br>";
  
  html += "<strong>" + T("Arm Time:", "Ώρα Όπλισης:") + "</strong> <input type='time' name='auto_arm' value='" + autoArmTime + "' style='width:120px;'><br>";
  html += "<strong>" + T("Disarm Time:", "Ώρα Αφόπλισης:") + "</strong> <input type='time' name='auto_disarm' value='" + autoDisarmTime + "' style='width:120px;'><br>";
  
  String allDayChecked = autoArmAllDay ? "checked" : "";
  html += "<label style='display: flex; align-items: center; cursor: pointer;'><input type='checkbox' name='auto_allday' value='1' style='width: 25px; height: 25px; margin-right: 15px;' " + allDayChecked + "><strong>" + T("Armed All Day (Skip Auto-Disarm)", "Οπλισμένο Όλη Μέρα (Χωρίς Αφόπλιση)") + "</strong></label><br>";
  
  html += "<strong>" + T("Active Days:", "Ενεργές Ημέρες:") + "</strong><br>";
  const char* daysEn[] = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
  const char* daysGr[] = {"Δευ", "Τρι", "Τετ", "Πεμ", "Παρ", "Σαβ", "Κυρ"};
  for (int i=0; i<7; i++) {
    String chk = (activeWeekdays & (1<<i)) ? "checked" : "";
    html += "<label style='margin-right:10px;'><input type='checkbox' name='wd_" + String(i) + "' value='1' " + chk + "> " + T(daysEn[i], daysGr[i]) + "</label>";
    if (i == 3) html += "<br>";
  }
  html += "<br><br><strong>" + T("Specific Dates (DD/MM):", "Ειδικές Ημερομηνίες (ΗΗ/ΜΜ):") + "</strong><br>";
  html += "<input type='text' id='spec_dates' name='spec_dates' value='" + specificArmDates + "' placeholder='Click to select dates...'><br>";
  html += "<script>flatpickr('#spec_dates', { mode: 'multiple', dateFormat: 'd/m' });</script>";

  html += "<hr style='border-color:#555; margin: 20px 0;'>";
  html += "<h3 style='color:#f1c40f;'>" +
          T("Hardware Toggles", "Διακόπτες Υλικού") + "</h3>";
  String laserChecked = laserEnabled ? "checked" : "";
  html +=
      "<label style='display: flex; align-items: center; cursor: pointer;'>";
  html += "<input type='checkbox' name='laser_en' value='1' style='width: "
          "25px; height: 25px; margin-right: 15px;' " +
          laserChecked + ">";
  html += "<strong>" +
          T("Enable Laser Tripwire", "Ενεργοποίηση Laser Ασφαλείας") +
          "</strong>";
  html += "</label><br><br>";

  String smokeChecked = smokeEnabled ? "checked" : "";
  html +=
      "<label style='display: flex; align-items: center; cursor: pointer;'>";
  html += "<input type='checkbox' name='smoke_en' value='1' style='width: "
          "25px; height: 25px; margin-right: 15px;' " +
          smokeChecked + ">";
  html += "<strong>" +
          T("Enable Smoke Detector", "Ενεργοποίηση Ανιχνευτή Καπνού") +
          "</strong>";
  html += "</label><br><br>";

  String wifiDetChecked = wifiDetectionEnabled ? "checked" : "";
  html +=
      "<label style='display: flex; align-items: center; cursor: pointer;'>";
  html += "<input type='checkbox' name='wifi_det' value='1' style='width: "
          "25px; height: 25px; margin-right: 15px;' " +
          wifiDetChecked + ">";
  html += "<strong>" +
          T("Enable WiFi Detection", "Ενεργοποίηση Ανίχνευσης WiFi") +
          "</strong>";
  html += "</label><br><br>";

  String jamDetChecked = jammingDetectionEnabled ? "checked" : "";
  html +=
      "<label style='display: flex; align-items: center; cursor: pointer;'>";
  html += "<input type='checkbox' name='jam_en' value='1' style='width: "
          "25px; height: 25px; margin-right: 15px;' " +
          jamDetChecked + ">";
  html += "<strong>" +
          T("Enable Wi-Fi Jamming Protection", "Ενεργοποίηση Προστασίας Wi-Fi Jamming") +
          "</strong>";
  html += "</label><br><br>";
  html += "<hr style='border-color:#555; margin: 20px 0;'>";

  html += "<h3 style='color:#2ecc71;'>" + T("Remote V2 Cloud Portal", "Απομακρυσμένο Portal V2") + "</h3>";
  html += "<strong>" + T("Portal URL (e.g. https://your-portal.workers.dev)", "URL Portal (π.χ. https://your-portal.workers.dev)") + "</strong><br>";
  html += "<input type='text' name='cloud_url' value='" + cloudPortalUrl + "' placeholder='https://...'><br><br>";
  html += "<strong>" + T("Device API Key (X-Device-Key)", "Κλειδί Συσκευής (X-Device-Key)") + "</strong><br>";
  String cloudKeyPlaceholder = (cloudDeviceKey.length() > 0)
      ? T("Saved (Leave blank to keep current)", "Αποθηκευμένο (Αφήστε κενό)")
      : T("Paste secv2_... key from V2 setup", "Επικολλήστε το κλειδί secv2_...");
  html += "<input type='password' name='cloud_key' placeholder='" + cloudKeyPlaceholder + "'><br><br>";
  html += "<hr style='border-color:#555; margin: 20px 0;'>";

  html += "<h3 style='color:#9b59b6;'>" + T("Google Home / Sinric Pro", "Google Home / Sinric Pro") + "</h3>";
  html += "<strong>" + T("App Key", "App Key") + "</strong><br>";
  String sinricKeyPlaceholder = (sinricAppKey.length() > 0)
      ? T("Saved (Leave blank to keep current)", "Αποθηκευμένο (Αφήστε κενό)")
      : T("Enter Sinric App Key", "Εισάγετε Sinric App Key");
  html += "<input type='password' name='sinric_key' placeholder='" + sinricKeyPlaceholder + "'><br><br>";
  html += "<strong>" + T("App Secret", "App Secret") + "</strong><br>";
  String sinricSecPlaceholder = (sinricAppSecret.length() > 0)
      ? T("Saved (Leave blank to keep current)", "Αποθηκευμένο (Αφήστε κενό)")
      : T("Enter Sinric App Secret", "Εισάγετε Sinric App Secret");
  html += "<input type='password' name='sinric_sec' placeholder='" + sinricSecPlaceholder + "'><br><br>";
  html += "<strong>" + T("Device ID (Switch)", "Device ID (Διακόπτης)") + "</strong><br>";
  html += "<input type='text' name='sinric_dev' value='" + sinricDeviceId + "' placeholder='Sinric Device ID'><br><br>";
  html += "<hr style='border-color:#555; margin: 20px 0;'>";
  html += "<h3 style='color:#9b59b6;'>" +
          T("Bluetooth Speaker", "Ηχείο Bluetooth") + "</h3>";
  html += "<strong>" + T("Exact Speaker Name", "Ακριβές Όνομα Ηχείου") +
          "</strong><br>";
  html += "<input type='text' name='bt_speaker' value='" + targetSpeaker +
          "' placeholder=''><br><br>";
  html += "<input type='submit' class='btn btn-green' value='" +
          T("SAVE & RESTART", "ΑΠΟΘΗΚΕΥΣΗ & ΕΠΑΝΕΚΚΙΝΗΣΗ") + "'>";
  html += "</form>";

  // --- RADAR NODE ADDITION FORM (OUTSIDE MAIN FORM) ---
  html += "<hr style='border-color:#555; margin: 30px 0 20px 0;'>";
  html += "<h3 style='color:#3498db;'>" + T("Radar Nodes (CSI)", "Κόμβοι Ραντάρ (CSI)") + "</h3>";
  
  html += "<ul style='list-style:none; padding:0;'>";
  for (int i = 1; i < activeAPCount; i++) {
    char macStr[18];
    snprintf(macStr, sizeof(macStr), "%02X:%02X:%02X:%02X:%02X:%02X",
             sensingTable[i].mac[0], sensingTable[i].mac[1],
             sensingTable[i].mac[2], sensingTable[i].mac[3],
             sensingTable[i].mac[4], sensingTable[i].mac[5]);
    html += "<li style='margin-bottom:10px; font-family:monospace;'>" + String(macStr) + 
            " <a href='/del_mac?id=" + String(i) + "' style='background:#e74c3c; color:white; padding:4px 8px; text-decoration:none; border-radius:4px; font-weight:bold; margin-left:10px;' onclick=\"return confirm('Delete Node?');\">X</a></li>";
  }
  html += "</ul>";

  html += "<strong>" + T("Add Radar Node MAC", "Προσθήκη MAC Ραντάρ") + "</strong><br>";
  html += "<form action='/add_mac' method='POST' style='margin:0;'>";
  html += "<input type='text' name='new_mac' placeholder='XX:XX:XX:XX:XX:XX' required style='width: 60%; display:inline-block;'>";
  html += "<input type='submit' class='btn btn-blue' value='+' style='padding: 10px 15px; display:inline-block; margin-left:5px;'>";
  html += "</form>";
  // ---------------------------------------------------

  html += "<hr style='border-color:#e74c3c; margin: 30px 0 20px 0;'>";
  html += "<h3 style='color:#e74c3c;'>" + T("Danger Zone", "Επικίνδυνη Ζώνη") +
          "</h3>";
  String confirmMsg = T("Are you sure? This will disconnect the system from "
                        "WiFi and reboot into Setup Mode.",
                        "Είστε σίγουροι; Το σύστημα θα αποσυνδεθεί και θα μπει "
                        "σε λειτουργία ρύθμισης.");
  html +=
      "<a href='/resetwifi' class='btn btn-red' onclick=\"return confirm('" +
      confirmMsg + "');\">" + T("RESET WIFI", "ΕΠΑΝΑΦΟΡΑ WIFI") +
      "</a><br><br>";
  String confirmRemoteMsg = T("Unpair Outside Module and reset replay counter?",
                              "Αποσύζευξη Εξωτερικής Μονάδας και μηδενισμός μετρητή;");
  html +=
      "<a href='/reset_remote' class='btn btn-orange' onclick=\"return confirm('" +
      confirmRemoteMsg + "');\">" + T("RESET OUTSIDE MODULE PAIRING", "ΕΠΑΝΑΦΟΡΑ ΕΞΩΤΕΡΙΚΗΣ ΜΟΝΑΔΑΣ") +
      "</a><br><br>";
  html += "</div><br><a href='/' class='btn btn-gray'>" + T("BACK", "ΠΙΣΩ") +
          "</a></body></html>";

  server.send(200, "text/html", html);
}

inline void handleSaveSettings() {
  if (!requireAuth()) return;
  String newWebUser = server.arg("web_user");
  String newWebPass = server.arg("web_pass");
  String newToken = server.arg("bot_token");
  String newChatID = server.arg("chat_id");
  String newCMBUser = server.arg("cmb_user");
  String newSpeaker = server.arg("bt_speaker");
  String newSinricKey = server.arg("sinric_key");
  String newSinricSec = server.arg("sinric_sec");
  String newSinricDev = server.arg("sinric_dev");
  bool newLaserEnabled = server.hasArg("laser_en");
  bool newSmokeEnabled = server.hasArg("smoke_en");
  bool newWifiDetectionEnabled = server.hasArg("wifi_det");
  bool newJammingEnabled = server.hasArg("jam_en");
  String newCloudUrl = server.arg("cloud_url");
  String newCloudKey = server.arg("cloud_key");
  bool newAutoSch = server.hasArg("auto_sch_en");
  bool newAllDay = server.hasArg("auto_allday");
  String newArm = server.arg("auto_arm");
  String newDisarm = server.arg("auto_disarm");
  String newSpec = server.arg("spec_dates");
  uint8_t newWD = 0;
  for (int i=0; i<7; i++) {
    if (server.hasArg("wd_" + String(i))) newWD |= (1<<i);
  }
  int newArmDelay =
      server.hasArg("arm_delay") ? server.arg("arm_delay").toInt() : 10;

  newWebUser.trim();
  newWebPass.trim();
  newToken.trim();
  newChatID.trim();
  newCMBUser.trim();
  newSpeaker.trim();
  newSinricKey.trim();
  newSinricSec.trim();
  newSinricDev.trim();
  newCloudUrl.trim();
  newCloudKey.trim();

  preferences.begin("sys_prefs", false);
  if (newWebUser.length() > 0) {
    preferences.putString("web_user", newWebUser);
    webAdminUser = newWebUser;
  }
  if (newWebPass.length() > 0) {
    preferences.putString("web_pass", newWebPass);
    webAdminPass = newWebPass;
  }
  if (newToken.length() > 0) {
    preferences.putString("bot_token", newToken);
    telegramToken = newToken;
  }
  preferences.putString("chat_id", newChatID);
  telegramChatID = newChatID;
  preferences.putString("cmb_user", newCMBUser);
  callMeBotUser = newCMBUser;
  preferences.putString("bt_speaker", newSpeaker);
  targetSpeaker = newSpeaker;
  if (newSinricKey.length() > 0) {
    preferences.putString("sinric_key", newSinricKey);
    sinricAppKey = newSinricKey;
  }
  if (newSinricSec.length() > 0) {
    preferences.putString("sinric_sec", newSinricSec);
    sinricAppSecret = newSinricSec;
  }
  preferences.putString("sinric_dev", newSinricDev);
  sinricDeviceId = newSinricDev;
  preferences.putBool("laser_en", newLaserEnabled);
  preferences.putBool("smoke_en", newSmokeEnabled);
  preferences.putBool("wifi_det", newWifiDetectionEnabled);
  preferences.putBool("jam_en", newJammingEnabled);
  preferences.putString("cloud_url", newCloudUrl);
  if (newCloudKey.length() > 0) {
    preferences.putString("cloud_key", newCloudKey);
    cloudDeviceKey = newCloudKey;
  }
  preferences.putBool("auto_sch_en", newAutoSch);
  preferences.putBool("auto_allday", newAllDay);
  preferences.putString("auto_arm", newArm);
  preferences.putString("auto_disarm", newDisarm);
  preferences.putString("spec_dates", newSpec);
  preferences.putUChar("active_wd", newWD);
  preferences.putInt("arm_delay", newArmDelay);
  preferences.end();

  // Update live state (preserve masked secrets when left blank!)
  telegramChatID = newChatID;
  callMeBotUser = newCMBUser;
  targetSpeaker = newSpeaker;
  sinricDeviceId = newSinricDev;
  laserEnabled = newLaserEnabled;
  smokeEnabled = newSmokeEnabled;
  wifiDetectionEnabled = newWifiDetectionEnabled;
  jammingDetectionEnabled = newJammingEnabled;
  cloudPortalUrl = newCloudUrl;
  autoScheduleEnabled = newAutoSch;
  autoArmAllDay = newAllDay;
  autoArmTime = newArm;
  autoDisarmTime = newDisarm;
  specificArmDates = newSpec;
  activeWeekdays = newWD;
  armingDelaySeconds = newArmDelay;

  // Tell the Mouth about the new speaker
  if (newSpeaker != "") {
    Serial2.println("N:" + newSpeaker);
  }

  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>"
                "<meta http-equiv='refresh' content='8;url=/' />" +
                getStyles() + "</head><body>";
  html += "<h1 style='color:#2ecc71;'>" +
          T("Settings Saved!", "Ρυθμίσεις Αποθηκεύτηκαν!") + "</h1>";
  html += "<h2>" + T("Restarting system...", "Επανεκκίνηση συστήματος...") +
          "</h2>";
  html += "</body></html>";
  server.send(200, "text/html", html);

  delay(2000);
  ESP.restart();
}

inline void handleHelp() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles() + "</head><body>";
  html += "<h1>" + T("Comprehensive Help Guide", "Πλήρης Οδηγός Συστήματος") +
          "</h1>";
  html += "<div style='background:#333; padding:20px; max-width:750px; "
          "margin:0 auto; text-align:left; border-radius:8px; line-height: "
          "1.6; font-size: 15px;'>";

  // 1. Dashboard & Status
  html += "<h2 style='color:#2ecc71; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("🎛️ Dashboard & Status", "🎛️ Πίνακας Ελέγχου & Κατάσταση") +
          "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li><b>" + T("System Status:", "Κατάσταση Συστήματος:") + "</b> " +
          T("Shows if the alarm is currently ARMED or DISARMED.",
            "Δείχνει αν ο συναγερμός είναι ΟΠΛΙΣΜΕΝΟΣ ή ΑΦΟΠΛΙΣΜΕΝΟΣ.") +
          "</li>";
  html += "<li><b>" + T("Gate Battery:", "Μπαταρία Πύλης:") + "</b> " +
          T("Displays the voltage and percentage of the remote ESP-NOW gate "
            "reader.",
            "Δείχνει την τάση και το ποσοστό της μπαταρίας του απομακρυσμένου "
            "αναγνώστη πύλης (ESP-NOW).") +
          "</li>";
  html += "<li><b>" + T("Start/Stop Alarm:", "Έναρξη/Διακοπή Συναγερμού:") +
          "</b> " +
          T("Manually trigger the siren or silence an active alarm.",
            "Χειροκίνητη ενεργοποίηση ή σίγαση της σειρήνας.") +
          "</li>";
  html +=
      "<li><b>" + T("Mic Sensitivity:", "Ευαισθησία Μικροφώνου:") + "</b> " +
      T("Slider to adjust the sound sensor. Lower values make it more "
        "sensitive to noise. Higher values require louder noises to trigger.",
        "Ρυθμιστικό για τον αισθητήρα ήχου. Μικρότερες τιμές τον κάνουν πιο "
        "ευαίσθητο στους θορύβους.") +
      "</li>";
  html += "<li><b>" + T("Radar Visualization:", "Απεικόνιση Ραντάρ:") + "</b> " +
          T("Click the <b>RADAR</b> button to see a live 3D visualization of the WiFi CSI mesh and current gait disturbance levels.",
            "Πατήστε το κουμπί <b>ΡΑΝΤΑΡ</b> για να δείτε μια ζωντανή τρισδιάστατη απεικόνιση του δικτύου WiFi CSI και των επιπέδων διαταραχής κίνησης.") +
          "</li>";
  html += "</ul>";

  // 2. Access Management (Cards & Zones)
  html += "<h2 style='color:#3498db; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("🚪 Access Management (Cards & Zones)",
            "🚪 Διαχείριση Πρόσβασης (Κάρτες & Ζώνες)") +
          "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li><b>" + T("Zones Menu:", "Μενού Ζωνών:") + "</b> " +
          T("Define physical doors or readers. You must assign an SS/SDA Pin "
            "for the SPI RFID reader and a Relay Pin to unlock the door (-1 if "
            "no relay is connected).",
            "Ορίστε φυσικές πόρτες/αναγνώστες. Πρέπει να ορίσετε ένα SS/SDA "
            "Pin για τον αναγνώστη RFID και ένα Relay Pin για το ρελέ της "
            "πόρτας (-1 αν δεν υπάρχει).") +
          "</li>";
  html +=
      "<li><b>" + T("Cards Menu:", "Μενού Καρτών:") + "</b> " +
      T("Manage user access. Click <b>ADD NEW CARD</b>, tap the physical RFID "
        "tag on the reader, type the user's name, and check the boxes for "
        "which Zones they are allowed to open.",
        "Διαχείριση χρηστών. Πατήστε <b>ΠΡΟΣΘΗΚΗ</b>, σκανάρετε το RFID tag, "
        "δώστε όνομα και επιλέξτε ποιες Ζώνες επιτρέπεται να ανοίξει.") +
      "</li>";
  html += "<li><b>" + T("Logs Menu:", "Μενού Ιστορικού:") + "</b> " +
          T("View a history of scanned cards, access denied events, and alarm "
            "triggers.",
            "Δείτε το ιστορικό από σκαναρίσματα καρτών, αρνήσεις πρόσβασης και "
            "ενεργοποιήσεις συναγερμού.") +
          "</li>";
  html += "</ul>";

  // 3. Virtual Remote & IR Learning
  html += "<h2 style='color:#f39c12; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("📡 Virtual Remote & IR Learning",
            "📡 Εικονικό Τηλεχειριστήριο & Εκμάθηση IR") +
          "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li><b>" + T("Speaker Remote:", "Τηλεχειριστήριο Ηχείου:") +
          "</b> " +
          T("Use the on-screen buttons to control your connected audio system "
            "via Infrared (IR).",
            "Χρησιμοποιήστε τα κουμπιά της οθόνης για να ελέγξετε το "
            "ηχοσύστημά σας μέσω υπερύθρων (IR).") +
          "</li>";
  html +=
      "<li><b>" + T("How to Learn IR Codes:", "Πώς να μάθετε κωδικούς IR:") +
      "</b> " +
      T("To teach the ESP32 a new button:<br>1. Click <b>ENTER LEARN "
        "MODE</b>.<br>2. Click the on-screen button you want to program.<br>3. "
        "Point your real remote at the ESP32's IR receiver and press the "
        "physical button.<br>4. The screen will alert you when it saves "
        "successfully.",
        "Για να μάθει το ESP32 ένα νέο κουμπί:<br>1. Πατήστε <b>ΛΕΙΤΟΥΡΓΙΑ "
        "ΕΚΜΑΘΗΣΗΣ</b>.<br>2. Πατήστε το κουμπί στην οθόνη.<br>3. Στοχεύστε το "
        "πραγματικό χειριστήριο στον δέκτη IR του ESP32 και πατήστε το φυσικό "
        "κουμπί.<br>4. Η οθόνη θα σας ειδοποιήσει μόλις αποθηκευτεί.") +
      "</li>";
  html += "</ul>";

  // 4. Settings & Integrations
  html += "<h2 style='color:#9b59b6; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("⚙️ Settings & Integrations", "⚙️ Ρυθμίσεις & Ενσωματώσεις") +
          "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li><b>" + T("Telegram Bot:", "Telegram Bot:") + "</b> " +
          T("Search <b>@BotFather</b> on Telegram and send "
            "<code>/newbot</code> to get your Token. Search "
            "<b>@userinfobot</b> to find your personal Chat ID.",
            "Ψάξτε το <b>@BotFather</b> στο Telegram και στείλτε "
            "<code>/newbot</code> για το Token. Ψάξτε το <b>@userinfobot</b> "
            "για το Chat ID σας.") +
          "</li>";
  html +=
      "<li><b>" + T("CallMeBot:", "CallMeBot:") + "</b> " +
      T("For phone call alerts during an alarm, message <b>@CallMeBot_API</b> "
        "on Telegram to authorize it, then enter your @username in the "
        "settings.",
        "Για τηλεφωνικές κλήσεις, στείλτε μήνυμα στο <b>@CallMeBot_API</b> στο "
        "Telegram για έγκριση, και βάλτε το @username σας στις ρυθμίσεις.") +
      "</li>";
  html +=
      "<li><b>" + T("Bluetooth Speaker:", "Ηχείο Bluetooth:") + "</b> " +
      T("Enter the EXACT pairing name of your Bluetooth speaker for automatic "
        "audio connection.",
        "Βάλτε το ΑΚΡΙΒΕΣ όνομα του ηχείου σας για αυτόματη σύνδεση ήχου.") +
      "</li>";
  html += "<li><b>" + T("Google Home / Sinric Pro:", "Google Home / Sinric Pro:") + "</b> " +
          T("Connect your alarm to Google Assistant/Alexa. Get your App Key, App Secret, and Device ID from <b>sinric.pro</b> and paste them in the settings.",
            "Συνδέστε τον συναγερμό με το Google Assistant/Alexa. Πάρτε τα App Key, App Secret, και Device ID από το <b>sinric.pro</b> και βάλτε τα στις ρυθμίσεις.") +
          "</li>";
  html += "<li><b>" + T("Radar Nodes (CSI):", "Κόμβοι Ραντάρ (CSI):") + "</b> " +
          T("Add MAC addresses of other ESP32 devices to create an invisible WiFi motion mesh. The system detects intruders based on WiFi signal disturbances between these nodes.",
            "Προσθέστε διευθύνσεις MAC από άλλα ESP32 για να δημιουργήσετε ένα αόρατο δίκτυο ανίχνευσης κίνησης (WiFi CSI).") +
          "</li>";
  html += "<li><b>" + T("Hardware Toggles & Arm Delay:", "Διακόπτες Υλικού & Χρόνος Όπλισης:") + "</b> " +
          T("Configure the delay (in seconds) before the alarm arms. You can also manually enable or disable the Laser Tripwire, Smoke Detector, and WiFi Detection from the toggles.",
            "Ορίστε τον χρόνο (σε δευτ.) πριν οπλιστεί ο συναγερμός. Μπορείτε επίσης να ενεργοποιήσετε/απενεργοποιήσετε το Laser, τον Ανιχνευτή Καπνού, και την Ανίχνευση WiFi.") +
          "</li>";
  html += "</ul>";

  // 5. WiFi & Reset
  html += "<h2 style='color:#e74c3c; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("🌐 WiFi & Reset", "🌐 WiFi & Επαναφορά") + "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li>" +
          T("If you change your home router, go to Settings -> <b>Danger "
            "Zone</b> and click <b>Reset WiFi</b>.",
            "Αν αλλάξετε ρούτερ, πηγαίνετε στις Ρυθμίσεις -> <b>Επικίνδυνη "
            "Ζώνη</b> και πατήστε <b>Επαναφορά WiFi</b>.") +
          "</li>";
  html +=
      "<li>" +
      T("The system will erase the network and reboot. Look for a network "
        "called <code>SecuritySystem-Setup</code> (Password: "
        "<code>SecuredESP32Setup!</code>) on your phone to connect it to the new router.",
        "Το σύστημα θα διαγράψει το δίκτυο και θα κάνει επανεκκίνηση. Ψάξτε το "
        "δίκτυο <code>SecuritySystem-Setup</code> (Κωδικός: "
        "<code>SecuredESP32Setup!</code>) στο κινητό σας για να το συνδέσετε στο νέο "
        "ρούτερ.") +
      "</li>";
  html += "</ul>";

  // 6. New Features (Scheduling, Logs, OTA)
  html += "<h2 style='color:#f1c40f; margin-bottom: 5px; border-bottom: 1px "
          "solid #555; padding-bottom: 5px;'>" +
          T("📅 Scheduling & 🗄️ Logs", "📅 Χρονοδιάγραμμα & 🗄️ Ιστορικό") + "</h2>";
  html += "<ul style='margin-top: 5px;'>";
  html += "<li><b>" + T("Scheduled Arming:", "Χρονοδιάγραμμα Όπλισης:") + "</b> " +
          T("In the Settings menu, you can configure the system to auto-arm and auto-disarm at specific times. You can select active days of the week, choose 'Armed All Day', and even use the calendar to select specific holiday dates.",
            "Στις Ρυθμίσεις, μπορείτε να ορίσετε αυτόματη όπλιση και αφόπλιση. Επιλέξτε μέρες, ενεργοποιήστε το 'Οπλισμένο Όλη Μέρα', και χρησιμοποιήστε το ημερολόγιο για ειδικές ημερομηνίες (αργίες).") +
          "</li>";
  html += "<li><b>" + T("Persistent Logs:", "Μόνιμο Ιστορικό:") + "</b> " +
          T("All system events (cards tapped, alarms triggered) are securely saved. Click 'Download File' in the Logs menu to save them to your device as a CSV file.",
            "Όλα τα γεγονότα αποθηκεύονται μόνιμα. Πατήστε 'Λήψη Αρχείου' στο μενού Ιστορικό για να τα αποθηκεύσετε στο κινητό/PC σας ως αρχείο CSV.") +
          "</li>";
  html += "<li><b>" + T("OTA Updates:", "Αναβαθμίσεις OTA:") + "</b> " +
          T("Click the red 'OTA UPDATE' button on the dashboard to wirelessly update the ESP32 firmware without any USB cables.",
            "Πατήστε το κόκκινο κουμπί 'ΑΝΑΒΑΘΜΙΣΗ OTA' στον πίνακα για να αναβαθμίσετε το λογισμικό ασύρματα χωρίς καλώδιο USB.") +
          "</li>";
  html += "</ul>";

  html += "</div><br><a href='/' class='btn btn-gray'>" +
          T("BACK TO HOME", "ΕΠΙΣΤΡΟΦΗ") + "</a><br><br></body></html>";

  server.send(200, "text/html", html);
}

extern void triggerSeinagermos(String reason);
extern void disarmSystem();

inline void handleArmMesh() {
  if (!requireAuth()) return;
  if (server.hasArg("t")) {
    pendingArmTimer = server.arg("t").toInt();
    if (pendingArmTimer <= 0)
      pendingArmTimer = 1;
  } else {
    pendingArmTimer = 10;
  }
  server.send(200, "text/plain", "OK");
}

inline void handleWebStart() {
  if (!requireAuth()) return;
  triggerSeinagermos("Web Interface Button");
  server.send(200, "text/plain", "OK");
}

inline void handleWebStop() {
  if (!requireAuth()) return;
  disarmSystem();
  server.send(200, "text/plain", "OK");
}

inline void handleEnroll() {
  if (!requireAuth()) return;
  isEnrollMode = true;
  pendingUID = "";
  server.sendHeader("Location", "/cards");
  server.send(302, "text/plain", "");
}

inline void handleCancelEnroll() {
  if (!requireAuth()) return;
  isEnrollMode = false;
  pendingUID = "";
  server.sendHeader("Location", "/cards");
  server.send(302, "text/plain", "");
}

inline void handleSaveCard() {
  if (!requireAuth()) return;
  // WebServer automatically handles the POST body, no manual parsing needed!
  String uid = server.arg("uid");
  String name = server.arg("name");

  if (uid != "" && name != "" && cardCount < MAX_CARDS) {
    enrolledCards[cardCount].uid = uid;
    enrolledCards[cardCount].name = name;

    uint32_t mask = 0;
    for (int i = 0; i < zoneCount; i++) {
      if (server.arg("z" + String(i)) == "1") {
        mask |= (1 << i);
      }
    }

    enrolledCards[cardCount].allowedZones = mask;
    enrolledCards[cardCount].isActive = true;

    cardCount++;
    isEnrollMode = false;
    pendingUID = "";
    saveCards();

    Serial.println("Enrolled card: " + name);
  }

  server.sendHeader("Location", "/cards");
  server.send(302, "text/plain", "");
}

inline void handleLogs() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles() + "</head><body>";
  html += "<h1>" + T("System Logs", "Ιστορικό Συστήματος") + "</h1>";
  html += "<div style='background:#333; padding:20px; max-width:600px; "
          "margin:0 auto; border-radius:8px; text-align:left;'>";
  html += "<a href='/downloadlogs' class='btn btn-blue'>" + T("Download File", "Λήψη Αρχείου") + "</a>";
  html += "<a href='/clearlogs' class='btn btn-red' onclick=\"return confirm('Clear all logs?');\">" + T("Clear Logs", "Εκκαθάριση") + "</a><br><br>";

  // Send in chunks to save RAM
  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", html);

  bool hasLogs = false;
  for (int i = 0; i < MAX_LOGS; i++) {
    int idx = (logIndex - 1 - i + MAX_LOGS) % MAX_LOGS;
    if (rfidLogs[idx] != "" && rfidLogs[idx].length() > 2) {
      hasLogs = true;
      String logLine = "<div style='border-bottom: 1px solid #444; padding: "
                       "8px 0; font-family: monospace; font-size: 14px;'>";
      logLine += "<span style='color:#3498db;'>&bull;</span> " + rfidLogs[idx] +
                 "</div>";
      server.sendContent(logLine);
    }
  }

  if (!hasLogs) {
    server.sendContent(
        "<p style='text-align:center;'><i>" +
        T("No logs recorded yet.", "Δεν υπάρχει ιστορικό ακόμα.") + "</i></p>");
  }

  server.sendContent("</div><br><a href='/' class='btn btn-gray'>" +
                     T("BACK", "ΠΙΣΩ") + "</a></body></html>");
  server.sendContent(""); // End chunked transmission
}

inline void handleCards() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles() + "</head><body>";
  html += "<h1>" + T("Enrolled Cards", "Εγγεγραμμένες Κάρτες") + "</h1>";

  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", html);

  if (isEnrollMode) {
    String enrollBox =
        "<div style='background:#333; padding:20px; max-width:500px; margin:0 "
        "auto 20px auto; border-radius:8px; border: 2px solid #e67e22;'>";
    if (pendingUID == "") {
      enrollBox += "<h3 style='color:#e67e22;'>" +
                   T("WAITING FOR SCAN...", "ΑΝΑΜΟΝΗ ΓΙΑ ΚΑΡΤΑ...") + "</h3>";
      enrollBox += "<p>" +
                   T("Please tap your card on the reader now.",
                     "Παρακαλώ σκανάρετε την κάρτα σας στον αναγνώστη.") +
                   "</p>";
      enrollBox +=
          "<br><a href='/scanner' target='_blank' class='btn btn-blue'>" +
          T("OPEN QR SCANNER", "ΑΝΟΙΓΜΑ ΣΑΡΩΤΗ QR") + "</a><br>";
      enrollBox += "<script>";
      enrollBox += "setInterval(function() {";
      enrollBox += "  fetch('/checkuid').then(r => r.json()).then(data => {";
      enrollBox += "    if (data.uid !== '') { window.location.reload(); }";
      enrollBox += "  });";
      enrollBox += "}, 1000);";
      enrollBox += "</script>";
    } else {
      enrollBox += "<h3 style='color:#2ecc71;'>" +
                   T("CARD DETECTED!", "Η ΚΑΡΤΑ ΒΡΕΘΗΚΕ!") + "</h3>";
      enrollBox += "<form action='/savecard' method='POST'>";
      enrollBox +=
          "<input type='hidden' name='uid' value='" + pendingUID + "'>";
      enrollBox += "<strong>" + T("Enter Owner Name:", "Όνομα Κατόχου:") +
                   "</strong><br>";
      enrollBox += "<input type='text' name='name' autofocus required><br><br>";
      enrollBox +=
          "<strong>" +
          T("Allowed Access Zones:", "Επιτρεπόμενες Ζώνες Πρόσβασης:") +
          "</strong><br>";
      enrollBox += "<div style='text-align: left; padding-left: 20px;'>";

      if (zoneCount == 0) {
        enrollBox +=
            "<span style='color:#e74c3c;'>" +
            T("No zones created yet! Go to Zones menu first.",
              "Δεν έχουν δημιουργηθεί ζώνες! Πηγαίνετε στο μενού Ζώνες.") +
            "</span><br>";
      } else {
        for (int i = 0; i < zoneCount; i++) {
          if (systemZones[i].isActive) {
            enrollBox += "<input type='checkbox' name='z" + String(i) +
                         "' value='1' checked> " + systemZones[i].name + "<br>";
          }
        }
      }
      enrollBox += "</div><br>";
      enrollBox += "<input type='submit' class='btn btn-green' value='" +
                   T("SAVE CARD", "ΑΠΟΘΗΚΕΥΣΗ") + "'>";
      enrollBox += "</form>";
    }
    enrollBox += "<br><a href='/cancelenroll' style='color:#e74c3c; "
                 "text-decoration:none;'>" +
                 T("Cancel", "Ακύρωση") + "</a>";
    enrollBox += "</div>";
    server.sendContent(enrollBox);
  } else {
    server.sendContent("<a href='/enroll' class='btn btn-blue'>" +
                       T("ADD NEW CARD", "ΠΡΟΣΘΗΚΗ") +
                       "</a><br><hr style='border-color:#444; width:80%; "
                       "margin: 20px auto;'>");
  }

  server.sendContent("<table><tr style='background:#444;'><th>" +
                     T("Name", "Όνομα") + "</th><th>UID</th><th>" +
                     T("Zones", "Ζώνες") + "</th><th>" +
                     T("Action", "Ενέργεια") + "</th></tr>");

  for (int i = 0; i < cardCount; i++) {
    String row = "<tr>";
    row += "<td>" + enrolledCards[i].name + "</td>";
    row += "<td style='font-family:monospace; color:#aaa;'>" +
           enrolledCards[i].uid + "</td>";

    String allowedZonesStr = "";
    bool firstZone = true;
    for (int z = 0; z < zoneCount; z++) {
      if (systemZones[z].isActive &&
          (enrolledCards[i].allowedZones & (1 << z))) {
        if (!firstZone)
          allowedZonesStr += ", ";
        allowedZonesStr += systemZones[z].name;
        firstZone = false;
      }
    }
    if (allowedZonesStr == "")
      allowedZonesStr = "-";

    row += "<td style='font-size: 14px;'>" + allowedZonesStr + "</td>";
    row += "<td><a href='/deletecard?uid=" + enrolledCards[i].uid +
           "' style='color:#e74c3c; text-decoration:none; "
           "font-weight:bold;'>[X]</a></td></tr>";
    server.sendContent(row);
  }

  server.sendContent("</table><br><a href='/' class='btn btn-gray'>" +
                     T("BACK", "ΠΙΣΩ") + "</a></body></html>");
  server.sendContent("");
}

inline void handleZones() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' "
                "content='width=device-width, initial-scale=1'>" +
                getStyles() + "</head><body>";
  html += "<h1>" + T("Access Zones", "Ζώνες Πρόσβασης") + "</h1>";

  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", html);

  String addBox =
      "<div style='background:#333; padding:20px; max-width:500px; margin:0 "
      "auto 20px auto; border-radius:8px; border: 1px solid #3498db;'>";
  addBox += "<h3>" + T("Add New Door Zone", "Προσθήκη Νέας Ζώνης") + "</h3>";
  addBox += "<form action='/savezone' method='POST'>";
  addBox += "<strong>" + T("Zone Name:", "Όνομα Ζώνης:") + "</strong><br>";
  addBox += "<input type='text' name='zname' required><br>";
  addBox += "<strong>" + T("Reader SS/SDA Pin:", "Pin SS/SDA Αναγνώστη:") +
            "</strong><br>";
  addBox += "<input type='number' name='zss' value='21' required><br>";
  addBox +=
      "<strong>" +
      T("Door Relay Pin (-1 for none):", "Pin Ρελέ Πόρτας (-1 για κανένα):") +
      "</strong><br>";
  addBox += "<input type='number' name='zpin' value='-1' required><br><br>";
  addBox += "<input type='submit' class='btn btn-blue' value='" +
            T("ADD ZONE", "ΠΡΟΣΘΗΚΗ") + "'>";
  addBox += "</form></div>";
  server.sendContent(addBox);

  server.sendContent("<table><tr style='background:#444;'><th>ID</th><th>" +
                     T("Name", "Όνομα") +
                     "</th><th>SS Pin</th><th>Relay</th><th>" +
                     T("Action", "Ενέργεια") + "</th></tr>");

  bool hasZones = false;
  for (int i = 0; i < MAX_ZONES; i++) {
    if (i < zoneCount && systemZones[i].isActive) {
      hasZones = true;
      String row = "<tr>";
      row += "<td style='color:#aaa;'>" + String(i) + "</td>";
      row += "<td>" + systemZones[i].name + "</td>";
      row += "<td>" + String(systemZones[i].ssPin) + "</td>";
      row += "<td>" + String(systemZones[i].relayPin) + "</td>";
      row += "<td><a href='/deletezone?id=" + String(i) +
             "' style='color:#e74c3c; text-decoration:none; "
             "font-weight:bold;'>[X]</a></td></tr>";
      server.sendContent(row);
    }
  }

  if (!hasZones) {
    server.sendContent("<tr><td colspan='4'>" +
                       T("No zones defined.", "Δεν υπάρχουν ζώνες.") +
                       "</td></tr>");
  }

  server.sendContent("</table><br><a href='/' class='btn btn-gray'>" +
                     T("BACK", "ΠΙΣΩ") + "</a></body></html>");
  server.sendContent("");
}

inline void handleSaveZone() {
  if (!requireAuth()) return;
  String zname = server.arg("zname");
  String zssStr = server.arg("zss");
  String zpinStr = server.arg("zpin");

  if (zname != "" && zssStr != "" && zpinStr != "") {
    int slot = -1;
    for (int i = 0; i < MAX_ZONES; i++) {
      if (!systemZones[i].isActive) {
        slot = i;
        break;
      }
    }

    if (slot != -1) {
      systemZones[slot].name = zname;
      systemZones[slot].ssPin = zssStr.toInt();
      systemZones[slot].relayPin = zpinStr.toInt();
      systemZones[slot].isActive = true;

      if (systemZones[slot].ssPin >= 0) {
        initZoneReader(slot);
      }
      if (systemZones[slot].relayPin >= 0) {
        pinMode(systemZones[slot].relayPin, OUTPUT);
        digitalWrite(systemZones[slot].relayPin, LOW);
      }

      if (slot >= zoneCount)
        zoneCount = slot + 1;

      preferences.begin("sys_zones", false);
      String keyBase = "z" + String(slot);
      preferences.putString((keyBase + "n").c_str(), systemZones[slot].name);
      preferences.putInt((keyBase + "s").c_str(), systemZones[slot].ssPin);
      preferences.putInt((keyBase + "r").c_str(), systemZones[slot].relayPin);
      preferences.putBool((keyBase + "a").c_str(), true);
      preferences.putInt("zCount", zoneCount);
      preferences.end();

      Serial.println("Zone " + String(slot) + " saved securely.");
    }
  }

  server.sendHeader("Location", "/zones");
  server.send(302, "text/plain", "");
}

inline void handleDeleteZone() {
  if (!requireAuth()) return;
  String idStr = server.arg("id");
  if (idStr != "") {
    int id = idStr.toInt();
    if (id >= 0 && id < MAX_ZONES) {
      systemZones[id].isActive = false;
      preferences.begin("sys_zones", false);
      preferences.putBool(("z" + String(id) + "a").c_str(), false);
      preferences.end();
    }
  }
  server.sendHeader("Location", "/zones");
  server.send(302, "text/plain", "");
}

inline void handleDeleteCard() {
  if (!requireAuth()) return;
  String uidToDelete = server.arg("uid");
  if (uidToDelete != "") {
    int foundIndex = -1;
    for (int i = 0; i < cardCount; i++) {
      if (enrolledCards[i].uid == uidToDelete) {
        foundIndex = i;
        break;
      }
    }
    if (foundIndex != -1) {
      for (int i = foundIndex; i < cardCount - 1; i++) {
        enrolledCards[i] = enrolledCards[i + 1];
      }
      cardCount--;
      saveCards();
    }
  }
  server.sendHeader("Location", "/cards");
  server.send(302, "text/plain", "");
}

inline void handleCheckPendingUID() {
  if (!requireAuth()) return;
  server.send(200, "application/json", "{\"uid\":\"" + pendingUID + "\"}");
}

inline void handleStatusData() {
  if (!requireAuth()) return;
  float dynThr = 0.85f - ((activeAPCount - 1) * 0.08f);
  if (dynThr < 0.55f) dynThr = 0.55f;
  bool cloudConfigured = (cloudPortalUrl.length() >= 8 && cloudDeviceKey.length() >= 8);
  unsigned long cloudAgo = (lastCloudSyncSuccessMs > 0) ? ((millis() - lastCloudSyncSuccessMs) / 1000) : 0;

  String json = "{";
  json += "\"armed\":" + String(systemArmed ? "true" : "false") + ",";
  json += "\"siren\":" + String(isSirenDetected ? "true" : "false") + ",";
  json += "\"alarmActive\":" + String(isAlarmActive ? "true" : "false") + ",";
  json += "\"alarmReason\":\"" + String(alarmReason) + "\",";
  json += "\"voltage\":" + String(remoteBatteryVoltage) + ",";
  json += "\"battPct\":" + String(getBatteryPercentage(remoteBatteryVoltage)) + ",";
  json += "\"jammingDetected\":" + String(jammingDetected ? "true" : "false") + ",";
  json += "\"jammingReason\":\"" + String(jammingReason) + "\",";
  json += "\"deauthCount\":" + String((unsigned int)deauthCount) + ",";
  json += "\"rssi\":" + String(WiFi.status() == WL_CONNECTED ? WiFi.RSSI() : 0) + ",";
  json += "\"channel\":" + String(WiFi.channel()) + ",";
  json += "\"radarOnline\":" + String(radarOnline ? "true" : "false") + ",";
  json += "\"radarHz\":" + String((unsigned int)radarPacketsPerSec) + ",";
  json += "\"csiScore\":" + String((float)gaitDisturbanceScore, 3) + ",";
  json += "\"csiThreshold\":" + String(dynThr, 3) + ",";
  json += "\"mouthBtConnected\":" + String(mouthBtConnected ? "true" : "false") + ",";
  json += "\"mouthSyncedSoundId\":\"" + mouthSyncedSoundId + "\",";
  json += "\"mouthSyncStatus\":\"" + mouthSyncStatus + "\",";
  json += "\"cloudConfigured\":" + String(cloudConfigured ? "true" : "false") + ",";
  json += "\"cloudConnected\":" + String(cloudLastSyncOk ? "true" : "false") + ",";
  json += "\"cloudLastAgoSec\":" + String((unsigned int)cloudAgo) + ",";
  json += "\"gasValue\":" + String((int)lastGasValue) + ",";
  json += "\"laserTripped\":" + String(lastLaserState ? "true" : "false") + ",";
  json += "\"freeHeap\":" + String((unsigned int)ESP.getFreeHeap()) + ",";
  json += "\"uptimeSec\":" + String((unsigned int)(millis() / 1000)) + ",";
  json += "\"sensors\":{";
  json += "\"laser\":" + String(laserEnabled ? "true" : "false") + ",";
  json += "\"smoke\":" + String(smokeEnabled ? "true" : "false") + ",";
  json += "\"wifi\":" + String(wifiDetectionEnabled ? "true" : "false") + ",";
  json += "\"jamming\":" + String(jammingDetectionEnabled ? "true" : "false");
  json += "}}";

  server.send(200, "application/json", json);
}

inline void handleSetSens() {
  if (!requireAuth()) return;
  if (server.hasArg("val")) {
    extern int webSoundSensitivity;
    webSoundSensitivity = server.arg("val").toInt();

    preferences.begin("sys_prefs", false);
    preferences.putInt("mic_sens", webSoundSensitivity);
    preferences.end();

    Serial.println("Mic Sensitivity updated to: " +
                   String(webSoundSensitivity));
  }
  server.send(200, "text/plain", "OK");
}

inline void handleToggleDev() {
  if (!requireAuth()) return;
  extern bool devModeActive;
  devModeActive = !devModeActive;

  server.sendHeader("Location", "/");
  server.send(302, "text/plain", "");
}

inline void handleIRLearnCmd() {
  if (!requireAuth()) return;
  if (server.hasArg("btn")) {
    activeLearningButton = server.arg("btn");
    Serial.println("Learning mode activated for: " + activeLearningButton);
    server.send(200, "text/plain", "LEARNING");
  } else {
    server.send(400, "text/plain", "Missing button");
  }
}

inline void handleIRLearnCheck() {
  if (!requireAuth()) return;
  if (activeLearningButton == "") {
    server.send(200, "text/plain", "DONE");
  } else {
    server.send(200, "text/plain", "WAITING");
  }
}

inline void handleIRCommand() {
  if (!requireAuth()) return;
  if (server.hasArg("cmd")) {
    String cmd = server.arg("cmd");
    Serial.println("Web Remote triggered: " + cmd);

    sendIRCommand(cmd);

    delay(100);
    server.send(200, "text/plain", "OK");
  } else {
    server.send(400, "text/plain", "Missing command");
  }
}

// --- CSI Data JSON Endpoint ---
inline void handleCSIData() {
  if (!requireAuth()) return;
  String json = "{";
  json += "\"armed\":" + String(systemArmed ? "true" : "false") + ",";
  json += "\"gaitScore\":" + String(gaitDisturbanceScore, 3) + ",";

  float dynamicThreshold = 0.85 - ((activeAPCount - 1) * 0.08);
  if (dynamicThreshold < 0.55)
    dynamicThreshold = 0.55;
  json += "\"threshold\":" + String(dynamicThreshold, 3) + ",";
  json += "\"apCount\":" + String(activeAPCount) + ",";
  json += "\"aps\":[";

  bool first = true;
  for (int i = 0; i < MAX_SENSING_APS; i++) {
    if (sensingTable[i].active) {
      if (!first)
        json += ",";
      first = false;
      json += "{\"id\":" + String(i);

      char macStr[18];
      snprintf(macStr, sizeof(macStr), "%02X:%02X:%02X:%02X:%02X:%02X",
               sensingTable[i].mac[0], sensingTable[i].mac[1],
               sensingTable[i].mac[2], sensingTable[i].mac[3],
               sensingTable[i].mac[4], sensingTable[i].mac[5]);
      json += ",\"mac\":\"" + String(macStr) + "\"";
      json += ",\"score\":" + String(sensingTable[i].lastScore, 3);

      // Send 16 evenly-spaced channels out of 64 to keep payload small
      json += ",\"ch\":[";
      for (int c = 0; c < 64; c += 4) {
        if (c > 0)
          json += ",";
        json += String(csiChannelAmplitudes[i][c], 2);
      }
      json += "]";
      json += "}";
    }
  }

  json += "]}";
  server.send(200, "application/json", json);
}

// --- 3D Radar Visualization Page ---
inline void handleRadar() {
  if (!requireAuth()) return;
  server.setContentLength(CONTENT_LENGTH_UNKNOWN);
  server.send(200, "text/html", "");

  // --- HTML Head ---
  server.sendContent(
      "<!DOCTYPE html><html><head><meta charset='UTF-8'>"
      "<meta name='viewport' content='width=device-width,initial-scale=1'>"
      "<title>CSI Radar - Seinagermos</title>"
      "<style>"
      "*{margin:0;padding:0;box-sizing:border-box}"
      "body{background:#0a0a0f;overflow:hidden;font-family:'Segoe "
      "UI',Arial,sans-serif;color:#eee}"
      "#hud{position:fixed;top:12px;left:12px;z-index:10;pointer-events:none}"
      ".hud-card{background:rgba(15,15,25,0.85);border:1px solid "
      "rgba(155,89,182,0.4);"
      "border-radius:10px;padding:12px "
      "16px;margin-bottom:8px;backdrop-filter:blur(8px);"
      "min-width:220px;pointer-events:auto}"
      ".hud-title{font-size:11px;text-transform:uppercase;letter-spacing:2px;"
      "color:#9b59b6;margin-bottom:6px}"
      ".hud-val{font-size:28px;font-weight:700}"
      ".hud-sub{font-size:11px;color:#888;margin-top:2px}"
      ".bar-row{display:flex;align-items:flex-end;height:40px;gap:1px;margin-"
      "top:6px}"
      ".bar{flex:1;background:#9b59b6;min-width:2px;border-radius:1px 1px 0 "
      "0;transition:height .15s}"
      "#legend{position:fixed;bottom:12px;left:12px;z-index:10}"
      ".legend-card{background:rgba(15,15,25,0.85);border:1px solid "
      "rgba(155,89,182,0.3);"
      "border-radius:10px;padding:10px 14px;backdrop-filter:blur(8px)}"
      ".legend-item{display:flex;align-items:center;gap:8px;font-size:11px;"
      "color:#aaa;margin:3px 0}"
      ".legend-dot{width:10px;height:10px;border-radius:50%}"
      "#back-btn{position:fixed;top:12px;right:12px;z-index:10;background:rgba("
      "15,15,25,0.85);"
      "border:1px solid rgba(155,89,182,0.4);border-radius:8px;padding:8px "
      "16px;"
      "color:#9b59b6;text-decoration:none;font-size:13px;font-weight:600;"
      "cursor:pointer;"
      "backdrop-filter:blur(8px);transition:all .2s}"
      "#back-btn:hover{background:rgba(155,89,182,0.2);color:#fff}"
      "#status-pill{position:fixed;top:12px;right:100px;z-index:10;"
      "border-radius:20px;padding:6px 14px;font-size:11px;font-weight:700;"
      "letter-spacing:1px;backdrop-filter:blur(8px)}"
      ".armed{background:rgba(46,204,113,0.2);border:1px solid "
      "#2ecc71;color:#2ecc71}"
      ".disarmed{background:rgba(243,156,18,0.2);border:1px solid "
      "#f39c12;color:#f39c12}"
      ".alarm{background:rgba(231,76,60,0.3);border:1px solid "
      "#e74c3c;color:#e74c3c;animation:pulse-pill 0.8s infinite}"
      "@keyframes pulse-pill{0%,100%{opacity:1}50%{opacity:0.5}}"
      "</style></head><body>");

  // --- HTML Body ---
  server.sendContent(
      "<a href='/' id='back-btn'>← BACK</a>"
      "<div id='status-pill' class='disarmed'>DISARMED</div>"
      "<div id='hud'>"
      "<div class='hud-card'>"
      "<div class='hud-title'>Gait Disturbance</div>"
      "<div class='hud-val' id='score-val'>0.000</div>"
      "<div class='hud-sub'>Threshold: <span id='thresh-val'>0.85</span></div>"
      "</div>"
      "<div class='hud-card' id='ap-cards'></div>"
      "</div>"
      "<div id='legend'><div class='legend-card'>"
      "<div class='legend-item'><div class='legend-dot' "
      "style='background:#3498db'></div>AP Node (calm)</div>"
      "<div class='legend-item'><div class='legend-dot' "
      "style='background:#e74c3c'></div>AP Node (disturbed)</div>"
      "<div class='legend-item'><div class='legend-dot' "
      "style='background:#9b59b6'></div>Fresnel Zone</div>"
      "<div class='legend-item'><div class='legend-dot' "
      "style='background:rgba(231,76,60,0.5)'></div>Motion Cloud</div>"
      "</div></div>");

  // --- Three.js + OrbitControls from CDN ---
  server.sendContent("<script "
                     "src='https://cdnjs.cloudflare.com/ajax/libs/three.js/"
                     "r128/three.min.js'></script>"
                     "<script "
                     "src='https://cdn.jsdelivr.net/npm/three@0.128.0/examples/"
                     "js/controls/OrbitControls.min.js'></script>");

  // --- Main JavaScript (chunked for ESP32 RAM) ---
  // Part 1: Scene setup
  server.sendContent(
      "<script>"
      "const scene=new THREE.Scene();"
      "const camera=new "
      "THREE.PerspectiveCamera(60,innerWidth/innerHeight,0.1,100);"
      "camera.position.set(5,4,5);"
      "const renderer=new THREE.WebGLRenderer({antialias:true,alpha:true});"
      "renderer.setSize(innerWidth,innerHeight);"
      "renderer.setPixelRatio(Math.min(devicePixelRatio,2));"
      "renderer.setClearColor(0x0a0a0f);"
      "document.body.appendChild(renderer.domElement);"
      "const controls=new THREE.OrbitControls(camera,renderer.domElement);"
      "controls.enableDamping=true;controls.dampingFactor=0.08;"
      "controls.minDistance=2;controls.maxDistance=20;"
      "controls.target.set(0,1,0);"
      "window.addEventListener('resize',()=>{camera.aspect=innerWidth/"
      "innerHeight;"
      "camera.updateProjectionMatrix();renderer.setSize(innerWidth,innerHeight)"
      "});");

  // Part 2: Room + grid + lighting
  server.sendContent(
      "const roomW=6,roomD=5,roomH=3;"
      "const roomGeo=new THREE.BoxGeometry(roomW,roomH,roomD);"
      "const roomEdges=new THREE.EdgesGeometry(roomGeo);"
      "const roomLine=new THREE.LineSegments(roomEdges,"
      "new "
      "THREE.LineBasicMaterial({color:0x333355,transparent:true,opacity:0.4}));"
      "roomLine.position.y=roomH/2;scene.add(roomLine);"
      "const gridHelper=new THREE.GridHelper(8,16,0x222244,0x161630);"
      "scene.add(gridHelper);"
      "scene.add(new THREE.AmbientLight(0x334466,0.5));"
      "const pLight=new THREE.PointLight(0x9b59b6,1.5,15);"
      "pLight.position.set(0,4,0);scene.add(pLight);");

  // Part 3: ESP32 brain node at center
  server.sendContent(
      "const brainGeo=new THREE.OctahedronGeometry(0.15);"
      "const brainMat=new "
      "THREE.MeshPhongMaterial({color:0x2ecc71,emissive:0x2ecc71,"
      "emissiveIntensity:0.8});"
      "const brainNode=new THREE.Mesh(brainGeo,brainMat);"
      "brainNode.position.set(0,1,0);scene.add(brainNode);"
      // Brain glow ring
      "const brainRingGeo=new THREE.RingGeometry(0.2,0.25,32);"
      "const brainRingMat=new "
      "THREE.MeshBasicMaterial({color:0x2ecc71,transparent:true,opacity:0.3,"
      "side:THREE.DoubleSide});"
      "const brainRing=new THREE.Mesh(brainRingGeo,brainRingMat);"
      "brainRing.rotation.x=-Math.PI/"
      "2;brainRing.position.set(0,0.02,0);scene.add(brainRing);");

  // Part 4: AP node creation function + Fresnel zones
  server.sendContent(
      "const apNodes=[],apGlows=[],fresnelZones=[],apLabels=[];"
      "const apPositions=["
      "  new THREE.Vector3(2.5,1.5,2),"
      "  new THREE.Vector3(-2.5,2,1),"
      "  new THREE.Vector3(2,2.5,-2),"
      "  new THREE.Vector3(-2,1,-2),"
      "  new THREE.Vector3(0,2.8,0)"
      "];"
      "function createAPNode(idx){"
      "  const g=new THREE.SphereGeometry(0.12,16,16);"
      "  const m=new "
      "THREE.MeshPhongMaterial({color:0x3498db,emissive:0x3498db,"
      "emissiveIntensity:0.5});"
      "  const mesh=new THREE.Mesh(g,m);"
      "  mesh.position.copy(apPositions[idx%5]);"
      "  scene.add(mesh);apNodes.push(mesh);"
      // Glow halo
      "  const hg=new THREE.SphereGeometry(0.3,16,16);"
      "  const hm=new "
      "THREE.MeshBasicMaterial({color:0x3498db,transparent:true,opacity:0.15});"
      "  const halo=new THREE.Mesh(hg,hm);"
      "  halo.position.copy(apPositions[idx%5]);"
      "  scene.add(halo);apGlows.push(halo);"
      // Fresnel zone line to brain
      "  const pts=[apPositions[idx%5],new THREE.Vector3(0,1,0)];"
      "  const lineGeo=new THREE.BufferGeometry().setFromPoints(pts);"
      "  const lineMat=new "
      "THREE.LineBasicMaterial({color:0x9b59b6,transparent:true,opacity:0.2});"
      "  const line=new THREE.Line(lineGeo,lineMat);"
      "  scene.add(line);fresnelZones.push(line);"
      "}");

  // Part 5: Motion particle cloud
  server.sendContent(
      "const particleCount=200;"
      "const pGeo=new THREE.BufferGeometry();"
      "const pPositions=new Float32Array(particleCount*3);"
      "const pColors=new Float32Array(particleCount*3);"
      "for(let i=0;i<particleCount;i++){"
      "  pPositions[i*3]=(Math.random()-0.5)*2;"
      "  pPositions[i*3+1]=0.5+Math.random()*2;"
      "  pPositions[i*3+2]=(Math.random()-0.5)*2;"
      "  pColors[i*3]=0.9;pColors[i*3+1]=0.3;pColors[i*3+2]=0.2;"
      "}"
      "pGeo.setAttribute('position',new THREE.BufferAttribute(pPositions,3));"
      "pGeo.setAttribute('color',new THREE.BufferAttribute(pColors,3));"
      "const pMat=new "
      "THREE.PointsMaterial({size:0.06,transparent:true,opacity:0.0,"
      "vertexColors:true,blending:THREE.AdditiveBlending,depthWrite:false});"
      "const particles=new THREE.Points(pGeo,pMat);"
      "scene.add(particles);");

  // Part 6: Data fetching + update logic
  server.sendContent("let lastData=null,apCount=0,initialized=false;"
                     "async function fetchCSI(){"
                     "  try{"
                     "    const r=await fetch('/api/csi_data');"
                     "    lastData=await r.json();"
                     "    if(!initialized){initAPs(lastData);initialized=true;}"
                     "    updateScene(lastData);"
                     "  }catch(e){}"
                     "}"
                     "function initAPs(d){"
                     "  apCount=d.aps.length;"
                     "  for(let i=0;i<apCount;i++){createAPNode(i);}"
                     "  updateAPCards(d);"
                     "}"
                     "function lerpColor(a,b,t){"
                     "  const ar=(a>>16)&0xff,ag=(a>>8)&0xff,ab=a&0xff;"
                     "  const br=(b>>16)&0xff,bg=(b>>8)&0xff,bb=b&0xff;"
                     "  const rr=Math.round(ar+(br-ar)*t);"
                     "  const rg=Math.round(ag+(bg-ag)*t);"
                     "  const rb=Math.round(ab+(bb-ab)*t);"
                     "  return(rr<<16)|(rg<<8)|rb;"
                     "}");

  // Part 7: Scene update function
  server.sendContent(
      "function updateScene(d){"
      "  "
      "document.getElementById('score-val').textContent=d.gaitScore.toFixed(3);"
      "  "
      "document.getElementById('thresh-val').textContent=d.threshold.toFixed(3)"
      ";"
      "  const sv=document.getElementById('score-val');"
      "  const ratio=Math.min(d.gaitScore/d.threshold,1.5);"
      "  if(ratio>1)sv.style.color='#e74c3c';"
      "  else if(ratio>0.6)sv.style.color='#f39c12';"
      "  else sv.style.color='#2ecc71';"
      // Status pill
      "  const pill=document.getElementById('status-pill');"
      "  "
      "if(d.gaitScore>d.threshold&&d.armed){pill.className='alarm';pill."
      "textContent='ALARM';}"
      "  else if(d.armed){pill.className='armed';pill.textContent='ARMED';}"
      "  else{pill.className='disarmed';pill.textContent='DISARMED';}"
      // Update AP nodes
      "  let totalWeight=0;const center=new THREE.Vector3();"
      "  for(let i=0;i<d.aps.length&&i<apNodes.length;i++){"
      "    const s=d.aps[i].score;"
      "    const t=Math.min(s*3,1);"
      "    const col=lerpColor(0x3498db,0xe74c3c,t);"
      "    apNodes[i].material.color.setHex(col);"
      "    apNodes[i].material.emissive.setHex(col);"
      "    apNodes[i].material.emissiveIntensity=0.4+s*0.8;"
      "    const pulse=1+s*0.8;"
      "    apGlows[i].scale.setScalar(pulse);"
      "    apGlows[i].material.color.setHex(col);"
      "    apGlows[i].material.opacity=0.1+s*0.25;"
      "    fresnelZones[i].material.opacity=0.1+s*0.4;"
      "    "
      "fresnelZones[i].material.color.setHex(lerpColor(0x9b59b6,0xe74c3c,t));"
      "    const w=s*s;"
      "    center.add(apPositions[i%5].clone().multiplyScalar(w));"
      "    totalWeight+=w;"
      "  }"
      "  if(totalWeight>0.001)center.divideScalar(totalWeight);"
      "  else center.set(0,1,0);");

  // Part 8: Particle cloud update + AP cards
  server.sendContent(
      "  const maxScore=Math.max(...d.aps.map(a=>a.score),0.001);"
      "  particles.material.opacity=Math.min(maxScore*1.5,0.7);"
      "  const pos=particles.geometry.attributes.position.array;"
      "  const col=particles.geometry.attributes.color.array;"
      "  for(let i=0;i<particleCount;i++){"
      "    const ix=i*3;"
      "    pos[ix]+=(center.x-pos[ix])*0.03+(Math.random()-0.5)*0.08;"
      "    pos[ix+1]+=(center.y-pos[ix+1])*0.03+(Math.random()-0.5)*0.06;"
      "    pos[ix+2]+=(center.z-pos[ix+2])*0.03+(Math.random()-0.5)*0.08;"
      "    const intensity=maxScore;"
      "    col[ix]=0.2+intensity*0.7;"
      "    col[ix+1]=0.3*(1-intensity);"
      "    col[ix+2]=0.2*(1-intensity);"
      "  }"
      "  particles.geometry.attributes.position.needsUpdate=true;"
      "  particles.geometry.attributes.color.needsUpdate=true;"
      "  updateAPCards(d);"
      "}");

  // Part 9: AP info cards HTML
  server.sendContent(
      "function updateAPCards(d){"
      "  let h='<div class=\"hud-title\">AP Mesh ('+d.aps.length+')</div>';"
      "  d.aps.forEach((ap,i)=>{"
      "    const pct=Math.round(ap.score*100);"
      "    const "
      "barColor=ap.score>0.3?'#e74c3c':ap.score>0.1?'#f39c12':'#3498db';"
      "    h+='<div style=\"margin:6px 0;padding:4px 0;border-bottom:1px solid "
      "rgba(155,89,182,0.15)\">';"
      "    h+='<div "
      "style=\"display:flex;justify-content:space-between;font-size:11px\">';"
      "    h+='<span style=\"color:#9b59b6\">AP'+ap.id+'</span>';"
      "    h+='<span "
      "style=\"color:'+barColor+';font-weight:700\">'+pct+'%</span></div>';"
      "    if(ap.ch){"
      "      h+='<div class=\"bar-row\">';"
      "      const mx=Math.max(...ap.ch,0.1);"
      "      ap.ch.forEach(v=>{"
      "        const hPct=Math.round((v/mx)*100);"
      "        h+='<div class=\"bar\" "
      "style=\"height:'+hPct+'%;background:'+barColor+'\"></div>';"
      "      });"
      "      h+='</div>';"
      "    }"
      "    h+='</div>';"
      "  });"
      "  document.getElementById('ap-cards').innerHTML=h;"
      "}");

  // Part 10: Animation loop + start
  server.sendContent(
      "let t=0;"
      "function animate(){"
      "  requestAnimationFrame(animate);"
      "  t+=0.02;"
      "  brainNode.rotation.y=t;"
      "  brainRing.scale.setScalar(1+Math.sin(t*2)*0.15);"
      "  brainRing.material.opacity=0.2+Math.sin(t*3)*0.1;"
      "  if(lastData&&lastData.gaitScore>0.01){"
      "    pLight.intensity=1+lastData.gaitScore*2;"
      "    "
      "pLight.color.setHex(lerpColor(0x9b59b6,0xe74c3c,Math.min(lastData."
      "gaitScore*2,1)));"
      "  }"
      "  for(let i=0;i<apGlows.length;i++){"
      "    const s=apNodes[i]?1+Math.sin(t*3+i)*0.1:1;"
      "    apGlows[i].scale.setScalar(apGlows[i].scale.x*0.95+s*0.05);"
      "  }"
      "  controls.update();"
      "  renderer.render(scene,camera);"
      "}"
      "animate();"
      "setInterval(fetchCSI,200);"
      "fetchCSI();"
      "</script></body></html>");

  server.sendContent("");
}

inline void handleAddMac() {
  if (!requireAuth()) return;
  if (server.hasArg("new_mac")) {
    String macStr = server.arg("new_mac");
    macStr.trim();
    uint8_t mac[6];
    int values[6];
    if (6 == sscanf(macStr.c_str(), "%x:%x:%x:%x:%x:%x", &values[0], &values[1], &values[2], &values[3], &values[4], &values[5])) {
      for (int i = 0; i < 6; ++i) {
        mac[i] = (uint8_t)values[i];
      }
      addSensingAP(mac);
    }
  }
  server.sendHeader("Location", "/settings");
  server.send(302, "text/plain", "");
}

inline void handleDeleteMac() {
  if (!requireAuth()) return;
  if (server.hasArg("id")) {
    extern void removeSensingAP(int index);
    int id = server.arg("id").toInt();
    removeSensingAP(id);
  }
  server.sendHeader("Location", "/settings");
  server.send(302, "text/plain", "");
}

inline void handleDownloadLogs() {
  if (!requireAuth()) return;
  File f = LittleFS.open("/logs.txt", "r");
  if (!f) {
    server.send(404, "text/plain", "File not found");
    return;
  }
  server.sendHeader("Content-Type", "text/csv");
  server.sendHeader("Content-Disposition", "attachment; filename=logs.csv");
  server.streamFile(f, "text/csv");
  f.close();
}

inline void handleClearLogs() {
  if (!requireAuth()) return;
  LittleFS.remove("/logs.txt");
  for (int i=0; i<MAX_LOGS; i++) rfidLogs[i] = "";
  extern int logIndex;
  logIndex = 0;
  server.sendHeader("Location", "/logs");
  server.send(302, "text/plain", "");
}

inline void handleOTA() {
  if (!requireAuth()) return;
  String html = "<html><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width, initial-scale=1'>" + getStyles() + "</head><body>";
  html += "<h1>" + T("OTA Firmware Update", "Αναβάθμιση Υλικολογισμικού") + "</h1>";
  html += "<div style='background:#333; padding:20px; max-width:600px; margin:0 auto; border-radius:8px;'>";
  html += "<form method='POST' action='/update' enctype='multipart/form-data'>";
  html += "<input type='file' name='update' style='color:white;'><br><br>";
  html += "<input type='submit' class='btn btn-red' value='" + T("UPDATE", "ΑΝΑΒΑΘΜΙΣΗ") + "'>";
  html += "</form></div><br><a href='/' class='btn btn-gray'>" + T("BACK", "ΠΙΣΩ") + "</a></body></html>";
  server.send(200, "text/html", html);
}

inline void handleOTAUpdate() {
  if (!requireAuth()) return;
  server.sendHeader("Connection", "close");
  server.send(200, "text/plain", (Update.hasError()) ? "UPDATE FAILED" : "UPDATE SUCCESS! REBOOTING...");
  delay(1000);
  ESP.restart();
}

inline void handleOTAUpload() {
  if (!isWebAuthorized()) {
    Update.abort();
    return;
  }
  HTTPUpload& upload = server.upload();
  if (upload.status == UPLOAD_FILE_START) {
    Serial.printf("Update: %s\n", upload.filename.c_str());
    if (!Update.begin(UPDATE_SIZE_UNKNOWN)) {
      Update.printError(Serial);
    }
  } else if (upload.status == UPLOAD_FILE_WRITE) {
    // Verified check on the very first chunk: ESP32 image magic byte must be 0xE9
    if (Update.progress() == 0 && upload.currentSize > 0) {
      if (upload.buf[0] != 0xE9) {
        Serial.println("OTA Error: Invalid firmware magic byte (expected 0xE9). Aborting!");
        Update.abort();
        return;
      }
    }
    if (Update.write(upload.buf, upload.currentSize) != upload.currentSize) {
      Update.printError(Serial);
    }
  } else if (upload.status == UPLOAD_FILE_END) {
    if (Update.end(true)) {
      Serial.printf("Update Success: %u bytes\nRebooting...\n", upload.totalSize);
    } else {
      Update.printError(Serial);
    }
  } else if (upload.status == UPLOAD_FILE_ABORTED) {
    Update.abort();
    Serial.println("Update aborted");
  }
}

inline void setupWebHandlers() {
  server.on("/", HTTP_GET, handleRoot);
  server.on("/status_data", HTTP_GET, handleStatusData);
  server.on("/checkuid", HTTP_GET, handleCheckPendingUID);
  server.on("/resetwifi", HTTP_GET, handleResetWiFi);
  server.on("/reset_remote", HTTP_GET, handleResetRemote);
  server.on("/setlang", HTTP_GET, handleSetLang);
  server.on("/settings", HTTP_GET, handleSettings);
  server.on("/help", HTTP_GET, handleHelp);
  server.on("/alarm", HTTP_GET, handleWebStart);
  server.on("/stop", HTTP_GET, handleWebStop);
  server.on("/arm_mesh", HTTP_GET, handleArmMesh);
  server.on("/enroll", HTTP_GET, handleEnroll);
  server.on("/cancelenroll", HTTP_GET, handleCancelEnroll);
  server.on("/zones", HTTP_GET, handleZones);
  server.on("/logs", HTTP_GET, handleLogs);
  server.on("/cards", HTTP_GET, handleCards);
  server.on("/deletezone", HTTP_GET, handleDeleteZone);
  server.on("/deletecard", HTTP_GET, handleDeleteCard);
  server.on("/savezone", HTTP_POST, handleSaveZone);
  server.on("/savecard", HTTP_POST, handleSaveCard);
  server.on("/savesettings", HTTP_POST, handleSaveSettings);
  server.on("/add_mac", HTTP_POST, handleAddMac);
  server.on("/del_mac", HTTP_GET, handleDeleteMac);
  server.on("/set_sens", HTTP_GET, handleSetSens);
  server.on("/toggle_dev", HTTP_GET, handleToggleDev);
  server.on("/api/ir", HTTP_GET, handleIRCommand);
  server.on("/api/learn", HTTP_GET, handleIRLearnCmd);
  server.on("/api/learn_status", HTTP_GET, handleIRLearnCheck);
  server.on("/api/csi_data", HTTP_GET, handleCSIData);
  server.on("/radar", HTTP_GET, handleRadar);
  
  server.on("/downloadlogs", HTTP_GET, handleDownloadLogs);
  server.on("/clearlogs", HTTP_GET, handleClearLogs);
  server.on("/ota", HTTP_GET, handleOTA);
  server.on("/update", HTTP_POST, handleOTAUpdate, handleOTAUpload);

  // V2 Local Analytics & Offline Alarm Sound Studio
  server.on("/jamming", HTTP_GET, handleJammingPage);
  server.on("/sounds", HTTP_GET, handleSoundsPage);
  server.on("/api/toggle_sensor", HTTP_POST, handleToggleSensorApi);
  server.on("/api/rf_analytics", HTTP_GET, handleRfAnalyticsApi);
  server.on("/api/rf_scan", HTTP_GET, handleRfScanApi);
  server.on("/api/local_sounds", HTTP_GET, handleLocalSoundsListApi);
  server.on("/api/local_sounds/audio", HTTP_GET, handleLocalSoundAudioApi);
  server.on("/api/local_sounds/select", HTTP_POST, handleLocalSoundSelectApi);
  server.on("/api/local_sounds/delete", HTTP_POST, handleLocalSoundDeleteApi);
  server.on("/api/local_sounds/test", HTTP_POST, handleLocalSoundTestApi);
  server.on("/api/local_sounds/upload", HTTP_POST, handleLocalSoundUploadDone, handleLocalSoundUploadChunk);
}