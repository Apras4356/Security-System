import { Hono } from 'hono';
import { getCookie } from 'hono/cookie';
import type { DbAdapter } from './db/adapter.js';
import { sha256Hex } from './services/crypto.js';
import type { FetchLike } from './services/telegram.js';
import { toUserPublic, type AppBindings, type UserRow } from './context.js';
import { authRoutes, SESSION_COOKIE_NAME } from './routes/auth.js';
import { userRoutes } from './routes/users.js';
import { systemRoutes } from './routes/system.js';
import { soundRoutes } from './routes/sounds.js';
import { adminRoutes } from './routes/admin.js';
import { deviceRoutes } from './routes/device.js';

export interface CreateAppOptions {
  getDb: () => Promise<DbAdapter>;
  fetchFn?: FetchLike;
  secureCookies?: boolean;
}

export function createApp(options: CreateAppOptions) {
  const app = new Hono<AppBindings>();

  app.use('*', async (c, next) => {
    const db = await options.getDb();
    c.set('db', db);
    c.set('fetchFn', options.fetchFn ?? globalThis.fetch.bind(globalThis));
    c.set('user', null);
    c.set('sessionTokenHash', null);

    // Detect HTTPS automatically unless explicitly overridden (works behind Cloudflare Tunnel too)
    const proto = c.req.header('X-Forwarded-Proto') ?? new URL(c.req.url).protocol.replace(':', '');
    c.set('secureCookies', options.secureCookies ?? proto === 'https');

    // Attach security headers
    c.header('X-Content-Type-Options', 'nosniff');
    c.header('X-Frame-Options', 'DENY');
    c.header('Referrer-Policy', 'same-origin');

    // Load authenticated session if cookie present
    const rawCookie = getCookie(c, SESSION_COOKIE_NAME);
    if (rawCookie) {
      const tokenHash = await sha256Hex(rawCookie);
      const now = Date.now();
      const row = await db.get<UserRow & { expires_at: number }>(
        `SELECT u.*, s.expires_at
         FROM sessions s
         JOIN users u ON u.id = s.user_id
         WHERE s.token_hash = ? AND s.expires_at > ? AND u.is_active = 1`,
        [tokenHash, now]
      );
      if (row) {
        c.set('user', toUserPublic(row));
        c.set('sessionTokenHash', tokenHash);
      }
    }

    await next();
  });

  app.get('/api/health', async (c) => {
    const db = c.get('db');
    return c.json({ ok: true, runtime: db.runtime, time: Date.now() });
  });

  app.route('/api/auth', authRoutes);
  app.route('/api/users', userRoutes);
  app.route('/api', systemRoutes);
  app.route('/api/sounds', soundRoutes);
  app.route('/api/admin', adminRoutes);
  app.route('/api/device', deviceRoutes);

  app.notFound((c) => {
    if (c.req.path.startsWith('/api/')) {
      return c.json({ error: 'API route not found.' }, 404);
    }
    return c.text('Not Found', 404);
  });

  app.onError((err, c) => {
    console.error('[SecSys V2 Error]', err);
    return c.json({ error: 'Internal server error.' }, 500);
  });

  return app;
}
