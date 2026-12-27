import assert from 'node:assert/strict';
import { test } from 'node:test';
import { createApp } from '../src/server/app.js';
import { bootstrapDatabase } from '../src/server/db/adapter.js';
import { NodeSqliteAdapter } from '../src/server/db/node-sqlite-adapter.js';
import { checkArmedBrainOffline } from '../src/server/services/watchdog.js';
import {
  bytesToBase64,
  encodeSecaAdpcm,
  masterAndNormalizePcm,
  parseSecaHeader,
} from '../src/shared/adpcm.js';

function extractCookie(res: Response): string {
  const raw = res.headers.get('set-cookie');
  assert.ok(raw, 'Expected Set-Cookie header');
  return raw.split(';')[0];
}

test('Full end-to-end API flow: setup, RBAC, heartbeat/ack, custom sound studio, and watchdog Telegram alert', async () => {
  const db = new NodeSqliteAdapter(':memory:');
  await bootstrapDatabase(db);

  const telegramCalls: Array<{ url: string; body: Record<string, unknown> }> = [];
  const mockFetch = (async (input: RequestInfo | URL, init?: RequestInit) => {
    telegramCalls.push({
      url: String(input),
      body: init?.body ? (JSON.parse(String(init.body)) as Record<string, unknown>) : {},
    });
    return new Response(JSON.stringify({ ok: true }), { status: 200 });
  }) as typeof fetch;

  const app = createApp({
    getDb: async () => db,
    fetchFn: mockFetch,
    secureCookies: false,
  });

  // 1. Setup status reports setupRequired=true initially
  let res = await app.request('/api/auth/setup-status');
  assert.equal(res.status, 200);
  assert.equal(((await res.json()) as { setupRequired: boolean }).setupRequired, true);

  // 2. First-run admin setup returns one-time deviceKey
  res = await app.request('/api/auth/setup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      username: 'owner',
      displayName: 'Home Owner',
      password: 'SuperSecurePassword123',
    }),
  });
  assert.equal(res.status, 201);
  const adminCookie = extractCookie(res);
  const setupData = (await res.json()) as { user: { role: string }; deviceKey: string };
  assert.equal(setupData.user.role, 'admin');
  assert.ok(setupData.deviceKey.startsWith('secv2_'));
  const deviceKey = setupData.deviceKey;

  // Duplicate setup must be rejected
  res = await app.request('/api/auth/setup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'hacker', password: 'Password123' }),
  });
  assert.equal(res.status, 409);

  // 3. Create a family member account & verify RBAC
  res = await app.request('/api/users', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: adminCookie },
    body: JSON.stringify({
      username: 'family1',
      displayName: 'Family Member',
      password: 'FamilyPassword123',
      role: 'member',
    }),
  });
  assert.equal(res.status, 201);

  res = await app.request('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'family1', password: 'FamilyPassword123' }),
  });
  assert.equal(res.status, 200);
  const memberCookie = extractCookie(res);

  // Member CAN arm the system
  res = await app.request('/api/commands', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: memberCookie },
    body: JSON.stringify({ type: 'arm' }),
  });
  assert.equal(res.status, 201);
  const armCmdId = ((await res.json()) as { id: string }).id;

  // Member CANNOT access admin settings or toggle sensors
  res = await app.request('/api/admin/settings', { headers: { Cookie: memberCookie } });
  assert.equal(res.status, 403);
  res = await app.request('/api/commands', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: memberCookie },
    body: JSON.stringify({ type: 'set_sensors', payload: { laserEnabled: false } }),
  });
  assert.equal(res.status, 403);

  // 4. Device routes reject missing/bad key
  res = await app.request('/api/device/heartbeat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ armed: false, alarmActive: false }),
  });
  assert.equal(res.status, 401);

  // Valid Brain heartbeat receives the queued arm command + active sound
  res = await app.request('/api/device/heartbeat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Device-Key': deviceKey },
    body: JSON.stringify({
      armed: true,
      alarmActive: false,
      radarOnline: true,
      csiScore: 0.24,
      csiThreshold: 0.85,
      activeApCount: 2,
      outsideBatteryPct: 87,
      outsideBatteryV: 3.33,
      mouthBtConnected: true,
      mouthTargetSpeaker: 'JBL PartyBox',
      mouthSyncedSoundId: 'builtin-v1-siren',
      localIp: '192.168.1.44',
    }),
  });
  assert.equal(res.status, 200);
  const hbData = (await res.json()) as {
    pendingCommands: Array<{ id: string; type: string }>;
    activeSound: { id: string; downloadUrl: string };
  };
  assert.equal(hbData.pendingCommands.length, 1);
  assert.equal(hbData.pendingCommands[0].id, armCmdId);
  assert.equal(hbData.activeSound.id, 'builtin-v1-siren');

  // Brain acks command
  res = await app.request('/api/device/ack', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Device-Key': deviceKey },
    body: JSON.stringify({ results: [{ id: armCmdId, status: 'acked' }] }),
  });
  assert.equal(res.status, 200);
  assert.equal(((await res.json()) as { updated: number }).updated, 1);

  // 5. Upload custom mastered SECA alarm sound & select it
  const sampleBuf = new Float32Array(22050);
  for (let i = 0; i < sampleBuf.length; i++) {
    sampleBuf[i] = 0.25 * Math.sin((2 * Math.PI * 1000 * i) / 22050);
  }
  const seca = encodeSecaAdpcm(masterAndNormalizePcm(sampleBuf, 2.5, 0.989), 22050);

  // Member cannot upload sound
  res = await app.request('/api/sounds', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: memberCookie },
    body: JSON.stringify({ name: 'Unauthorized Sound', audioBase64: bytesToBase64(seca) }),
  });
  assert.equal(res.status, 403);

  // Admin uploads custom sound
  res = await app.request('/api/sounds', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Cookie: adminCookie },
    body: JSON.stringify({ name: 'Test Panic Horn', audioBase64: bytesToBase64(seca) }),
  });
  assert.equal(res.status, 201);
  const uploaded = ((await res.json()) as { sound: { id: string; crc32: string; peakPercent: number } }).sound;
  assert.ok(uploaded.peakPercent >= 97);

  // Admin selects custom sound
  res = await app.request(`/api/sounds/${uploaded.id}/select`, {
    method: 'POST',
    headers: { Cookie: adminCookie },
  });
  assert.equal(res.status, 200);

  // Brain downloads custom sound & CRC validates
  res = await app.request(`/api/device/sounds/${uploaded.id}`, {
    headers: { 'X-Device-Key': deviceKey },
  });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('X-Audio-CRC32'), uploaded.crc32);
  const downloaded = new Uint8Array(await res.arrayBuffer());
  assert.equal(parseSecaHeader(downloaded).payloadCrc32Hex, uploaded.crc32);

  // Deleting active custom sound falls back to builtin-v1-siren
  res = await app.request(`/api/sounds/${uploaded.id}`, {
    method: 'DELETE',
    headers: { Cookie: adminCookie },
  });
  assert.equal(res.status, 200);
  assert.equal(((await res.json()) as { fallbackSoundId: string }).fallbackSoundId, 'builtin-v1-siren');

  // Cannot delete built-in sound
  res = await app.request('/api/sounds/builtin-v1-siren', {
    method: 'DELETE',
    headers: { Cookie: adminCookie },
  });
  assert.equal(res.status, 400);

  // 6. Configure Telegram watchdog & verify dead-man's switch triggers on armed silence
  res = await app.request('/api/admin/settings', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', Cookie: adminCookie },
    body: JSON.stringify({
      telegramBotToken: 'TEST_TOKEN_123',
      telegramChatId: '999888777',
      offlineTimeoutSec: 30,
    }),
  });
  assert.equal(res.status, 200);

  // Simulate heartbeat 65 seconds in the future (past 30s timeout)
  const wdResult = await checkArmedBrainOffline(db, {
    now: Date.now() + 65_000,
    fetchFn: mockFetch,
  });
  assert.equal(wdResult.triggered, true);
  assert.equal(wdResult.telegramSent, true);
  assert.equal(telegramCalls.length, 1);
  assert.ok(telegramCalls[0].url.includes('TEST_TOKEN_123'));
  assert.equal(telegramCalls[0].body.chat_id, '999888777');

  // Calling watchdog a second time must NOT duplicate the alert
  const wdSecond = await checkArmedBrainOffline(db, {
    now: Date.now() + 90_000,
    fetchFn: mockFetch,
  });
  assert.equal(wdSecond.triggered, false);
  assert.equal(telegramCalls.length, 1);

  // 7. When Brain comes back online, recovery clears offline flag & notifies Telegram
  res = await app.request('/api/device/heartbeat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Device-Key': deviceKey },
    body: JSON.stringify({ armed: true, alarmActive: false }),
  });
  assert.equal(res.status, 200);
  assert.equal(telegramCalls.length, 2);

  db.close();
});
