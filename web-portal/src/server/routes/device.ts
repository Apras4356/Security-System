import { Hono } from 'hono';
import { appendLog, getConfigValue, normalizeBlob } from '../db/adapter.js';
import { constantTimeEqual, sha256Hex } from '../services/crypto.js';
import { sendTelegramAlert } from '../services/telegram.js';
import type { AppBindings } from '../context.js';
import type { CommandType, HeartbeatPayload, HeartbeatResponse, MouthSyncStatus } from '../../shared/types.js';

export const deviceRoutes = new Hono<AppBindings>();

deviceRoutes.use('*', async (c, next) => {
  const db = c.get('db');
  const providedKey = c.req.header('X-Device-Key') ?? '';
  if (!providedKey) {
    return c.json({ error: 'Missing X-Device-Key header.' }, 401);
  }
  const storedHash = await getConfigValue(db, 'device_key_hash');
  if (!storedHash) {
    return c.json({ error: 'Portal not initialized yet.' }, 503);
  }
  const providedHash = await sha256Hex(providedKey);
  if (!constantTimeEqual(providedHash, storedHash)) {
    return c.json({ error: 'Invalid device API key.' }, 401);
  }
  await next();
});

deviceRoutes.post('/heartbeat', async (c) => {
  const db = c.get('db');
  const body = await c.req.json<HeartbeatPayload>().catch(() => null);
  if (!body || typeof body.armed !== 'boolean' || typeof body.alarmActive !== 'boolean') {
    return c.json({ error: 'Invalid heartbeat payload.' }, 400);
  }

  const now = Date.now();
  const prev = await db.get<{
    armed: number;
    alarm_active: number;
    jamming_detected: number;
    offline_alert_sent: number;
    active_sound_id: string;
    mouth_sync_status: MouthSyncStatus;
    mouth_synced_sound_id: string;
  }>(`SELECT armed, alarm_active, jamming_detected, offline_alert_sent, active_sound_id, mouth_sync_status, mouth_synced_sound_id FROM device_state WHERE id = 1`);

  const jammingDetected = body.jammingDetected ? 1 : 0;
  const validSyncStatuses: MouthSyncStatus[] = ['synced', 'pending', 'syncing', 'error'];
  const nextSyncStatus: MouthSyncStatus =
    body.mouthSyncStatus && validSyncStatuses.includes(body.mouthSyncStatus)
      ? body.mouthSyncStatus
      : body.mouthSyncedSoundId && prev && body.mouthSyncedSoundId === prev.active_sound_id
        ? 'synced'
        : prev?.mouth_sync_status ?? 'pending';

  const updates: string[] = [
    'armed = ?',
    'alarm_active = ?',
    'alarm_reason = ?',
    'jamming_detected = ?',
    'jamming_reason = ?',
    'deauth_count = ?',
    'radar_online = ?',
    'csi_score = ?',
    'csi_threshold = ?',
    'active_ap_count = ?',
    'outside_battery_pct = ?',
    'outside_battery_v = ?',
    'mouth_bt_connected = ?',
    'mouth_target_speaker = ?',
    'mouth_sync_status = ?',
    'mouth_synced_sound_id = ?',
    'local_ip = ?',
    'last_heartbeat_at = ?',
    'offline_alert_sent = 0',
  ];

  const params: Array<string | number> = [
    body.armed ? 1 : 0,
    body.alarmActive ? 1 : 0,
    (body.alarmReason ?? '').slice(0, 200),
    jammingDetected,
    (body.jammingReason ?? '').slice(0, 200),
    Math.max(0, Math.round(body.deauthCount ?? 0)),
    body.radarOnline ? 1 : 0,
    Math.max(0, Math.min(1, Number(body.csiScore ?? 0))),
    Math.max(0, Math.min(1, Number(body.csiThreshold ?? 0.85))),
    Math.max(0, Math.round(body.activeApCount ?? 1)),
    Math.max(0, Math.min(100, Math.round(body.outsideBatteryPct ?? 0))),
    Math.max(0, Math.min(10, Number(body.outsideBatteryV ?? 0))),
    body.mouthBtConnected ? 1 : 0,
    (body.mouthTargetSpeaker ?? '').slice(0, 100),
    nextSyncStatus,
    (body.mouthSyncedSoundId ?? prev?.mouth_synced_sound_id ?? '').slice(0, 80),
    (body.localIp ?? '').slice(0, 64),
    now,
  ];

  if (body.sensors) {
    if (typeof body.sensors.laserEnabled === 'boolean') {
      updates.push('laser_enabled = ?');
      params.push(body.sensors.laserEnabled ? 1 : 0);
    }
    if (typeof body.sensors.smokeEnabled === 'boolean') {
      updates.push('smoke_enabled = ?');
      params.push(body.sensors.smokeEnabled ? 1 : 0);
    }
    if (typeof body.sensors.wifiDetectionEnabled === 'boolean') {
      updates.push('wifi_detection_enabled = ?');
      params.push(body.sensors.wifiDetectionEnabled ? 1 : 0);
    }
    if (typeof body.sensors.jammingDetectionEnabled === 'boolean') {
      updates.push('jamming_detection_enabled = ?');
      params.push(body.sensors.jammingDetectionEnabled ? 1 : 0);
    }
  }

  await db.run(`UPDATE device_state SET ${updates.join(', ')} WHERE id = 1`, params);

  // Automatic transition logs
  if (prev?.offline_alert_sent === 1) {
    await appendLog(db, 'info', 'cloud_watchdog', 'Brain back online', 'Cloud heartbeat resumed.', 'brain', now);
    const token = await getConfigValue(db, 'telegram_bot_token');
    const chatId = await getConfigValue(db, 'telegram_chat_id');
    if (token && chatId) {
      await sendTelegramAlert(token, chatId, '✅ *Brain Back Online*\nCloud heartbeat has resumed.', c.get('fetchFn'));
    }
  }

  if (prev && prev.alarm_active === 0 && body.alarmActive) {
    await appendLog(db, 'critical', 'device', 'ALARM TRIGGERED', body.alarmReason || 'Sensor triggered', 'brain', now);
  }
  if (prev && prev.jamming_detected === 0 && jammingDetected === 1) {
    await appendLog(db, 'critical', 'device', 'WI-FI JAMMING DETECTED', body.jammingReason || 'RF/Deauth anomaly', 'brain', now);
  }

  if (Array.isArray(body.events)) {
    for (const ev of body.events.slice(0, 10)) {
      const sev = ev.severity === 'critical' || ev.severity === 'warn' ? ev.severity : 'info';
      await appendLog(db, sev, 'device', String(ev.event ?? '').slice(0, 100), String(ev.details ?? '').slice(0, 240), 'brain', ev.ts ?? now);
    }
  }

  // Gather pending commands + active sound metadata
  const cmdRows = await db.all<{ id: string; type: CommandType; payload_json: string | null }>(
    `SELECT id, type, payload_json FROM device_commands WHERE status = 'pending' ORDER BY created_at ASC LIMIT 20`
  );

  const activeSoundId = prev?.active_sound_id ?? 'builtin-v1-siren';
  const snd = await db.get<{ id: string; name: string; crc32: string; size_bytes: number }>(
    `SELECT id, name, crc32, size_bytes FROM alarm_sounds WHERE id = ?`,
    [activeSoundId]
  );

  const response: HeartbeatResponse = {
    ok: true,
    serverTime: now,
    pendingCommands: cmdRows.map((cmd) => ({
      id: cmd.id,
      type: cmd.type,
      payload: cmd.payload_json ? (JSON.parse(cmd.payload_json) as Record<string, unknown>) : null,
    })),
    activeSound: snd
      ? {
          id: snd.id,
          name: snd.name,
          crc32: snd.crc32,
          sizeBytes: snd.size_bytes,
          downloadUrl: `/api/device/sounds/${encodeURIComponent(snd.id)}`,
        }
      : null,
  };

  return c.json(response);
});

deviceRoutes.post('/ack', async (c) => {
  const db = c.get('db');
  const body = await c.req.json<{
    results?: Array<{ id?: string; status?: 'acked' | 'failed'; message?: string }>;
  }>().catch(() => null);

  if (!body || !Array.isArray(body.results)) {
    return c.json({ error: 'Invalid ack payload.' }, 400);
  }

  const now = Date.now();
  let updated = 0;
  for (const r of body.results.slice(0, 25)) {
    if (!r.id) continue;
    const status = r.status === 'failed' ? 'failed' : 'acked';
    const res = await db.run(
      `UPDATE device_commands SET status = ?, acked_at = ? WHERE id = ? AND status = 'pending'`,
      [status, now, r.id]
    );
    updated += res.changes;
    if (status === 'failed' && r.message) {
      await appendLog(db, 'warn', 'device', 'Command execution failed', `${r.id}: ${r.message.slice(0, 180)}`, 'brain', now);
    }
  }

  return c.json({ ok: true, updated });
});

deviceRoutes.get('/sounds/:id', async (c) => {
  const db = c.get('db');
  const id = c.req.param('id');
  const row = await db.get<{ audio_blob: unknown; crc32: string; size_bytes: number }>(
    `SELECT audio_blob, crc32, size_bytes FROM alarm_sounds WHERE id = ?`,
    [id]
  );
  if (!row) return c.json({ error: 'Sound not found.' }, 404);

  const bytes = normalizeBlob(row.audio_blob);
  return new Response(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer, {
    status: 200,
    headers: {
      'Content-Type': 'application/octet-stream',
      'Content-Length': String(bytes.byteLength),
      'X-Audio-CRC32': row.crc32,
      'Cache-Control': 'no-store',
    },
  });
});
