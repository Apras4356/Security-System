import { Hono } from 'hono';
import { appendLog, getConfigValue } from '../db/adapter.js';
import { randomId } from '../services/crypto.js';
import { isAdmin, type AppBindings } from '../context.js';
import type {
  AlarmSoundMeta,
  CommandType,
  DeviceCommandDTO,
  DeviceStateDTO,
  EventLogDTO,
  LogSeverity,
  LogSource,
  MouthSyncStatus,
  SystemStatusResponse,
} from '../../shared/types.js';

interface DeviceStateRow {
  armed: number;
  alarm_active: number;
  alarm_reason: string;
  jamming_detected: number;
  jamming_reason: string;
  deauth_count: number;
  radar_online: number;
  csi_score: number;
  csi_threshold: number;
  active_ap_count: number;
  outside_battery_pct: number;
  outside_battery_v: number;
  mouth_bt_connected: number;
  mouth_target_speaker: string;
  active_sound_id: string;
  mouth_sync_status: MouthSyncStatus;
  mouth_synced_sound_id: string;
  local_ip: string;
  laser_enabled: number;
  smoke_enabled: number;
  wifi_detection_enabled: number;
  jamming_detection_enabled: number;
  last_heartbeat_at: number;
  offline_alert_sent: number;
}

interface SoundMetaRow {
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

interface CommandRow {
  id: string;
  type: CommandType;
  payload_json: string | null;
  status: 'pending' | 'acked' | 'failed';
  created_by: string;
  created_at: number;
  acked_at: number | null;
}

interface LogRow {
  id: number;
  ts: number;
  severity: LogSeverity;
  source: LogSource;
  event: string;
  details: string;
  actor: string | null;
}

const MEMBER_COMMANDS = new Set<CommandType>(['arm', 'disarm', 'trigger_alarm', 'stop_alarm']);
const ADMIN_COMMANDS = new Set<CommandType>(['set_sensors', 'select_sound', 'test_sound']);

export const systemRoutes = new Hono<AppBindings>();

const requireSession = async (
  c: { get: (k: 'user') => unknown; json: (data: unknown, status: 401) => Response },
  next: () => Promise<void>
) => {
  if (!c.get('user')) return c.json({ error: 'Unauthorized' }, 401);
  await next();
};

systemRoutes.use('/status', requireSession);
systemRoutes.use('/commands', requireSession);
systemRoutes.use('/logs', requireSession);

systemRoutes.get('/status', async (c) => {
  const db = c.get('db');
  const now = Date.now();
  const row = await db.get<DeviceStateRow>(`SELECT * FROM device_state WHERE id = 1`);
  const timeoutRaw = await getConfigValue(db, 'offline_timeout_sec');
  const offlineTimeoutSec = Math.max(20, Math.min(600, Number(timeoutRaw) || 60));

  const soundRow = row
    ? await db.get<SoundMetaRow>(
        `SELECT id, name, name_el, is_builtin, duration_sec, sample_rate, size_bytes, crc32, peak_percent, created_at, created_by
         FROM alarm_sounds WHERE id = ?`,
        [row.active_sound_id]
      )
    : null;

  const activeSound: AlarmSoundMeta | null = soundRow
    ? {
        id: soundRow.id,
        name: soundRow.name,
        nameEl: soundRow.name_el,
        isBuiltin: soundRow.is_builtin === 1,
        durationSec: soundRow.duration_sec,
        sampleRate: soundRow.sample_rate,
        sizeBytes: soundRow.size_bytes,
        crc32: soundRow.crc32,
        peakPercent: soundRow.peak_percent,
        createdAt: soundRow.created_at,
        createdBy: soundRow.created_by,
      }
    : null;

  const device: DeviceStateDTO = row
    ? {
        armed: row.armed === 1,
        alarmActive: row.alarm_active === 1,
        alarmReason: row.alarm_reason,
        jammingDetected: row.jamming_detected === 1,
        jammingReason: row.jamming_reason,
        deauthCount: row.deauth_count,
        radarOnline: row.radar_online === 1,
        csiScore: row.csi_score,
        csiThreshold: row.csi_threshold,
        activeApCount: row.active_ap_count,
        outsideBatteryPct: row.outside_battery_pct,
        outsideBatteryV: row.outside_battery_v,
        mouthBtConnected: row.mouth_bt_connected === 1,
        mouthTargetSpeaker: row.mouth_target_speaker,
        activeSoundId: row.active_sound_id,
        activeSoundCrc32: activeSound?.crc32 ?? '',
        mouthSyncStatus: row.mouth_sync_status,
        mouthSyncedSoundId: row.mouth_synced_sound_id,
        localIp: row.local_ip,
        sensors: {
          laserEnabled: row.laser_enabled === 1,
          smokeEnabled: row.smoke_enabled === 1,
          wifiDetectionEnabled: row.wifi_detection_enabled === 1,
          jammingDetectionEnabled: row.jamming_detection_enabled === 1,
        },
        lastHeartbeatAt: row.last_heartbeat_at,
        offlineAlertSent: row.offline_alert_sent === 1,
        isOnline: row.last_heartbeat_at > 0 && now - row.last_heartbeat_at <= offlineTimeoutSec * 1000,
        offlineTimeoutSec,
      }
    : {
        armed: false,
        alarmActive: false,
        alarmReason: '',
        jammingDetected: false,
        jammingReason: '',
        deauthCount: 0,
        radarOnline: false,
        csiScore: 0,
        csiThreshold: 0.85,
        activeApCount: 1,
        outsideBatteryPct: 0,
        outsideBatteryV: 0,
        mouthBtConnected: false,
        mouthTargetSpeaker: '',
        activeSoundId: 'builtin-v1-siren',
        activeSoundCrc32: '',
        mouthSyncStatus: 'pending',
        mouthSyncedSoundId: '',
        localIp: '',
        sensors: {
          laserEnabled: true,
          smokeEnabled: true,
          wifiDetectionEnabled: true,
          jammingDetectionEnabled: true,
        },
        lastHeartbeatAt: 0,
        offlineAlertSent: false,
        isOnline: false,
        offlineTimeoutSec,
      };

  const pendingRows = await db.all<CommandRow>(
    `SELECT * FROM device_commands WHERE status = 'pending' ORDER BY created_at ASC LIMIT 20`
  );
  const pendingCommands: DeviceCommandDTO[] = pendingRows.map((cmd) => ({
    id: cmd.id,
    type: cmd.type,
    payload: cmd.payload_json ? (JSON.parse(cmd.payload_json) as Record<string, unknown>) : null,
    status: cmd.status,
    createdBy: cmd.created_by,
    createdAt: cmd.created_at,
    ackedAt: cmd.acked_at,
  }));

  const logRows = await db.all<LogRow>(
    `SELECT * FROM event_logs ORDER BY ts DESC, id DESC LIMIT 12`
  );
  const recentLogs: EventLogDTO[] = logRows.map((l) => ({
    id: l.id,
    ts: l.ts,
    severity: l.severity,
    source: l.source,
    event: l.event,
    details: l.details,
    actor: l.actor,
  }));

  const response: SystemStatusResponse = {
    device,
    activeSound,
    pendingCommands,
    recentLogs,
    serverTime: now,
    runtime: db.runtime,
  };
  return c.json(response);
});

systemRoutes.post('/commands', async (c) => {
  const db = c.get('db');
  const user = c.get('user')!;
  const body = await c.req.json<{
    type?: CommandType;
    payload?: Record<string, unknown>;
  }>().catch(() => null);

  const type = body?.type;
  if (!type || (!MEMBER_COMMANDS.has(type) && !ADMIN_COMMANDS.has(type))) {
    return c.json({ error: 'Invalid command type.' }, 400);
  }
  if (ADMIN_COMMANDS.has(type) && !isAdmin(user)) {
    return c.json({ error: 'Admin permission required for this command.' }, 403);
  }

  const now = Date.now();
  const payload = body?.payload ?? null;
  const cmdId = randomId('cmd');

  // Avoid queuing duplicate pending identical commands of simple types
  if (MEMBER_COMMANDS.has(type)) {
    await db.run(
      `DELETE FROM device_commands WHERE status = 'pending' AND type = ?`,
      [type]
    );
  }

  await db.run(
    `INSERT INTO device_commands (id, type, payload_json, status, created_by, created_at)
     VALUES (?, ?, ?, 'pending', ?, ?)`,
    [cmdId, type, payload ? JSON.stringify(payload) : null, user.username, now]
  );

  // Optimistically mirror sensor toggle changes for immediate UI responsiveness
  if (type === 'set_sensors' && payload) {
    const updates: string[] = [];
    const params: Array<number> = [];
    if (typeof payload.laserEnabled === 'boolean') {
      updates.push('laser_enabled = ?');
      params.push(payload.laserEnabled ? 1 : 0);
    }
    if (typeof payload.smokeEnabled === 'boolean') {
      updates.push('smoke_enabled = ?');
      params.push(payload.smokeEnabled ? 1 : 0);
    }
    if (typeof payload.wifiDetectionEnabled === 'boolean') {
      updates.push('wifi_detection_enabled = ?');
      params.push(payload.wifiDetectionEnabled ? 1 : 0);
    }
    if (typeof payload.jammingDetectionEnabled === 'boolean') {
      updates.push('jamming_detection_enabled = ?');
      params.push(payload.jammingDetectionEnabled ? 1 : 0);
    }
    if (updates.length > 0) {
      await db.run(`UPDATE device_state SET ${updates.join(', ')} WHERE id = 1`, params);
    }
  }

  const severity: LogSeverity = type === 'trigger_alarm' ? 'critical' : type === 'disarm' || type === 'stop_alarm' ? 'warn' : 'info';
  const labelMap: Record<CommandType, string> = {
    arm: 'Remote ARM queued',
    disarm: 'Remote DISARM queued',
    trigger_alarm: 'Remote PANIC ALARM queued',
    stop_alarm: 'Remote STOP ALARM queued',
    set_sensors: 'Sensor settings updated',
    select_sound: 'Alarm sound selection queued',
    test_sound: 'Speaker loudness test queued',
  };
  await appendLog(db, severity, 'user', labelMap[type], payload ? JSON.stringify(payload) : '', user.username, now);

  return c.json({ ok: true, id: cmdId, type, status: 'pending' }, 201);
});

systemRoutes.get('/logs', async (c) => {
  const db = c.get('db');
  const limitRaw = Number(c.req.query('limit') ?? '100');
  const limit = Math.max(1, Math.min(500, Number.isFinite(limitRaw) ? limitRaw : 100));
  const severity = c.req.query('severity');
  const source = c.req.query('source');

  const clauses: string[] = [];
  const params: Array<string | number> = [];

  if (severity && ['info', 'warn', 'critical'].includes(severity)) {
    clauses.push('severity = ?');
    params.push(severity);
  }
  if (source && ['device', 'user', 'cloud_watchdog', 'sound', 'auth'].includes(source)) {
    clauses.push('source = ?');
    params.push(source);
  }

  const where = clauses.length > 0 ? `WHERE ${clauses.join(' AND ')}` : '';
  params.push(limit);

  const rows = await db.all<LogRow>(
    `SELECT * FROM event_logs ${where} ORDER BY ts DESC, id DESC LIMIT ?`,
    params
  );

  return c.json({
    logs: rows.map((l): EventLogDTO => ({
      id: l.id,
      ts: l.ts,
      severity: l.severity,
      source: l.source,
      event: l.event,
      details: l.details,
      actor: l.actor,
    })),
  });
});
