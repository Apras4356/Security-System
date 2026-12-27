import { Hono } from 'hono';
import { deleteCookie, getCookie, setCookie } from 'hono/cookie';
import { appendLog, getConfigValue, setConfigValue } from '../db/adapter.js';
import {
  hashPassword,
  randomHex,
  randomId,
  sha256Hex,
  verifyPassword,
} from '../services/crypto.js';
import { toUserPublic, type AppBindings, type UserRow } from '../context.js';

export const SESSION_COOKIE_NAME = 'secsys_v2_session';
const SESSION_TTL_MS = 14 * 24 * 60 * 60 * 1000; // 14 days

async function createSession(db: AppBindings['Variables']['db'], userId: string) {
  const rawToken = randomHex(32);
  const tokenHash = await sha256Hex(rawToken);
  const now = Date.now();
  const expiresAt = now + SESSION_TTL_MS;
  await db.run(
    `INSERT INTO sessions (token_hash, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)`,
    [tokenHash, userId, expiresAt, now]
  );
  // Opportunistic expired session cleanup
  await db.run(`DELETE FROM sessions WHERE expires_at < ?`, [now]);
  return { rawToken, expiresAt };
}

export const authRoutes = new Hono<AppBindings>();

authRoutes.get('/setup-status', async (c) => {
  const db = c.get('db');
  const row = await db.get<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM users`);
  return c.json({
    setupRequired: (row?.cnt ?? 0) === 0,
    runtime: db.runtime,
  });
});

authRoutes.post('/setup', async (c) => {
  const db = c.get('db');
  const existing = await db.get<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM users`);
  if ((existing?.cnt ?? 0) > 0) {
    return c.json({ error: 'System is already initialized.' }, 409);
  }

  const body = await c.req.json<{
    username?: string;
    displayName?: string;
    password?: string;
  }>().catch(() => null);

  const username = (body?.username ?? '').trim().toLowerCase();
  const displayName = (body?.displayName ?? '').trim() || username;
  const password = body?.password ?? '';

  if (!/^[a-z0-9._-]{3,32}$/.test(username)) {
    return c.json({ error: 'Username must be 3-32 characters (letters, numbers, ._-).' }, 400);
  }
  if (password.length < 8) {
    return c.json({ error: 'Password must be at least 8 characters.' }, 400);
  }

  const now = Date.now();
  const userId = randomId('usr');
  const passwordHash = await hashPassword(password);

  await db.run(
    `INSERT INTO users (id, username, display_name, password_hash, role, is_active, created_at, last_login_at)
     VALUES (?, ?, ?, ?, 'admin', 1, ?, ?)`,
    [userId, username, displayName, passwordHash, now, now]
  );

  // Generate Brain ESP32-S3 device API key once and store SHA-256 hash + preview
  let deviceKey: string | null = null;
  const existingKeyHash = await getConfigValue(db, 'device_key_hash');
  if (!existingKeyHash) {
    deviceKey = `secv2_${randomHex(24)}`;
    await setConfigValue(db, 'device_key_hash', await sha256Hex(deviceKey));
    await setConfigValue(db, 'device_key_preview', `${deviceKey.slice(0, 10)}…${deviceKey.slice(-4)}`);
  }

  const { rawToken } = await createSession(db, userId);
  setCookie(c, SESSION_COOKIE_NAME, rawToken, {
    httpOnly: true,
    sameSite: 'Lax',
    secure: c.get('secureCookies'),
    path: '/',
    maxAge: Math.floor(SESSION_TTL_MS / 1000),
  });

  await appendLog(db, 'info', 'auth', 'Initial admin created', `Admin account "${username}" initialized V2 portal.`, username, now);

  const row = await db.get<UserRow>(`SELECT * FROM users WHERE id = ?`, [userId]);
  return c.json({
    user: row ? toUserPublic(row) : null,
    deviceKey,
  }, 201);
});

authRoutes.post('/login', async (c) => {
  const db = c.get('db');
  const body = await c.req.json<{ username?: string; password?: string }>().catch(() => null);
  const username = (body?.username ?? '').trim().toLowerCase();
  const password = body?.password ?? '';

  if (!username || !password) {
    return c.json({ error: 'Username and password are required.' }, 400);
  }

  const row = await db.get<UserRow>(`SELECT * FROM users WHERE username = ?`, [username]);
  if (!row || row.is_active !== 1) {
    return c.json({ error: 'Invalid credentials.' }, 401);
  }

  const ok = await verifyPassword(password, row.password_hash);
  if (!ok) {
    return c.json({ error: 'Invalid credentials.' }, 401);
  }

  const now = Date.now();
  await db.run(`UPDATE users SET last_login_at = ? WHERE id = ?`, [now, row.id]);
  const { rawToken } = await createSession(db, row.id);

  setCookie(c, SESSION_COOKIE_NAME, rawToken, {
    httpOnly: true,
    sameSite: 'Lax',
    secure: c.get('secureCookies'),
    path: '/',
    maxAge: Math.floor(SESSION_TTL_MS / 1000),
  });

  await appendLog(db, 'info', 'auth', 'User signed in', `${row.display_name} (${row.role})`, row.username, now);

  return c.json({ user: toUserPublic({ ...row, last_login_at: now }) });
});

authRoutes.post('/logout', async (c) => {
  const db = c.get('db');
  const raw = getCookie(c, SESSION_COOKIE_NAME);
  if (raw) {
    const hash = await sha256Hex(raw);
    await db.run(`DELETE FROM sessions WHERE token_hash = ?`, [hash]);
  }
  deleteCookie(c, SESSION_COOKIE_NAME, { path: '/' });
  return c.json({ ok: true });
});

authRoutes.get('/me', (c) => {
  const user = c.get('user');
  if (!user) {
    return c.json({ error: 'Unauthorized' }, 401);
  }
  return c.json({ user });
});
