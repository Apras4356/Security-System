# 🛡️ Ολοκληρωμένο Έξυπνο Σύστημα Ασφαλείας & Ραντάρ Wi-Fi CSI (V2)

<div align="center">

**Languages / Γλώσσες:**  
[🇬🇧 English](README.md) &nbsp;•&nbsp; [🇬🇷 Ελληνικά](README.el.md)

</div>

[![Version 2.0](https://img.shields.io/badge/Version-2.0-15803d.svg)](#τι-νέο-υπάρχει-στην-v2)
[![PlatformIO](https://img.shields.io/badge/PlatformIO-Supported-orange.svg)](https://platformio.org/)
[![Framework](https://img.shields.io/badge/Framework-Arduino-blue.svg)](https://www.arduino.cc/)
[![ESP32-S3](https://img.shields.io/badge/SoC-ESP32--S3-red.svg)](https://www.espressif.com/en/products/socs/esp32-s3)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

Ένα προηγμένο, αποκεντρωμένο σύστημα οικιακής ασφάλειας IoT βασισμένο σε μικροελεγκτές **ESP32**. Διαθέτει ανίχνευση κίνησης μέσω **Wi-Fi Channel State Information (CSI) Radar** (χωρίς κάμερες), **πολυεπίπεδη προστασία από Wi-Fi jamming**, εξωτερική μονάδα RFID χαμηλής κατανάλωσης μπαταρίας, κεντρική μονάδα Brain, **απομακρυσμένη διαδικτυακή πύλη V2 (PWA)** προσβάσιμη από παντού, και κόμβο σειρήνας Bluetooth A2DP μέγιστης έντασης με υποστήριξη πολλαπλών ήχων.

---

## 🆕 Τι Νέο Υπάρχει στην V2

* **Απομακρυσμένο Portal V2 (`web-portal/`):** Ελέγξτε το σύστημα από οπουδήποτε χωρίς port-forwarding στο router — δωρεάν φιλοξενία σε **Cloudflare Workers + D1**, ή αυτούσια μεταφορά σε **Raspberry Pi (Node.js 24 + `node:sqlite` / Docker)**. Περιλαμβάνει δίγλωσση (EL/EN) εγκαταστάσιμη εφαρμογή PWA σε αισθητική **Nordic Paper & Ink** με διακόπτη **Φωτεινού / Σκοτεινού Θέματος**.
* **Πολυεπίπεδη Ανίχνευση Wi-Fi Jamming:**
  1. *Ανιχνευτής Deauth / Disassoc Flood:* Παρακολουθεί σε promiscuous mode πακέτα διαχείρισης 802.11 στο Brain ESP32-S3 και ενεργοποιεί άμεσα συναγερμό σε μαζική επίθεση όταν είναι οπλισμένο.
  2. *Έλεγχος Ολικού RF Blackout (2.4 GHz):* Συνδυάζει την απώλεια Wi-Fi, την παύση του 1 Hz σήματος από τον κόμβο ραντάρ και γρήγορη σάρωση καναλιών ώστε να ξεχωρίζει το broadband jamming από μια απλή διακοπή router.
  3. *Cloud Dead-Man's-Switch Watchdog:* Αν το οπλισμένο Brain χάσει το σήμα του προς το portal, ο server στέλνει αυτόματα **ειδοποίηση Telegram** και ειδοποιεί ξανά μόλις επανέλθει.
  4. *Ενσύρματο Backup Buzzer:* Το Brain ενεργοποιεί αυτόματα το ενσύρματο buzzer (`BUZZER_PIN`) αν ηχεί συναγερμός ενώ το Bluetooth είναι εκτός σύνδεσης ή υπάρχει RF jamming.
* **Στούντιο Ήχων Σειρήνας & Προσαρμοσμένα Αρχεία:** 5 προεγκατεστημένες σειρήνες (συμπεριλαμβανομένης της αναβαθμισμένης V1 σειρήνας από 31.8% σε **98.9% κορυφή**, συμπιεσμένης από 1.75 MB σε **106.6 KB**) καθώς και ανέβασμα δικών σας ήχων με κοπή (≤30δ), μεγιστοποίηση έντασης 0 dBFS και επαληθευμένο με CRC32 συγχρονισμό **IMA-ADPCM (`SECA`)** στη μνήμη 2 MB LittleFS του Mouth.
* **Διόρθωση Μέγιστης Έντασης:** Το Mouth ESP32 χρησιμοποιεί πλέον `a2dp_source.set_volume(127)` (πραγματικό μέγιστο στην κλίμακα `0..127` της βιβλιοθήκης ESP32-A2DP αντί για `100`) σε συνδυασμό με ήχο 0 dBFS.

---

## 🏛️ Αρχιτεκτονική Συστήματος

```mermaid
flowchart TD
    subgraph Perimeter["Περιμετρική Είσοδος (Εξωτερικός Χώρος)"]
        OM["🚪 Εξωτερική Μονάδα<br/>(ESP32 + RC522 RFID + Αισθητήρας Αφής)"]
    end

    subgraph RadarMesh["Πλέγμα Ραντάρ Wi-Fi CSI"]
        AP["📡 Κόμβος Ραντάρ Access Point<br/>(20Hz CSI PING + 1Hz RADAR_HB)"]
    end

    subgraph CoreHub["Κεντρικός Κόμβος Ελέγχου"]
        Brain["🧠 Κεντρική Μονάδα Brain ESP32-S3<br/>- Τοπική Πύλη Ρυθμίσεων Υλικού<br/>- Ανάλυση Διαταραχών CSI<br/>- Προστασία Wi-Fi Jamming (Deauth + RF)<br/>- Ενσύρματο Backup Buzzer<br/>- Ζώνες RFID, Logs LittleFS & OTA"]
    end

    subgraph AudioOutput["Ηχητική Ειδοποίηση & Συναγερμός"]
        Mouth["🔊 Μονάδα Ήχου Mouth ESP32<br/>(BT A2DP 127/127 + 2MB LittleFS<br/>SECA IMA-ADPCM Σειρήνα)"]
        Speaker["📢 Εξωτερικό Ηχείο BT"]
    end

    subgraph RemotePortal["Απομακρυσμένο Portal V2 (web-portal/)"]
        Cloud["🌐 Hono Backend + Nordic PWA<br/>(Cloudflare Workers + D1 ή<br/>Raspberry Pi Docker + SQLite)<br/>- Καθημερινός Έλεγχος & Στούντιο Ήχων<br/>- Cloud Dead-Man's-Switch Watchdog"]
    end

    subgraph CloudSmartHome["Ειδοποιήσεις & Smart Home"]
        TG["📱 Telegram Bot"]
        WA["📲 CallMeBot (WhatsApp)"]
        GH["🏠 Google Home / SinricPro"]
    end

    OM -- "ESP-NOW (Προστασία Replay + Υπογραφή FNV-1a)" --> Brain
    AP -- "Διαταραχή Ραδιοκυμάτων 802.11 (CSI)" --> Brain
    AP -- "1Hz Σήμα Παρουσίας (UDP 8888)" --> Brain
    Brain -- "Υπογεγραμμένο UDP Heartbeat (8889)" --> AP
    Brain -- "115200 Baud UART (Serial2) + Συγχρονισμός SECA" --> Mouth
    Mouth -- "Ασύρματος Ήχος Bluetooth A2DP (127/127)" --> Speaker
    Brain -- "HTTPS / X-Device-Key (Κάθε 4δ)" --> Cloud
    Cloud -- "Ειδοποίηση Απώλειας Σήματος" --> TG
    Brain -- "HTTPS / TLS" --> TG
    Brain -- "HTTPS / TLS" --> WA
    Brain -- "WebSockets" --> GH
```

---

## ✨ Κύρια Χαρακτηριστικά

### 1. 🌐 Απομακρυσμένο Portal V2 (`web-portal/`)
* **Φορητή Αρχιτεκτονική:** Ένα ενιαίο TypeScript (**Hono**) backend + React/Vite SPA που τρέχει αυτούσια σε **Cloudflare Workers + D1 + Cron** (δωρεάν) ή σε **Node.js 24 + `node:sqlite` / Docker** σε Raspberry Pi χωρίς καμία αλλαγή κώδικα και χωρίς native C++ addons.
* **Δίγλωσσο PWA (Nordic Paper & Ink):** Εγκαταστάσιμο σε κινητά (EL/EN) με διακόπτη **Φωτεινού / Σκοτεινού Θέματος** (αποθηκεύεται σε `localStorage` χωρίς flash).
* **Αυτόνομοι Λογαριασμοί & Ρόλοι:** Κωδικοί κατακερματισμένοι με PBKDF2-SHA256 και HTTP-only session cookies, με ρόλους `admin` και `member` (μέλη οικογένειας).
* **Καθημερινός Έλεγχος & Παρακολούθηση:** Όπλιση, Αφόπλιση, Συναγερμός Πανικού, Διακοπή Σειρήνας, διακόπτες αισθητήρων (Laser, Καπνός MQ-2, Wi-Fi CSI, Προστασία Jamming), μπαταρία εξωτερικής μονάδας, κατάσταση BT & συγχρονισμού Mouth, σύνοψη CSI και ιστορικό συμβάντων με φίλτρα. Οι ρυθμίσεις υλικού (ζώνες, εκμάθηση IR, OTA, MAC κόμβων) παραμένουν αυστηρά στο τοπικό portal.
* **Στούντιο Ήχων Σειρήνας:** Προακρόαση, επιλογή και δοκιμή 5 προεπιλεγμένων δυνατών σειρήνων ή ανέβασμα δικών σας αρχείων MP3/WAV/M4A/OGG (κοπή ≤30δ, κανονικοποίηση 0 dBFS, συμπίεση `SECA` IMA-ADPCM ~11 KB/s στον browser).
* **Cloud Dead-Man's-Switch Watchdog:** Εντοπίζει αυτόματα πότε ένα οπλισμένο Brain χάνει σύνδεση, καταγράφει κρίσιμο συμβάν, στέλνει ειδοποίηση Telegram και ενημερώνει για την επαναφορά.

### 2. 🧠 Κεντρική Μονάδα (`firmware/brain-esp32-s3`)
* **Τοπική Πύλη Ρυθμίσεων:** Responsive περιβάλλον με **HTTP Basic Authentication** για Wi-Fi, σύνδεση με το Portal V2 (URL & `X-Device-Key`), ζώνες, κάρτες RFID, εκμάθηση IR, κόμβους ραντάρ και επαληθευμένο OTA.
* **Προστασία Wi-Fi Jamming (`JammingManager`):** Ανίχνευση Deauth/Disassoc flood + έλεγχος RF blackout 2.4 GHz και αυτόματο ενσύρματο buzzer backup όταν το BT δεν είναι συνδεδεμένο ή υπάρχει παρεμβολή.
* **Συγχρονισμός Cloud V2 (`CloudManager`):** Μοιράζεται το task TLS (`telegramLoop`), στέλνει τηλεμετρία κάθε 4δ, εκτελεί απομακρυσμένες εντολές και κατεβάζει/μεταφέρει τον επιλεγμένο ήχο `SECA` στο Mouth μέσω `Serial2`.
* **Ραντάρ Wi-Fi CSI, Ζώνες, Χρονοπρογραμματισμός & OTA:** Διατηρεί πλήρως όλες τις δυνατότητες V1 (CSI ανίχνευση κίνησης, ζώνες ρελέ, πρόγραμμα όπλισης, κυκλικά logs 1 MB σε LittleFS, επαλήθευση OTA `0xE9`, Telegram, CallMeBot, SinricPro).

### 3. 🚪 Εξωτερική Μονάδα (`firmware/outside-module`)
* **Εξαιρετικά Χαμηλή Κατανάλωση:** Deep sleep με άμεση αφύπνιση μέσω αισθητήρα αφής (`TTP223B`).
* **Προστασία Replay & Υπογραφή FNV-1a:** Αυστηρά μονότονος μετρητής σε **NVS** και αυτόματη σύζευξη/κλείδωμα MAC με το Brain.

### 4. 📡 Κόμβος Ραντάρ (`firmware/access-point-radar`)
* Εκπέμπει πακέτα 20 Hz CSI όσο είναι οπλισμένο και μπαίνει σε αναμονή όταν αφοπλίζεται.
* Στέλνει ελαφρύ σήμα παρουσίας 1 Hz (`RADAR_HB:<token>`) ακόμα και αφοπλισμένο ώστε το Brain να ανιχνεύει απώλεια κόμβου από RF jamming.
* Διαθέτει αυτόματο μηχανισμό επανασύνδεσης Wi-Fi.

### 5. 🔊 Κόμβος Ήχου / Σειρήνας (`firmware/mouth-esp32`)
* **Μέγιστη Ένταση Bluetooth A2DP:** Χρησιμοποιεί `a2dp_source.set_volume(127)` σε κάθε εκκίνηση και επανασύνδεση.
* **Αποκωδικοποιητής `SECA` IMA-ADPCM:** Παίζει αρχεία 22.05 kHz mono από **partition 2 MB LittleFS** (`partitions_mouth_v2.csv`), με γραμμικό upsampling 2x σε 44.1 kHz stereo μέσω ring buffer 8 KB.
* **Ενσωματωμένο Fallback & Ασφαλής Συγχρονισμός:** Περιέχει ενσωματωμένη την αναβαθμισμένη V1 σειρήνα (`default_siren_adpcm.h`, 98.9% κορυφή). Υποστηρίζει `Serial2` στα `115200` baud με εντολή `P` (δοκιμή ηχείου 4δ), αναφορές `Q`/`ST:` και ατομικό ανέβασμα `U:`/`D:`/`E` με έλεγχο CRC32 (διακόπτεται άμεσα σε συναγερμό `A` και αποτρέπει επανεκκίνηση κατά τη μεταφορά).

---

## 📁 Δομή Αποθετηρίου (Repository)

```text
Security-System/
├── web-portal/                    # Φορητό Απομακρυσμένο Portal V2 (Hono + React PWA)
│   ├── src/client/                # Δίγλωσσο PWA Nordic Paper & Ink + Στούντιο Ήχων
│   ├── src/server/                # API για Cloudflare Workers (D1) & Node 24 (node:sqlite)
│   ├── src/shared/                # Κοινός codec SECA IMA-ADPCM, CRC32 & τύποι δεδομένων
│   ├── scripts/                   # Script δημιουργίας & ενίσχυσης προεπιλεγμένων ήχων
│   ├── test/                      # Δοκιμές codec & end-to-end API/watchdog
│   ├── wrangler.toml              # Ρυθμίσεις Cloudflare Workers + D1 + Cron
│   ├── Dockerfile                 # Εικόνα container για Raspberry Pi
│   └── docker-compose.yml         # Docker Compose (+ προαιρετικό cloudflared)
├── android-app/                   # Native Kotlin/Compose Android Companion App
│   └── README.md                  # Οδηγίες κατασκευής & ρύθμισης κινητού
├── firmware/
│   ├── brain-esp32-s3/            # Κεντρικός ελεγκτής, Jamming Shield & Cloud Sync (ESP32-S3)
│   ├── outside-module/            # Εξωτερική μονάδα RFID με μπαταρία (ESP32 DevKit)
│   ├── access-point-radar/        # Κόμβος ραντάρ Wi-Fi CSI & παρουσίας (ESP32 Dev Module)
│   └── mouth-esp32/               # Σειρήνα BT A2DP μέγιστης έντασης LittleFS ADPCM
├── hardware/
│   ├── 3d-models/                 # 3D εκτυπώσιμα κουτιά (STL, 3MF, FreeCAD)
│   ├── pcb/                       # Σχεδιαγράμματα PCB και αρχεία KiCad
│   └── pinouts/                   # Διαγράμματα συνδεσμολογίας και ακροδεκτών
├── docs/                          # Τεκμηρίωση, παρουσιάσεις και εικόνες
├── security-system.code-workspace # Αρχείο χώρου εργασίας VS Code Multi-Root
├── .gitignore                     # Κανόνες αποκλεισμού αρχείων κατασκευής & κλειδιών
└── README.md                      # Τεκμηρίωση έργου
```

---

## 🚀 Οδηγός Εγκατάστασης & Εκκίνησης

### Προαπαιτούμενα
* [PlatformIO IDE](https://platformio.org/) (για VS Code) ή PlatformIO CLI.
* [Node.js](https://nodejs.org/) `>= 22.5` (για κατασκευή/εκτέλεση του `web-portal/`).
* Git.

### 1. Κλωνοποίηση του Αποθετηρίου
```bash
git clone https://github.com/Apras4356/Security-System.git
cd Security-System
```

### 2. Ανάπτυξη του Απομακρυσμένου Portal V2
Ακολουθήστε τις οδηγίες στο [web-portal/README.md](web-portal/README.md) για δωρεάν ανάπτυξη σε **Cloudflare Workers + D1** ή σε **Raspberry Pi με Docker**. Ολοκληρώστε την αρχική ρύθμιση και αντιγράψτε το κλειδί **`secv2_...` Device API Key**.

### 3. Ρύθμιση Μυστικών Κλειδιών
Πριν τον προγραμματισμό των πλακετών, ορίστε τα δικά σας κρυπτογραφικά κλειδιά στα `firmware/brain-esp32-s3/include/Config.h`, `firmware/outside-module/src/main.cpp` και `firmware/access-point-radar/src/main.cpp`:

```cpp
#define RADAR_UDP_TOKEN "Το_Δικό_Σας_Μυστικό_Κλειδί_Ραντάρ"
#define ESPNOW_SECRET_KEY "Το_Δικό_Σας_Μυστικό_Κλειδί_ESPNow"
```

### 4. Μεταγλώττιση και Προγραμματισμός (Flashing)
> **Σημαντικό:** Προγραμματίστε **Brain** και **Mouth** μαζί στην V2, καθώς η επικοινωνία `Serial2` αναβαθμίστηκε από `9600` σε `115200` baud.

```bash
# Προγραμματισμός Brain
pio run -d firmware/brain-esp32-s3 -t upload

# Προγραμματισμός Mouth Siren (νέο 2MB LittleFS partition)
pio run -d firmware/mouth-esp32 -t upload

# Προγραμματισμός Radar Node
pio run -d firmware/access-point-radar -t upload

# Προγραμματισμός Outside Module (αμετάβλητο στην V2)
pio run -d firmware/outside-module -t upload
```

### 5. Σύζευξη του Brain με το Portal V2
Ανοίξτε `http://<brain-ip>/settings` στο τοπικό σας δίκτυο, πηγαίνετε στην ενότητα **Απομακρυσμένο Portal V2**, επικολλήστε το URL του portal και το κλειδί `secv2_...`, βεβαιωθείτε ότι είναι ενεργή η **Προστασία Wi-Fi Jamming** και πατήστε **ΑΠΟΘΗΚΕΥΣΗ & ΕΠΑΝΕΚΚΙΝΗΣΗ**.

---

## 🔒 Βέλτιστες Πρακτικές Ασφαλείας

1. **Αρχική Σύνδεση Wi-Fi:** Κατά την πρώτη εκκίνηση, το Brain δημιουργεί το δίκτυο `SecuritySystem-Setup` (κωδικός: `SecuredESP32Setup!`).
2. **Αλλαγή Προεπιλεγμένων Κωδικών:** Οι προεπιλεγμένοι τοπικοί κωδικοί είναι `admin` / `admin`. Αλλάξτε τους άμεσα στο `http://<brain-ip>/settings`.
3. **Κατακερματισμένα Κλειδιά & Λογαριασμοί:** Το Portal V2 αποθηκεύει μόνο SHA-256 hash του `X-Device-Key` (με δυνατότητα αλλαγής ανά πάσα στιγμή) και PBKDF2-SHA256 για τους κωδικούς χρηστών με HTTP-only cookies.
4. **Περιορισμένη Απομακρυσμένη Επιφάνεια:** Κρίσιμες ρυθμίσεις υλικού (ζώνες, εκμάθηση IR, OTA, κόμβοι mesh) παραμένουν αυστηρά στο τοπικό ESP32 portal.
5. **Απόκρυψη Tokens & Επαλήθευση OTA:** Τα μυστικά tokens εμφανίζονται κρυμμένα και διατηρούνται αν μείνουν κενά κατά την αποθήκευση. Το OTA επαληθεύει το magic byte (`0xE9`).

---

## 📄 Άδεια Χρήσης
Το έργο διατίθεται ως λογισμικό ανοιχτού κώδικα υπό την άδεια [MIT License](LICENSE).
