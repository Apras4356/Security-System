# 🛡️ Integrated Smart Security & Wi-Fi CSI Radar System (V2)

<div align="center">

**Languages / Γλώσσες:**  
[🇬🇧 English](README.md) &nbsp;•&nbsp; [🇬🇷 Ελληνικά](README.el.md)

</div>

[![Version 2.0](https://img.shields.io/badge/Version-2.0-15803d.svg)](#whats-new-in-v2)
[![PlatformIO](https://img.shields.io/badge/PlatformIO-Supported-orange.svg)](https://platformio.org/)
[![Framework](https://img.shields.io/badge/Framework-Arduino-blue.svg)](https://www.arduino.cc/)
[![ESP32-S3](https://img.shields.io/badge/SoC-ESP32--S3-red.svg)](https://www.espressif.com/en/products/socs/esp32-s3)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

An advanced, decentralized IoT home security system powered by **ESP32** microcontrollers. Features physical **Wi-Fi Channel State Information (CSI) radar detection**, **layered Wi-Fi jamming protection**, an ultra-low-power battery-operated outside RFID keypad, a central web-enabled Brain controller, a **remote anywhere-accessible V2 PWA portal**, and a full-volume multi-sound Bluetooth A2DP siren node.

---

## 🆕 What's New in V2

* **Remote V2 Web Portal (`web-portal/`):** Access and control your system from anywhere with zero router port-forwarding — deploy always-free on **Cloudflare Workers + D1**, or self-host identically on a **Raspberry Pi (Node.js 24 + `node:sqlite` / Docker)**. Features the **Nordic Paper & Ink** bilingual (EN/EL) installable PWA with a persistent **Light / Warm Dark Mode** toggle.
* **Layered Wi-Fi Jamming Detection:**
  1. *Deauth / Disassoc Flood Monitor:* Promiscuous 802.11 management-frame detector on the Brain ESP32-S3 triggers immediately when spoofed deauth frames flood while armed.
  2. *2.4 GHz RF Blackout Heuristic:* Correlates Wi-Fi loss, 1 Hz Radar Node heartbeat starvation, and a quick channel scan to catch broadband RF jammers while avoiding false alarms from ordinary router outages.
  3. *Cloud Dead-Man's-Switch Watchdog:* If an armed Brain loses its cloud heartbeat, the V2 portal automatically dispatches a **Telegram alert** and notifies recovery when back online.
  4. *Jam-Proof Wired Backup:* Brain automatically pulses its wired `BUZZER_PIN` if an alarm triggers while Bluetooth is disconnected or 2.4 GHz is jammed.
* **Alarm Sound Studio & Custom Uploads:** 5 built-in sirens (including the remastered original V1 siren boosted from 31.8% to **98.9% peak** and shrunk from 1.75 MB to **106.6 KB**) plus browser-side upload, visual trimming (≤30s), 0 dBFS loudness mastering, and CRC32-verified **IMA-ADPCM (`SECA`)** sync to Mouth's 2 MB LittleFS flash.
* **True Maximum Volume Fix:** Mouth ESP32 now drives `a2dp_source.set_volume(127)` (true max on ESP32-A2DP's `0..127` scale instead of `100`) combined with 0 dBFS soft-limited mastered audio.

---

## 🏛️ System Architecture

```mermaid
flowchart TD
    subgraph Perimeter["Perimeter Entry (Outside)"]
        OM["🚪 Outside Module<br/>(ESP32 + RC522 RFID + Touch)"]
    end

    subgraph RadarMesh["Wi-Fi CSI Radar Mesh"]
        AP["📡 Radar Access Point Node<br/>(20Hz CSI PING + 1Hz RADAR_HB)"]
    end

    subgraph CoreHub["Central Hub & Control"]
        Brain["🧠 Brain ESP32-S3<br/>- Local Hardware Setup Portal<br/>- CSI Disturbance Analysis<br/>- Wi-Fi Jamming Shield (Deauth + RF)<br/>- Wired Buzzer Backup<br/>- RFID Access & Zone Control<br/>- LittleFS Event Logs & Verified OTA"]
    end

    subgraph AudioOutput["Alarm & Annunciation"]
        Mouth["🔊 Mouth ESP32<br/>(BT A2DP 127/127 + 2MB LittleFS<br/>SECA IMA-ADPCM Siren Player)"]
        Speaker["📢 External BT Speaker"]
    end

    subgraph RemotePortal["Remote V2 Portal (web-portal/)"]
        Cloud["🌐 Hono Backend + Nordic PWA<br/>(Cloudflare Workers + D1 or<br/>Raspberry Pi Docker + SQLite)<br/>- Daily Control & Sound Studio<br/>- Cloud Dead-Man's-Switch Watchdog"]
    end

    subgraph CloudSmartHome["Notifications & Smart Home"]
        TG["📱 Telegram Bot"]
        WA["📲 CallMeBot (WhatsApp)"]
        GH["🏠 Google Home / SinricPro"]
    end

    OM -- "ESP-NOW (Replay-Protected + FNV-1a Signed)" --> Brain
    AP -- "802.11 RF Wave Disturbance (CSI)" --> Brain
    AP -- "1Hz Presence Heartbeat (UDP 8888)" --> Brain
    Brain -- "Signed UDP Heartbeat (8889)" --> AP
    Brain -- "115200 Baud UART (Serial2) + SECA Sync" --> Mouth
    Mouth -- "A2DP Bluetooth Audio (127/127)" --> Speaker
    Brain -- "HTTPS / X-Device-Key (4s Sync)" --> Cloud
    Cloud -- "Telegram Offline Alert" --> TG
    Brain -- "HTTPS / TLS" --> TG
    Brain -- "HTTPS / TLS" --> WA
    Brain -- "WebSockets" --> GH
```

---

## ✨ Key Features

### 1. 🌐 Remote V2 Web Portal (`web-portal/`)
* **Portable Architecture:** Single TypeScript (**Hono**) backend + React/Vite SPA running identically on **Cloudflare Workers + D1 + Cron** (always-free) or **Node.js 24 + built-in `node:sqlite` / Docker** on a Raspberry Pi with zero code rewrites and zero native C++ addons.
* **Nordic Paper & Ink Bilingual PWA:** Installable English / Greek mobile-friendly web app with a persistent **Light / Warm Dark Mode** toggle (`localStorage`, zero-flash load).
* **Self-Contained Accounts & RBAC:** PBKDF2-SHA256 hashed passwords with HTTP-only session cookies; `admin` and `member` (family) roles.
* **Focused Daily Control:** Arm, Disarm, Panic Alarm, Stop Alarm, live sensor toggles (Laser, Smoke MQ-2, Wi-Fi CSI, Jamming Protection), outside battery readout, Mouth BT & sync status, summary CSI meter, and filterable event logs. Privileged hardware setup (zones, IR learning, OTA, mesh APs) stays strictly on the local ESP32 portal.
* **Alarm Sound Studio:** Preview, select, and speaker-test 5 built-in mastered sirens or upload custom MP3/WAV/M4A/OGG clips (trimmed ≤30s, normalized to 0 dBFS, compressed to `SECA` IMA-ADPCM ~11 KB/s in the browser).
* **Cloud Dead-Man's-Switch Watchdog:** Periodic check detects when an armed Brain goes silent, logs a critical event, dispatches a Telegram alert, and reports recovery when heartbeats resume.

### 2. 🧠 Central Hub (`firmware/brain-esp32-s3`)
* **Local Setup Portal:** Responsive administrative interface protected by **HTTP Basic Authentication** for Wi-Fi, V2 Cloud Portal URL & `X-Device-Key`, zones, RFID cards, IR learning, radar AP MACs, and verified OTA.
* **Wi-Fi Jamming Shield (`JammingManager`):** Promiscuous management-frame Deauth/Disassoc flood detector + 2.4 GHz RF blackout heuristic, plus automatic jam-proof wired buzzer fallback when BT is offline or RF is jammed.
* **V2 Cloud Sync (`CloudManager`):** Shares the TLS task (`telegramLoop`), syncs telemetry every 4s, executes/acks remote commands, and downloads + streams selected `SECA` alarm clips to Mouth over mutex-guarded `Serial2`.
* **Wi-Fi CSI Radar:** Analyzes RF wave variances (subcarrier amplitude fluctuations) from radar nodes to detect moving intruders without cameras.
* **Access Zone Management & Scheduler:** Multiple relay zones, master RFID enrollment, access cards, and automated arm/disarm schedules.
* **Persistent LittleFS Logs & Verified OTA:** Rotating 1 MB flash log and `0xE9` magic-byte verified firmware updates.
* **Multi-Channel Alerts:** Telegram, WhatsApp (CallMeBot), Google Home / SinricPro, and local RGB indicators.

### 3. 🚪 Outside Module (`firmware/outside-module`)
* **Ultra-Low Power:** Wakes from deep sleep instantly when touching the capacitive pad (`TTP223B`).
* **Replay Protection & Signing:** Monotonic counter persisted in **NVS** with FNV-1a cryptographic signing over UID, counter, and pre-shared key.
* **Auto-Pairing:** Locks the Brain to its MAC address on first authorized scan.

### 4. 📡 Radar Node (`firmware/access-point-radar`)
* Emits high-frequency (20 Hz) synchronized Wi-Fi packets when armed and enters low-power standby when disarmed.
* Broadcasts a lightweight 1 Hz presence heartbeat (`RADAR_HB:<token>`) even while disarmed so Brain tracks `radarOnline` and detects RF starvation during jamming.
* Automatic Wi-Fi reconnect guard if disconnected for more than 15s.

### 5. 🔊 Mouth ESP32 (`firmware/mouth-esp32`)
* **Full-Volume A2DP Output:** Drives `a2dp_source.set_volume(127)` on boot, start, and every reconnect for maximum loudness.
* **Multi-Sound `SECA` IMA-ADPCM Engine:** Decodes 22.05 kHz mono ADPCM from a **2 MB LittleFS partition** (`partitions_mouth_v2.csv`) with 2x linear interpolation upsampling (44.1 kHz stereo) via an 8 KB ring buffer so the BT callback never blocks on flash.
* **Fallback & Safe Sync:** Includes an embedded remastered V1 fallback siren (`default_siren_adpcm.h`, 98.9% peak). Supports `115200` baud `Serial2` commands including `P` (4s speaker test), `Q`/`ST:` status reports, and CRC32-verified atomic `U:`/`D:`/`E` uploads (aborting immediately on emergency alarm `A` and guarding against mid-upload reboots).

---

## 📁 Repository Structure

```text
Security-System/
├── web-portal/                    # Portable V2 Remote Portal (Hono + React PWA)
│   ├── src/client/                # Nordic Paper & Ink bilingual PWA + Sound Studio
│   ├── src/server/                # Cloudflare Workers (D1) & Node 24 (node:sqlite) API
│   ├── src/shared/                # Shared SECA IMA-ADPCM codec, CRC32 & DTO types
│   ├── scripts/                   # Default siren remastering/generator script
│   ├── test/                      # Codec & end-to-end API/watchdog tests
│   ├── wrangler.toml              # Cloudflare Workers + D1 + Cron config
│   ├── Dockerfile                 # Raspberry Pi / self-hosting container image
│   └── docker-compose.yml         # Self-hosted compose (+ optional cloudflared)
├── android-app/                   # Native Kotlin/Compose Android Companion App
│   └── README.md                  # Build instructions & phone setup guide
├── firmware/
│   ├── brain-esp32-s3/            # Central hub, Jamming Shield & Cloud Sync (ESP32-S3)
│   ├── outside-module/            # RFID battery node (ESP32 DevKit)
│   ├── access-point-radar/        # Wi-Fi CSI sensing & presence node (ESP32 Dev Module)
│   └── mouth-esp32/               # Full-volume LittleFS ADPCM BT siren (ESP32 DevKit)
├── hardware/
│   ├── 3d-models/                 # 3D printable enclosures (STL, 3MF, FreeCAD)
│   ├── pcb/                       # Custom PCB schematics and Gerber files
│   └── pinouts/                   # Hardware wiring and pinout diagrams
├── docs/                          # Presentation decks, documentation, and assets
├── security-system.code-workspace # VS Code multi-root workspace file
├── .gitignore                     # Git ignore rules for build artifacts & tokens
└── README.md                      # Project documentation
```

---

## 🚀 Getting Started

### Prerequisites
* [PlatformIO IDE](https://platformio.org/) (for VS Code) or the PlatformIO CLI.
* [Node.js](https://nodejs.org/) `>= 22.5` (for running/building `web-portal/`).
* Git.

### 1. Clone the Repository
```bash
git clone https://github.com/Apras4356/Security-System.git
cd Security-System
```

### 2. Deploy the Remote V2 Web Portal
Follow [web-portal/README.md](web-portal/README.md) to deploy always-free on **Cloudflare Workers + D1** or self-host on a **Raspberry Pi with Docker**. Open the portal once to complete the first-run setup wizard and copy your generated **`secv2_...` Device API Key**.

### 3. Configure Pre-Shared Keys
Before flashing hardware, customize your secret keys in `firmware/brain-esp32-s3/include/Config.h`, `firmware/outside-module/src/main.cpp`, and `firmware/access-point-radar/src/main.cpp`:

```cpp
#define RADAR_UDP_TOKEN "Your_Custom_Radar_Secret_Token"
#define ESPNOW_SECRET_KEY "Your_Custom_ESPNow_Secret_Key"
```

### 4. Build and Flash
> **Important:** Flash **Brain** and **Mouth** together in V2 — their `Serial2` link is upgraded from `9600` to `115200` baud.

```bash
# Build & flash Brain
pio run -d firmware/brain-esp32-s3 -t upload

# Build & flash Mouth Siren (includes new 2MB LittleFS partition)
pio run -d firmware/mouth-esp32 -t upload

# Build & flash Radar Node
pio run -d firmware/access-point-radar -t upload

# Build & flash Outside Module (unchanged in V2)
pio run -d firmware/outside-module -t upload
```

### 5. Pair Brain with the V2 Portal
Open `http://<brain-ip>/settings` on your local network, scroll to **Remote V2 Cloud Portal**, paste your portal URL and `secv2_...` Device API Key, ensure **Enable Wi-Fi Jamming Protection** is checked, and click **SAVE & RESTART**. Your Brain will begin syncing heartbeats and downloading your active alarm sound to Mouth automatically.

---

## 🔒 Security Best Practices

1. **Initial Setup:** On first boot, the Brain creates a setup access point `SecuritySystem-Setup` (password: `SecuredESP32Setup!`). Connect to it to enter your home Wi-Fi credentials.
2. **Change Default Local Credentials:** Default local portal credentials are `admin` / `admin`. Immediately set a strong username and password at `http://<brain-ip>/settings`.
3. **Hashed Device Key & Accounts:** The V2 portal stores only SHA-256 hashes of the Brain's `X-Device-Key` (rotatable anytime from Settings) and PBKDF2-SHA256 password hashes with HTTP-only session cookies.
4. **Minimized Remote Attack Surface:** Privileged hardware operations (zones, IR learning, OTA firmware updates, mesh AP MACs) stay strictly on the local ESP32 portal.
5. **Secret Masking & OTA Verification:** API tokens (Telegram, Sinric, V2 Device Key) are masked in the UI and preserved if left blank on save. OTA verifies the ESP32 image magic byte (`0xE9`) before flashing.

---

## 📄 License
This project is open-source and released under the [MIT License](LICENSE).
