export type UserRole = 'admin' | 'member';

export interface UserPublic {
  id: string;
  username: string;
  displayName: string;
  role: UserRole;
  isActive: boolean;
  createdAt: number;
  lastLoginAt: number | null;
}

export type MouthSyncStatus = 'synced' | 'pending' | 'syncing' | 'error';

export interface SensorStates {
  laserEnabled: boolean;
  smokeEnabled: boolean;
  wifiDetectionEnabled: boolean;
  jammingDetectionEnabled: boolean;
}

export interface DeviceStateDTO {
  armed: boolean;
  alarmActive: boolean;
  alarmReason: string;
  jammingDetected: boolean;
  jammingReason: string;
  deauthCount: number;
  radarOnline: boolean;
  csiScore: number;
  csiThreshold: number;
  activeApCount: number;
  outsideBatteryPct: number;
  outsideBatteryV: number;
  mouthBtConnected: boolean;
  mouthTargetSpeaker: string;
  activeSoundId: string;
  activeSoundCrc32: string;
  mouthSyncStatus: MouthSyncStatus;
  mouthSyncedSoundId: string;
  localIp: string;
  sensors: SensorStates;
  lastHeartbeatAt: number;
  offlineAlertSent: boolean;
  isOnline: boolean;
  offlineTimeoutSec: number;
}

export type CommandType =
  | 'arm'
  | 'disarm'
  | 'trigger_alarm'
  | 'stop_alarm'
  | 'set_sensors'
  | 'select_sound'
  | 'test_sound';

export interface DeviceCommandDTO {
  id: string;
  type: CommandType;
  payload: Record<string, unknown> | null;
  status: 'pending' | 'acked' | 'failed';
  createdBy: string;
  createdAt: number;
  ackedAt: number | null;
}

export interface AlarmSoundMeta {
  id: string;
  name: string;
  nameEl: string | null;
  isBuiltin: boolean;
  durationSec: number;
  sampleRate: number;
  sizeBytes: number;
  crc32: string;
  peakPercent: number;
  createdAt: number;
  createdBy: string | null;
}

export type LogSeverity = 'info' | 'warn' | 'critical';
export type LogSource = 'device' | 'user' | 'cloud_watchdog' | 'sound' | 'auth';

export interface EventLogDTO {
  id: number;
  ts: number;
  severity: LogSeverity;
  source: LogSource;
  event: string;
  details: string;
  actor: string | null;
}

export interface SystemStatusResponse {
  device: DeviceStateDTO;
  activeSound: AlarmSoundMeta | null;
  pendingCommands: DeviceCommandDTO[];
  recentLogs: EventLogDTO[];
  serverTime: number;
  runtime: 'cloudflare-workers' | 'node-sqlite';
}

export interface AdminSettingsDTO {
  telegramConfigured: boolean;
  telegramChatId: string;
  offlineTimeoutSec: number;
  deviceKeyPreview: string;
  runtime: 'cloudflare-workers' | 'node-sqlite';
}

export interface HeartbeatPayload {
  armed: boolean;
  alarmActive: boolean;
  alarmReason?: string;
  jammingDetected?: boolean;
  jammingReason?: string;
  deauthCount?: number;
  radarOnline?: boolean;
  csiScore?: number;
  csiThreshold?: number;
  activeApCount?: number;
  outsideBatteryPct?: number;
  outsideBatteryV?: number;
  mouthBtConnected?: boolean;
  mouthTargetSpeaker?: string;
  mouthSyncedSoundId?: string;
  mouthSyncStatus?: MouthSyncStatus;
  localIp?: string;
  sensors?: Partial<SensorStates>;
  events?: Array<{
    severity: LogSeverity;
    event: string;
    details?: string;
    ts?: number;
  }>;
}

export interface HeartbeatResponse {
  ok: true;
  serverTime: number;
  pendingCommands: Array<{
    id: string;
    type: CommandType;
    payload: Record<string, unknown> | null;
  }>;
  activeSound: {
    id: string;
    name: string;
    crc32: string;
    sizeBytes: number;
    downloadUrl: string;
  } | null;
}
