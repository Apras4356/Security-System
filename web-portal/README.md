# Security System V2 — Portable Web Portal

Always-free **Cloudflare Workers + D1** remote control portal for your ESP32 Security & Wi-Fi CSI Radar System — designed to move identically to a **Raspberry Pi (Node.js 24 + built-in `node:sqlite` / Docker)** later with zero code rewrites.

## Features
- **Bilingual PWA (EN / EL)** installable on iOS & Android with **Nordic Paper & Ink** styling and a persistent **Light / Warm Dark Mode** toggle (`localStorage`, zero-flash load)
- **Self-contained auth** with `admin` & `member` (family) roles, PBKDF2-SHA256 password hashing, and HTTP-only session cookies
- **Daily monitoring & control**: Arm, Disarm, Panic Alarm, Stop Alarm, sensor toggles (Laser, Smoke MQ-2, Wi-Fi CSI, Jamming Protection), outside battery, Mouth BT status, summary CSI meter, and filterable event logs
- **Cloud Dead-Man's Switch Watchdog**: Automatically alerts via Telegram if an **armed** Brain stops sending heartbeats (Wi-Fi jam, internet cut, or power loss)
- **Alarm Sound Studio**: 5 built-in 0 dBFS mastered sirens (including your remastered V1 siren boosted from 31.8% to 98.9% peak!) + custom audio upload, visual trim (up to 30s), browser-side loudness mastering, and `SECA` IMA-ADPCM compression (~11 KB/s)

---

## Local Development

```bash
cd web-portal
npm install
npm run generate:sounds   # Regenerates builtin-sounds.ts from firmware/mouth-esp32/src/seinagermos.h
npm run build             # Builds client (dist/public) + server (dist/server)
npm start                 # Starts Node 24 server at http://localhost:8787
```

---

## Option A: Deploy Always-Free on Cloudflare Workers + D1

1. Log in to Cloudflare:
   ```bash
   npx wrangler login
   ```
2. Create a free D1 database:
   ```bash
   npx wrangler d1 create security-system-v2
   ```
3. Paste the returned `database_id` into `wrangler.toml`.
4. Build and deploy:
   ```bash
   npm run build
   npx wrangler deploy
   ```
5. Open your `https://*.workers.dev` URL to complete the first-run setup wizard and copy the **Brain Device API Key**.

The database schema and all 5 remastered built-in sirens bootstrap automatically on first request! The dead-man's-switch watchdog runs every minute via Cloudflare Cron (`* * * * *`).

---

## Option B: Self-Host on a Raspberry Pi (Docker)

```bash
cd web-portal
docker compose up -d --build
```

The portal listens on `http://<pi-ip>:8787` and stores SQLite data persistently in `./data/security-v2.sqlite`. To access it securely from anywhere with zero router port forwarding, uncomment the `cloudflared` tunnel sidecar in `docker-compose.yml` and provide `CLOUDFLARE_TUNNEL_TOKEN`.

---

## Verification Scripts

```bash
npm run typecheck   # Checks client, Node server, and Cloudflare Worker TypeScript configs
npm run build       # Builds Vite SPA + Node server bundle
npm test            # Runs ADPCM codec & full API/watchdog integration tests
```
