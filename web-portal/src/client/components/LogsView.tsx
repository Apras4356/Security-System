import { useCallback, useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { api } from '../api.ts';
import { getDict, type Lang } from '../i18n.ts';
import type { EventLogDTO } from '../../shared/types.ts';

interface LogsViewProps {
  lang: Lang;
}

export function LogsView({ lang }: LogsViewProps) {
  const t = getDict(lang);
  const [logs, setLogs] = useState<EventLogDTO[]>([]);
  const [severity, setSeverity] = useState<string>('');
  const [loading, setLoading] = useState(false);

  const loadLogs = useCallback(async () => {
    setLoading(true);
    try {
      const res = await api.logs({ severity: severity || undefined, limit: 200 });
      setLogs(res.logs);
    } finally {
      setLoading(false);
    }
  }, [severity]);

  useEffect(() => {
    void loadLogs();
  }, [loadLogs]);

  return (
    <div className="stack">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
        <h2 className="page-heading">{t.logsTitle}</h2>
        <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap' }}>
          {(
            [
              ['', t.filterAll],
              ['critical', t.filterCritical],
              ['warn', t.filterWarn],
              ['info', t.filterInfo],
            ] as const
          ).map(([val, label]) => (
            <button
              key={val || 'all'}
              type="button"
              className={`btn btn-sm ${severity === val ? 'btn-ink' : ''}`}
              onClick={() => setSeverity(val)}
            >
              {label}
            </button>
          ))}
          <button type="button" className="btn btn-sm" onClick={() => void loadLogs()} disabled={loading}>
            <RefreshCw size={13} />
            {t.refresh}
          </button>
        </div>
      </div>

      <section className="panel">
        {logs.length === 0 ? (
          <div className="panel-pad muted" style={{ fontSize: '0.86rem' }}>{t.noLogs}</div>
        ) : (
          logs.map((log) => (
            <div className="list-row" key={log.id} style={{ alignItems: 'flex-start' }}>
              <div style={{ display: 'flex', gap: '0.65rem', alignItems: 'flex-start', minWidth: 0 }}>
                <span
                  className={`dot ${
                    log.severity === 'critical'
                      ? 'dot-red'
                      : log.severity === 'warn'
                        ? 'dot-amber'
                        : 'dot-muted'
                  }`}
                  style={{ marginTop: '0.45rem' }}
                />
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontWeight: 550, display: 'flex', alignItems: 'center', gap: '0.45rem', flexWrap: 'wrap', fontSize: '0.88rem' }}>
                    <span style={{ color: log.severity === 'critical' ? 'var(--red-ink)' : 'var(--ink)' }}>
                      {log.event}
                    </span>
                    <span className="tag">{log.source}</span>
                  </div>
                  {(log.details || log.actor) && (
                    <div className="muted" style={{ fontSize: '0.79rem', marginTop: '0.15rem', wordBreak: 'break-word' }}>
                      {log.details} {log.actor ? `(${log.actor})` : ''}
                    </div>
                  )}
                </div>
              </div>
              <span className="log-time">{new Date(log.ts).toLocaleString()}</span>
            </div>
          ))
        )}
      </section>
    </div>
  );
}
