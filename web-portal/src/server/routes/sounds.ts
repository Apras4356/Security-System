import { Hono } from 'hono';
import { appendLog, normalizeBlob } from '../db/adapter.js';
import { randomId } from '../services/crypto.js';
import { isAdmin, type AppBindings } from '../context.js';
import {
  base64ToBytes,
  decodeSecaAdpcm,
  parseSecaHeader,
  SECA_MAX_DURATION_SEC,
  SECA_MAX_UPLOAD_BYTES,
} from '../../shared/adpcm.js';
import type { AlarmSoundMeta } from '../../shared/types.js';

interface SoundRow {
  id: string;
  name: string;
  name_el: string | null;
  is_builtin: number;
  duration_sec: number;
  sample_rate: number;
  size_bytes: number;
  crc32: string;
  peak_percent: number;
  created_at: number;
  created_by: string | null;
}

function toMeta(row: SoundRow): AlarmSoundMeta {
  return {
    id: row.id,
    name: row.name,
    nameEl: row.name_el,
    isBuiltin: row.is_builtin === 1,
    durationSec: row.duration_sec,
    sampleRate: row.sample_rate,
    sizeBytes: row.size_bytes,
    crc32: row.crc32,
    peakPercent: row.peak_percent,
    createdAt: row.created_at,
    createdBy: row.created_by,
  };
}

export const soundRoutes = new Hono<AppBindings>();

soundRoutes.use('*', async (c, next) => {
  if (!c.get('user')) return c.json({ error: 'Unauthorized' }, 401);
  await next();
});

soundRoutes.get('/', async (c) => {
  const db = c.get('db');
  const rows = await db.all<SoundRow>(
    `SELECT id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, created_at, created_by
     FROM alarm_sounds ORDER BY is_builtin DESC, created_at ASC`
  );
  const state = await db.get<{
    active_sound_id: string;
    mouth_sync_status: string;
    mouth_synced_sound_id: string;
  }>(`SELECT active_sound_id, mouth_sync_status, mouth_synced_sound_id FROM device_state WHERE id = 1`);

  return c.json({
    sounds: rows.map(toMeta),
    activeSoundId: state?.active_sound_id ?? 'builtin-v1-siren',
    mouthSyncStatus: state?.mouth_sync_status ?? 'pending',
    mouthSyncedSoundId: state?.mouth_synced_sound_id ?? '',
  });
});

soundRoutes.get('/:id/audio', async (c) => {
  const db = c.get('db');
  const id = c.req.param('id');
  const row = await db.get<{ audio_blob: unknown; crc32: string; name: string }>(
    `SELECT audio_blob, crc32, name FROM alarm_sounds WHERE id = ?`,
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
      'Cache-Control': 'private, max-age=3600',
    },
  });
});

soundRoutes.post('/', async (c) => {
  const user = c.get('user')!;
  if (!isAdmin(user)) return c.json({ error: 'Admin access required.' }, 403);

  const db = c.get('db');
  const contentType = c.req.header('Content-Type') ?? '';
  let name = '';
  let bytes: Uint8Array;

  if (contentType.includes('application/json')) {
    const body = await c.req.json<{ name?: string; audioBase64?: string }>().catch(() => null);
    name = (body?.name ?? '').trim();
    if (!body?.audioBase64) {
      return c.json({ error: 'Missing audioBase64 payload.' }, 400);
    }
    try {
      bytes = base64ToBytes(body.audioBase64);
    } catch {
      return c.json({ error: 'Invalid base64 audio payload.' }, 400);
    }
  } else {
    name = (c.req.header('X-Sound-Name') ?? c.req.query('name') ?? '').trim();
    const buf = await c.req.arrayBuffer();
    bytes = new Uint8Array(buf);
  }

  if (name.length < 2 || name.length > 60) {
    return c.json({ error: 'Sound name must be between 2 and 60 characters.' }, 400);
  }
  if (bytes.byteLength > SECA_MAX_UPLOAD_BYTES) {
    return c.json({ error: `Audio exceeds maximum size of ${Math.round(SECA_MAX_UPLOAD_BYTES / 1024)} KB.` }, 413);
  }

  let header;
  try {
    header = parseSecaHeader(bytes);
  } catch (err) {
    return c.json({ error: err instanceof Error ? err.message : 'Invalid SECA audio file.' }, 400);
  }

  if (header.durationSec > SECA_MAX_DURATION_SEC) {
    return c.json({ error: `Audio duration (${header.durationSec.toFixed(1)}s) exceeds max ${SECA_MAX_DURATION_SEC}s.` }, 400);
  }

  // Compute decoded peak percentage to verify full loudness mastering
  let peakPct = 99;
  try {
    const { pcm } = decodeSecaAdpcm(bytes);
    let maxAbs = 0;
    for (let i = 0; i < pcm.length; i++) {
      const a = Math.abs(pcm[i]);
      if (a > maxAbs) maxAbs = a;
    }
    peakPct = Number(((maxAbs / 32767) * 100).toFixed(1));
  } catch {
    return c.json({ error: 'Failed to decode IMA-ADPCM stream.' }, 400);
  }

  const id = randomId('snd');
  const now = Date.now();
  await db.run(
    `INSERT INTO alarm_sounds (id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, audio_blob, created_at, created_by)
     VALUES (?, ?, NULL, 0, ?, ?, ?, ?, ?, ?, ?, ?)`,
    [
      id,
      name,
      Number(header.durationSec.toFixed(2)),
      header.sampleRate,
      bytes.byteLength,
      header.payloadCrc32Hex,
      peakPct,
      bytes,
      now,
      user.username,
    ]
  );

  await appendLog(
    db,
    'info',
    'sound',
    'Custom alarm sound uploaded',
    `"${name}" (${header.durationSec.toFixed(1)}s, ${(bytes.byteLength / 1024).toFixed(1)} KB, peak ${peakPct}%)`,
    user.username,
    now
  );

  const row = await db.get<SoundRow>(
    `SELECT id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, created_at, created_by
     FROM alarm_sounds WHERE id = ?`,
    [id]
  );
  return c.json({ sound: row ? toMeta(row) : null }, 201);
});

soundRoutes.post('/:id/select', async (c) => {
  const user = c.get('user')!;
  if (!isAdmin(user)) return c.json({ error: 'Admin access required.' }, 403);

  const db = c.get('db');
  const id = c.req.param('id');
  const sound = await db.get<SoundRow>(
    `SELECT id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, created_at, created_by
     FROM alarm_sounds WHERE id = ?`,
    [id]
  );
  if (!sound) return c.json({ error: 'Sound not found.' }, 404);

  const now = Date.now();
  await db.run(
    `UPDATE device_state SET active_sound_id = ?, mouth_sync_status = CASE WHEN mouth_synced_sound_id = ? THEN 'synced' ELSE 'pending' END WHERE id = 1`,
    [id, id]
  );

  // Replace any older pending select_sound command so Brain downloads only the latest choice
  await db.run(`DELETE FROM device_commands WHERE status = 'pending' AND type = 'select_sound'`);
  await db.run(
    `INSERT INTO device_commands (id, type, payload_json, status, created_by, created_at)
     VALUES (?, 'select_sound', ?, 'pending', ?, ?)`,
    [
      randomId('cmd'),
      JSON.stringify({ soundId: sound.id, crc32: sound.crc32, sizeBytes: sound.size_bytes }),
      user.username,
      now,
    ]
  );

  await appendLog(db, 'info', 'sound', 'Active alarm sound changed', `Selected "${sound.name}" (CRC ${sound.crc32})`, user.username, now);

  return c.json({ ok: true, activeSound: toMeta(sound) });
});

soundRoutes.delete('/:id', async (c) => {
  const user = c.get('user')!;
  if (!isAdmin(user)) return c.json({ error: 'Admin access required.' }, 403);

  const db = c.get('db');
  const id = c.req.param('id');
  const sound = await db.get<SoundRow>(
    `SELECT id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, created_at, created_by
     FROM alarm_sounds WHERE id = ?`,
    [id]
  );
  if (!sound) return c.json({ error: 'Sound not found.' }, 404);
  if (sound.is_builtin === 1) {
    return c.json({ error: 'Built-in default sounds cannot be deleted.' }, 400);
  }

  const state = await db.get<{ active_sound_id: string }>(
    `SELECT active_sound_id FROM device_state WHERE id = 1`
  );

  await db.run(`DELETE FROM alarm_sounds WHERE id = ?`, [id]);

  let fallbackSoundId: string | null = null;
  if (state?.active_sound_id === id) {
    fallbackSoundId = 'builtin-v1-siren';
    await db.run(
      `UPDATE device_state SET active_sound_id = ?, mouth_sync_status = 'pending' WHERE id = 1`,
      [fallbackSoundId]
    );
    await db.run(`DELETE FROM device_commands WHERE status = 'pending' AND type = 'select_sound'`);
    const fb = await db.get<{ crc32: string; size_bytes: number }>(
      `SELECT crc32, size_bytes FROM alarm_sounds WHERE id = ?`,
      [fallbackSoundId]
    );
    if (fb) {
      await db.run(
        `INSERT INTO device_commands (id, type, payload_json, status, created_by, created_at)
         VALUES (?, 'select_sound', ?, 'pending', ?, ?)`,
        [
          randomId('cmd'),
          JSON.stringify({ soundId: fallbackSoundId, crc32: fb.crc32, sizeBytes: fb.size_bytes }),
          user.username,
          Date.now(),
        ]
      );
    }
  }

  await appendLog(db, 'info', 'sound', 'Custom alarm sound deleted', `Deleted "${sound.name}"`, user.username);
  return c.json({ ok: true, fallbackSoundId });
});
