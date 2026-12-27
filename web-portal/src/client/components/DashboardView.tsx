import { useCallback, useEffect, useState } from 'react';
import { api } from '../api.ts';
import { getDict, type Lang } from '../i18n.ts';
import type { SensorStates, SystemStatusResponse, UserPublic } from '../../shared/types.ts';

interface DashboardViewProps {
  lang: Lang;
  user: UserPublic;
  onOpenLogs: () => void;
  onOpenSounds: () => void;
}

function formatAge(ts: number, now: number, secLabel: string, minLabel: string, neverLabel: string) {
  if (!ts) return neverLabel;
  const diffSec = Math.max(0, Math.round((now - ts) / 1000));
  if (diffSec < 60) return `${diffSec}${secLabel}`;
  return `${Math.round(diffSec / 60)}${minLabel}`;
}

export function DashboardView({ lang, user, onOpenLogs, onOpenSounds }: DashboardViewProps) {
  const t = getDict(lang);
  const isAdmin = user.role === 'admin';
  const [status, setStatus] = useState<SystemStatusResponse | null>(null);
  const [toast, setToast] = useState<{ kind: 'ok' | 'error'; text: string } | null>(null);
  const [confirmPanic, setConfirmPanic] = useState(false);
  const [busyCmd, setBusyCmd] = useState<string | null>(null);

  const loadStatus = useCallback(async () => {
    try {
      const data = await api.status();
      setStatus(data);
    } catch {
      // keep last known status on transient poll errors
    }
  }, []);

  useEffect(() => {
    void loadStatus();
    const timer = setInterval(() => void loadStatus(), 3000);
    return () => clearInterval(timer);
  }, [loadStatus]);

  const showToast = (kind: 'ok' | 'error', text: string) => {
    setToast({ kind, text });
    setTimeout(() => setToast(null), 3200);
  };

  const runCommand = async (type: 'arm' | 'disarm' | 'trigger_alarm' | 'stop_alarm') => {
    setBusyCmd(type);
    try {
      await api.sendCommand(type);
      showToast('ok', t.commandQueued);
      await loadStatus();
    } catch (err) {
      showToast('error', err instanceof Error ? err.message : 'Command failed');
    } finally {
      setBusyCmd(null);
      setConfirmPanic(false);
    }
  };

  const toggleSensor = async (key: keyof SensorStates) => {
    if (!status || !isAdmin) return;
    const nextVal = !status.device.sensors[key];
    try {
      await api.sendCommand('set_sensors', { [key]: nextVal });
      await loadStatus();
    } catch (err) {
      showToast('error', err instanceof Error ? err.message : 'Failed to update sensor');
    }
  };

  if (!status) {
    return <div className="muted">{t.appName}...</div>;
  }

  const { device, activeSound, recentLogs, serverTime } = status;

  let bannerClass = 'status-disarmed';
  let bannerTitle = t.statusDisarmed;
  let bannerDot = 'dot-amber';
  let bannerDesc = device.isOnline
    ? `${t.lastSeen}: ${formatAge(device.lastHeartbeatAt, serverTime, t.secondsAgo, t.minutesAgo, t.neverConnected)}`
    : t.statusOfflineDesc;

  if (device.alarmActive) {
    bannerClass = 'status-alarm';
    bannerTitle = t.statusAlarm;
    bannerDot = 'dot-red';
    bannerDesc = device.alarmReason || bannerDesc;
  } else if (device.jammingDetected) {
    bannerClass = 'status-alarm';
    bannerTitle = t.statusJamming;
    bannerDot = 'dot-red';
    bannerDesc = device.jammingReason || t.jammingActive;
  } else if (!device.isOnline) {
    bannerClass = 'status-offline';
    bannerTitle = t.statusOffline;
    bannerDot = 'dot-muted';
  } else if (device.armed) {
    bannerClass = 'status-armed';
    bannerTitle = t.statusArmed;
    bannerDot = 'dot-green';
  }

  const csiPct = Math.round(Math.min(1, Math.max(0, device.csiScore)) * 100);
  const thrPct = Math.round(Math.min(1, Math.max(0, device.csiThreshold)) * 100);
  const csiColor =
    device.csiScore >= device.csiThreshold
      ? '#b91c1c'
      : device.csiScore >= device.csiThreshold * 0.7
        ? '#b45309'
        : '#15803d';

  const syncLabel =
    device.mouthSyncStatus === 'synced'
      ? t.syncSynced
      : device.mouthSyncStatus === 'syncing'
        ? t.syncSyncing
        : device.mouthSyncStatus === 'error'
          ? t.syncError
          : t.syncPending;

  const syncDot =
    device.mouthSyncStatus === 'synced'
      ? 'dot-green'
      : device.mouthSyncStatus === 'error'
        ? 'dot-red'
        : 'dot-amber';

  const syncTextColor =
    device.mouthSyncStatus === 'synced'
      ? 'var(--green-ink)'
      : device.mouthSyncStatus === 'error'
        ? 'var(--red-ink)'
        : 'var(--amber-ink)';

  const activeSoundName = activeSound
    ? lang === 'el' && activeSound.nameEl
      ? activeSound.nameEl
      : activeSound.name
    : device.activeSoundId;

  const zones: Array<{ key: keyof SensorStates; title: string; subtitle: string }> = [
    { key: 'laserEnabled', title: t.sensorLaser, subtitle: t.subLaser },
    { key: 'smokeEnabled', title: t.sensorSmoke, subtitle: t.subSmoke },
    {
      key: 'wifiDetectionEnabled',
      title: t.sensorWifiCsi,
      subtitle: `${t.subCsi} · ${device.activeApCount} AP`,
    },
    { key: 'jammingDetectionEnabled', title: t.sensorJamming, subtitle: t.subJamming },
  ];

  return (
    <div className="stack">
      {toast && (
        <div className={`alert ${toast.kind === 'ok' ? 'alert-ok' : 'alert-error'}`}>
          {toast.text}
        </div>
      )}

      <div className="grid-editorial">
        {/* Left primary column */}
        <div className="stack">
          {/* Quiet semantic status banner */}
          <section className={`status-banner ${bannerClass}`}>
            <div>
              <div className="eyebrow">
                <span className={`dot ${bannerDot}`} />
                {t.currentStateLabel} · {device.isOnline ? t.online : t.offline}
              </div>
              <h2 className="status-title">{bannerTitle}</h2>
              <p className="status-desc">{bannerDesc}</p>
            </div>

            <div className="status-actions">
              {!device.armed && (
                <button
                  type="button"
                  className="btn btn-green"
                  disabled={busyCmd !== null}
                  onClick={() => void runCommand('arm')}
                >
                  {t.btnArm}
                </button>
              )}
              {(device.armed || device.alarmActive) && (
                <button
                  type="button"
                  className="btn btn-ink"
                  disabled={busyCmd !== null}
                  onClick={() => void runCommand('disarm')}
                >
                  {t.btnDisarm}
                </button>
              )}
              {device.alarmActive ? (
                <button
                  type="button"
                  className="btn"
                  disabled={busyCmd !== null}
                  onClick={() => void runCommand('stop_alarm')}
                >
                  {t.btnStopAlarm}
                </button>
              ) : (
                <button
                  type="button"
                  className="btn btn-red-outline"
                  disabled={busyCmd !== null}
                  onClick={() => setConfirmPanic(true)}
                >
                  {t.btnTrigger}
                </button>
              )}
            </div>
          </section>

          {/* Protection Zones panel with slim integrated CSI bar */}
          <section className="panel">
            <div className="panel-header">
              <h3 className="panel-title">
                {t.sensorsTitle}
                {!isAdmin && <span className="tag">{t.adminOnlyToggle}</span>}
              </h3>
              <span className="muted" style={{ fontSize: '0.78rem', fontVariantNumeric: 'tabular-nums' }}>
                CSI: <strong>{device.csiScore.toFixed(2)}</strong> / {device.csiThreshold.toFixed(2)}
              </span>
            </div>

            <div className="csi-bar-wrap">
              <div className="meter-track" aria-label={t.csiDisturbance}>
                <div className="meter-fill" style={{ width: `${csiPct}%`, background: csiColor }} />
                <div className="meter-threshold" style={{ left: `${thrPct}%` }} />
              </div>
              <div style={{ fontSize: '0.72rem', color: 'var(--ink-dim)', marginTop: '0.35rem' }}>
                {t.csiLocalNote}
              </div>
            </div>

            <div>
              {zones.map((z) => {
                const on = device.sensors[z.key];
                return (
                  <div className="list-row" key={z.key}>
                    <div>
                      <div style={{ fontSize: '0.9rem', fontWeight: 550 }}>{z.title}</div>
                      <div style={{ fontSize: '0.78rem', color: 'var(--ink-muted)', marginTop: '0.12rem' }}>
                        {z.subtitle}
                      </div>
                    </div>
                    <button
                      type="button"
                      aria-label={z.title}
                      aria-pressed={on}
                      disabled={!isAdmin}
                      className={`switch ${on ? 'on' : ''}`}
                      onClick={() => void toggleSensor(z.key)}
                    />
                  </div>
                );
              })}
            </div>
          </section>

          {/* Recent Activity */}
          <section className="panel">
            <div className="panel-header">
              <h3 className="panel-title">{t.recentEvents}</h3>
              <button type="button" className="text-link" onClick={onOpenLogs}>
                {t.viewAllLogs}
              </button>
            </div>
            {recentLogs.length === 0 ? (
              <div className="panel-pad muted" style={{ fontSize: '0.86rem' }}>{t.noLogs}</div>
            ) : (
              <div>
                {recentLogs.slice(0, 6).map((log) => (
                  <div className="list-row" key={log.id} style={{ alignItems: 'flex-start', paddingBlock: '0.72rem' }}>
                    <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'flex-start', minWidth: 0 }}>
                      <span
                        className={`dot ${
                          log.severity === 'critical'
                            ? 'dot-red'
                            : log.severity === 'warn'
                              ? 'dot-amber'
                              : 'dot-muted'
                        }`}
                        style={{ marginTop: '0.42rem' }}
                      />
                      <div style={{ minWidth: 0 }}>
                        <div style={{ fontSize: '0.86rem', fontWeight: log.severity === 'critical' ? 600 : 500, color: log.severity === 'critical' ? 'var(--red-ink)' : 'var(--ink)' }}>
                          {log.event}
                        </div>
                        {log.details && (
                          <div style={{ fontSize: '0.77rem', color: 'var(--ink-muted)', marginTop: '0.12rem', wordBreak: 'break-word' }}>
                            {log.details}
                          </div>
                        )}
                      </div>
                    </div>
                    <span className="log-time">
                      {new Date(log.ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>

        {/* Right compact rail */}
        <aside className="stack">
          {/* Active Alarm Siren */}
          <section className="panel panel-pad stack-sm">
            <div style={{ fontSize: '0.76rem', fontWeight: 600, color: 'var(--ink-muted)', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
              {t.activeSound}
            </div>
            <div>
              <div style={{ fontSize: '0.96rem', fontWeight: 650, color: 'var(--ink)' }}>
                {activeSoundName}
              </div>
              {activeSound && (
                <div style={{ fontSize: '0.78rem', color: 'var(--ink-muted)', marginTop: '0.2rem', fontVariantNumeric: 'tabular-nums' }}>
                  {activeSound.durationSec.toFixed(1)}s · {(activeSound.sizeBytes / 1024).toFixed(1)} KB · Peak {activeSound.peakPercent.toFixed(0)}%
                </div>
              )}
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', fontSize: '0.8rem', fontWeight: 550, color: syncTextColor }}>
              <span className={`dot ${syncDot}`} />
              {syncLabel}
            </div>
            <div style={{ paddingTop: '0.35rem', borderTop: '1px solid var(--border)' }}>
              <button type="button" className="text-link" onClick={onOpenSounds}>
                {t.manageSounds}
              </button>
            </div>
          </section>

          {/* Hardware & RF Telemetry specs */}
          <section className="panel panel-pad">
            <h3 className="panel-title" style={{ marginBottom: '0.9rem' }}>{t.hardwareSpecsTitle}</h3>

            <div className="kv-row">
              <span className="kv-label">{t.outsideBattery}</span>
              <span className="kv-value">
                {device.outsideBatteryV > 0
                  ? `${device.outsideBatteryPct}% (${device.outsideBatteryV.toFixed(2)}V)`
                  : '—'}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.mouthSpeaker}</span>
              <span className="kv-value" style={{ color: device.mouthBtConnected ? 'var(--green-ink)' : 'var(--ink-muted)' }}>
                {device.mouthBtConnected ? t.connected : t.disconnected}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.deauthFrames}</span>
              <span className="kv-value" style={{ color: device.deauthCount > 0 || device.jammingDetected ? 'var(--red-ink)' : 'var(--ink)' }}>
                {device.deauthCount} · {device.jammingDetected ? t.jammingActive : t.jammingClear}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.radarNode}</span>
              <span className="kv-value" style={{ color: device.radarOnline ? 'var(--green-ink)' : 'var(--ink-muted)' }}>
                {device.radarOnline ? t.online : t.offline}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.deadManSwitch}</span>
              <span className="kv-value">
                {device.offlineTimeoutSec}s {t.limitLabel}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.lastSeen}</span>
              <span className="kv-value">
                {formatAge(device.lastHeartbeatAt, serverTime, t.secondsAgo, t.minutesAgo, t.neverConnected)}
              </span>
            </div>

            <div className="kv-row">
              <span className="kv-label">{t.localPortal}</span>
              <span className="kv-value mono">
                {device.localIp ? (
                  <a
                    href={`http://${device.localIp}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-link mono"
                    style={{ color: 'var(--ink)' }}
                  >
                    {device.localIp} ↗
                  </a>
                ) : (
                  '—'
                )}
              </span>
            </div>
          </section>

          <p style={{ margin: 0, fontSize: '0.76rem', lineHeight: 1.5, color: 'var(--ink-dim)', padding: '0 0.25rem' }}>
            {t.setupHintLocal}
          </p>
        </aside>
      </div>

      {/* Panic Alarm Confirmation Modal */}
      {confirmPanic && (
        <div className="modal-backdrop" onClick={() => setConfirmPanic(false)}>
          <div className="modal-card stack" onClick={(e) => e.stopPropagation()}>
            <h3 style={{ margin: 0, fontSize: '1.05rem', color: 'var(--red-ink)' }}>
              {t.confirmTriggerTitle}
            </h3>
            <p className="muted" style={{ margin: 0, fontSize: '0.87rem', lineHeight: 1.5 }}>
              {t.confirmTriggerBody}
            </p>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.55rem' }}>
              <button type="button" className="btn" onClick={() => setConfirmPanic(false)}>
                {t.cancel}
              </button>
              <button
                type="button"
                className="btn btn-red"
                onClick={() => void runCommand('trigger_alarm')}
              >
                {t.confirm}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
