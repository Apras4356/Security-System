# 📱 Security System V2 — Android Companion App

A native **Kotlin + Jetpack Compose** companion app (`com.securitysystem.v2`) built on top of the existing **Brain ESP32-S3 local API** and **Remote V2 Cloud Portal (`web-portal/`)** with zero firmware or backend changes required.

## Native Android Capabilities

1. **DND-Bypass Critical Alarm Screen & Siren** — Background foreground-service guard monitors your hub and wakes the lock screen with a full-screen high-contrast emergency UI + `USAGE_ALARM` siren and vibration when an alarm, Wi-Fi jamming attack, or armed hub loss occurs (includes a built-in **Test DND-Bypass Alarm Screen** button in Settings).
2. **Auto LAN ↔ Cloud Switching** — Connects directly to the Brain ESP32-S3 over home Wi-Fi (`http://<ip>/status_data`) for instant latency, IR remote control, live RF spectrum analytics, and 2.4 GHz channel scanning; automatically falls back to the remote V2 Cloud Portal when away or if LAN is unreachable, and auto-discovers the Brain's local IP from cloud heartbeats.
3. **1-Tap Home-Screen Widget** — Live Nordic-styled status card (`ARMED` / `DISARMED` / `ALARM` / `OFFLINE` + `LAN`/`CLOUD` badge + gate battery %) with **Arm**, **Disarm** (biometric-gated when enabled), and **Refresh** buttons.
4. **Biometric / Device Credential Unlock** — `BiometricPrompt` (fingerprint / face / PIN) protection for **Disarm**, **Stop Alarm**, and optional **Panic**.
5. **Geofencing & Home Wi-Fi Auto-Arm / Disarm** — Configure your Home Wi-Fi SSID and/or GPS Geofence radius with safe **"Ask via Notification" (default)** action buttons or **"Auto-Execute"** mode.

## In-App Tools & Sound Studio

- Switch active sirens and run 4s speaker tests natively from the **Sounds** tab.
- Tap **Open Sound Studio** to open the full waveform trimmer (≤30s), loudness masterer, and ADPCM uploader inside an authenticated WebView (with native file-picker support).
- Jump straight to the local Brain's **3D CSI `/radar`**, **RF `/jamming` workbench**, **`/cards`**, **`/zones`**, **`/settings`**, and **`/ota`** from the **Activity → RF & Local Tools** tab.

## Build & Install

### Local CLI Build (Windows PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android-app
.\gradlew.bat testDebugUnitTest assembleDebug
```
The installable APK is written to:
`android-app/app/build/outputs/apk/debug/app-debug.apk`

### Cloud Build (GitHub Actions)
Every push modifying `android-app/**` runs `.github/workflows/android-apk.yml` and attaches **`SecuritySystemV2-debug-apk`** as a downloadable build artifact.

## First-Time Phone Setup
1. Install `app-debug.apk` and open **Security System V2**.
2. Go to **Settings → Connections** and enter:
   - Your **Local Brain IP** (e.g. `192.168.1.50`) and Basic Auth credentials (default `admin` / `admin`), **and/or**
   - Your **Remote V2 Cloud Portal URL** and sign in.
3. In **Settings → Background Guard**, grant **Notifications**, **Allow DND Override**, and **Ignore Battery Optimizations**.
4. Tap **Test DND-Bypass Alarm Screen** to confirm lock-screen wake and siren playback.
5. Long-press your home screen → **Widgets → Security System Control** to add the 1-tap widget.
