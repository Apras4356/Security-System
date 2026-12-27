import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { serve } from '@hono/node-server';
import { createApp } from './app.js';
import { bootstrapDatabase, getConfigValue, setConfigValue } from './db/adapter.js';
import { NodeSqliteAdapter } from './db/node-sqlite-adapter.js';
import { checkArmedBrainOffline } from './services/watchdog.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT ?? 8787);
const HOST = process.env.HOST ?? '0.0.0.0';
const DATA_DIR = path.resolve(process.env.DATA_DIR ?? path.join(__dirname, '../../data'));
const DB_PATH = process.env.DB_PATH ?? path.join(DATA_DIR, 'security-v2.sqlite');
const PUBLIC_DIR = path.resolve(process.env.PUBLIC_DIR ?? path.join(__dirname, '../public'));
const WATCHDOG_INTERVAL_SEC = Math.max(10, Number(process.env.WATCHDOG_INTERVAL_SEC ?? 15));

const MIME_TYPES: Record<string, string> = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
};

function serveStaticFile(reqPath: string): Response | null {
  if (!fs.existsSync(PUBLIC_DIR)) return null;
  const safePath = path.normalize(reqPath).replace(/^(\.\.(\/|\\|$))+/, '');
  let target = path.join(PUBLIC_DIR, safePath === '/' ? 'index.html' : safePath);

  if (!target.startsWith(PUBLIC_DIR)) return null;
  if (!fs.existsSync(target) || fs.statSync(target).isDirectory()) {
    // SPA fallback for client routes
    if (path.extname(safePath) !== '') return null;
    target = path.join(PUBLIC_DIR, 'index.html');
    if (!fs.existsSync(target)) return null;
  }

  const ext = path.extname(target).toLowerCase();
  const data = fs.readFileSync(target);
  return new Response(data, {
    status: 200,
    headers: {
      'Content-Type': MIME_TYPES[ext] ?? 'application/octet-stream',
      'Cache-Control': ext === '.html' || ext === '.js' ? 'no-cache' : 'public, max-age=86400',
    },
  });
}

async function main() {
  const db = new NodeSqliteAdapter(DB_PATH);
  await bootstrapDatabase(db);

  // Optional env-based Telegram seed for headless Raspberry Pi deployments
  if (process.env.TELEGRAM_BOT_TOKEN && !(await getConfigValue(db, 'telegram_bot_token'))) {
    await setConfigValue(db, 'telegram_bot_token', process.env.TELEGRAM_BOT_TOKEN.trim());
  }
  if (process.env.TELEGRAM_CHAT_ID && !(await getConfigValue(db, 'telegram_chat_id'))) {
    await setConfigValue(db, 'telegram_chat_id', process.env.TELEGRAM_CHAT_ID.trim());
  }

  const apiApp = createApp({
    getDb: async () => db,
  });

  const watchdogTimer = setInterval(() => {
    void checkArmedBrainOffline(db).catch((err) => console.error('[Watchdog]', err));
  }, WATCHDOG_INTERVAL_SEC * 1000);
  watchdogTimer.unref();

  const server = serve(
    {
      port: PORT,
      hostname: HOST,
      fetch: async (request) => {
        const url = new URL(request.url);
        if (url.pathname.startsWith('/api/')) {
          return apiApp.fetch(request);
        }
        const staticRes = serveStaticFile(url.pathname);
        if (staticRes) return staticRes;
        return new Response('Not Found', { status: 404 });
      },
    },
    (info) => {
      console.log(`Security System V2 Portal listening on http://${info.address}:${info.port}`);
      console.log(`SQLite database: ${DB_PATH}`);
      console.log(`Static assets:   ${PUBLIC_DIR}`);
      console.log(`Watchdog check:  every ${WATCHDOG_INTERVAL_SEC}s`);
    }
  );

  const shutdown = () => {
    clearInterval(watchdogTimer);
    server.close();
    db.close();
    process.exit(0);
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

main().catch((err) => {
  console.error('Fatal server startup error:', err);
  process.exit(1);
});
