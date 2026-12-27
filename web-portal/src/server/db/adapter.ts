import { SCHEMA_STATEMENTS } from './schema.js';
import { BUILTIN_SOUNDS } from '../audio/builtin-sounds.js';
import { base64ToBytes } from '../../shared/adpcm.js';

export type SqlParam = string | number | null | Uint8Array;

export interface DbAdapter {
  readonly runtime: 'cloudflare-workers' | 'node-sqlite';
  all<T = Record<string, unknown>>(sql: string, params?: SqlParam[]): Promise<T[]>;
  get<T = Record<string, unknown>>(sql: string, params?: SqlParam[]): Promise<T | null>;
  run(sql: string, params?: SqlParam[]): Promise<{ changes: number }>;
  exec(sql: string): Promise<void>;
}

/**
 * Normalizes BLOB values returned from either D1 (number[] | ArrayBuffer | Uint8Array)
 * or Node node:sqlite (Uint8Array | Buffer) into a clean Uint8Array.
 */
export function normalizeBlob(value: unknown): Uint8Array {
  if (value instanceof Uint8Array) {
    return new Uint8Array(value.buffer.slice(value.byteOffset, value.byteOffset + value.byteLength));
  }
  if (value instanceof ArrayBuffer) {
    return new Uint8Array(value);
  }
  if (Array.isArray(value)) {
    return Uint8Array.from(value);
  }
  throw new Error('Unexpected BLOB column representation');
}

export async function bootstrapDatabase(db: DbAdapter): Promise<void> {
  for (const stmt of SCHEMA_STATEMENTS) {
    await db.exec(stmt);
  }

  // Ensure singleton device_state row exists
  await db.run(
    `INSERT OR IGNORE INTO device_state (id, active_sound_id, mouth_sync_status) VALUES (1, 'builtin-v1-siren', 'pending')`
  );

  // Default config entries
  await db.run(
    `INSERT OR IGNORE INTO system_config (key, value) VALUES ('offline_timeout_sec', '60')`
  );

  // Seed / refresh built-in alarm sounds (remastered loudness!)
  const now = Date.now();
  for (const s of BUILTIN_SOUNDS) {
    const existing = await db.get<{ crc32: string }>(
      `SELECT crc32 FROM alarm_sounds WHERE id = ?`,
      [s.id]
    );
    if (!existing || existing.crc32 !== s.crc32) {
      const bytes = base64ToBytes(s.base64);
      await db.run(
        `INSERT INTO alarm_sounds (id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, audio_blob, created_at, created_by)
         VALUES (?, ?, ?, 1, ?, ?, ?, ?, ?, ?, ?, 'system')
         ON CONFLICT(id) DO UPDATE SET
           name = excluded.name,
           name_el = excluded.name_el,
           duration_sec = excluded.duration_sec,
           sample_rate = excluded.sample_rate,
           size_bytes = excluded.size_bytes,
           crc32 = excluded.crc32,
           peak_percent = excluded.peak_percent,
           audio_blob = excluded.audio_blob`,
        [s.id, s.name, s.nameEl, s.durationSec, s.sampleRate, s.sizeBytes, s.crc32, s.peakPercent, bytes, now]
      );
    }
  }
}

export async function getConfigValue(db: DbAdapter, key: string): Promise<string | null> {
  const row = await db.get<{ value: string }>(`SELECT value FROM system_config WHERE key = ?`, [key]);
  return row ? row.value : null;
}

export async function setConfigValue(db: DbAdapter, key: string, value: string): Promise<void> {
  await db.run(
    `INSERT INTO system_config (key, value) VALUES (?, ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
    [key, value]
  );
}

export async function appendLog(
  db: DbAdapter,
  severity: 'info' | 'warn' | 'critical',
  source: 'device' | 'user' | 'cloud_watchdog' | 'sound' | 'auth',
  event: string,
  details = '',
  actor: string | null = null,
  ts = Date.now()
): Promise<void> {
  await db.run(
    `INSERT INTO event_logs (ts, severity, source, event, details, actor) VALUES (?, ?, ?, ?, ?, ?)`,
    [ts, severity, source, event, details, actor]
  );
  // Keep log table bounded (most recent 1000 rows) to stay tiny & fast on D1 free tier
  await db.run(
    `DELETE FROM event_logs WHERE id NOT IN (SELECT id FROM event_logs ORDER BY id DESC LIMIT 1000)`
  );
}
