export const SCHEMA_STATEMENTS: string[] = [
  `CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    username TEXT UNIQUE NOT NULL,
    display_name TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('admin', 'member')),
    is_active INTEGER NOT NULL DEFAULT 1,
    created_at INTEGER NOT NULL,
    last_login_at INTEGER
  )`,
  `CREATE TABLE IF NOT EXISTS sessions (
    token_hash TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at INTEGER NOT NULL,
    created_at INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_exp ON sessions(expires_at)`,
  `CREATE TABLE IF NOT EXISTS device_state (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    armed INTEGER NOT NULL DEFAULT 0,
    alarm_active INTEGER NOT NULL DEFAULT 0,
    alarm_reason TEXT NOT NULL DEFAULT '',
    jamming_detected INTEGER NOT NULL DEFAULT 0,
    jamming_reason TEXT NOT NULL DEFAULT '',
    deauth_count INTEGER NOT NULL DEFAULT 0,
    radar_online INTEGER NOT NULL DEFAULT 0,
    csi_score REAL NOT NULL DEFAULT 0,
    csi_threshold REAL NOT NULL DEFAULT 0.85,
    active_ap_count INTEGER NOT NULL DEFAULT 1,
    outside_battery_pct INTEGER NOT NULL DEFAULT 0,
    outside_battery_v REAL NOT NULL DEFAULT 0,
    mouth_bt_connected INTEGER NOT NULL DEFAULT 0,
    mouth_target_speaker TEXT NOT NULL DEFAULT '',
    active_sound_id TEXT NOT NULL DEFAULT 'builtin-v1-siren',
    mouth_sync_status TEXT NOT NULL DEFAULT 'pending',
    mouth_synced_sound_id TEXT NOT NULL DEFAULT '',
    local_ip TEXT NOT NULL DEFAULT '',
    laser_enabled INTEGER NOT NULL DEFAULT 1,
    smoke_enabled INTEGER NOT NULL DEFAULT 1,
    wifi_detection_enabled INTEGER NOT NULL DEFAULT 1,
    jamming_detection_enabled INTEGER NOT NULL DEFAULT 1,
    last_heartbeat_at INTEGER NOT NULL DEFAULT 0,
    offline_alert_sent INTEGER NOT NULL DEFAULT 0
  )`,
  `CREATE TABLE IF NOT EXISTS device_commands (
    id TEXT PRIMARY KEY,
    type TEXT NOT NULL,
    payload_json TEXT,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'acked', 'failed')),
    created_by TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    acked_at INTEGER
  )`,
  `CREATE INDEX IF NOT EXISTS idx_cmd_status ON device_commands(status, created_at)`,
  `CREATE TABLE IF NOT EXISTS event_logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ts INTEGER NOT NULL,
    severity TEXT NOT NULL CHECK (severity IN ('info', 'warn', 'critical')),
    source TEXT NOT NULL,
    event TEXT NOT NULL,
    details TEXT NOT NULL DEFAULT '',
    actor TEXT
  )`,
  `CREATE INDEX IF NOT EXISTS idx_logs_ts ON event_logs(ts DESC)`,
  `CREATE TABLE IF NOT EXISTS alarm_sounds (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    name_el TEXT,
    is_builtin INTEGER NOT NULL DEFAULT 0,
    duration_sec REAL NOT NULL,
    sample_rate INTEGER NOT NULL,
    size_bytes INTEGER NOT NULL,
    crc32 TEXT NOT NULL,
    peak_percent REAL NOT NULL DEFAULT 99.0,
    audio_blob BLOB NOT NULL,
    created_at INTEGER NOT NULL,
    created_by TEXT
  )`,
  `CREATE TABLE IF NOT EXISTS system_config (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
  )`,
];
