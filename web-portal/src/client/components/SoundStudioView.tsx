import { useCallback, useEffect, useRef, useState } from 'react';
import { Play, Radio, Square, Trash2, Upload } from 'lucide-react';
import { api } from '../api.ts';
import { getDict, type Lang } from '../i18n.ts';
import {
  decodeAudioFile,
  playPcmPreview,
  playSecaFromUrl,
  processClipToSeca,
  stopAudioPreview,
  type DecodedClip,
  type ProcessedClip,
} from '../audio/browserAudio.ts';
import type { AlarmSoundMeta, UserPublic } from '../../shared/types.ts';

interface SoundStudioViewProps {
  lang: Lang;
  user: UserPublic;
  theme: 'light' | 'dark';
}

export function SoundStudioView({ lang, user, theme }: SoundStudioViewProps) {
  const t = getDict(lang);
  const isAdmin = user.role === 'admin';

  const [sounds, setSounds] = useState<AlarmSoundMeta[]>([]);
  const [activeSoundId, setActiveSoundId] = useState('builtin-v1-siren');
  const [mouthSyncStatus, setMouthSyncStatus] = useState('pending');
  const [playingId, setPlayingId] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'error'; text: string } | null>(null);

  // Upload & trim state
  const [decoded, setDecoded] = useState<DecodedClip | null>(null);
  const [processed, setProcessed] = useState<ProcessedClip | null>(null);
  const [uploadName, setUploadName] = useState('');
  const [trimStart, setTrimStart] = useState(0);
  const [trimEnd, setTrimEnd] = useState(10);
  const [processing, setProcessing] = useState(false);
  const [uploading, setUploading] = useState(false);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  const loadSounds = useCallback(async () => {
    try {
      const data = await api.sounds();
      setSounds(data.sounds);
      setActiveSoundId(data.activeSoundId);
      setMouthSyncStatus(data.mouthSyncStatus);
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Failed to load sounds' });
    }
  }, []);

  useEffect(() => {
    void loadSounds();
    return () => stopAudioPreview();
  }, [loadSounds]);

  // Draw waveform in Nordic Paper & Ink palette
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas || !decoded) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const w = canvas.width;
    const h = canvas.height;
    const isDark = theme === 'dark';
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = isDark ? '#111110' : '#f7f6f2';
    ctx.fillRect(0, 0, w, h);

    const startRatio = trimStart / decoded.durationSec;
    const endRatio = trimEnd / decoded.durationSec;
    ctx.fillStyle = isDark ? 'rgba(34, 197, 94, 0.14)' : 'rgba(21, 128, 61, 0.12)';
    ctx.fillRect(startRatio * w, 0, (endRatio - startRatio) * w, h);

    const barW = w / decoded.peaks.length;
    decoded.peaks.forEach((p, idx) => {
      const x = idx * barW;
      const midRatio = idx / decoded.peaks.length;
      const inWindow = midRatio >= startRatio && midRatio <= endRatio;
      const barH = Math.max(2, p * (h - 14));
      ctx.fillStyle = inWindow ? (isDark ? '#22c55e' : '#15803d') : (isDark ? '#3a3a35' : '#d4cfc5');
      ctx.fillRect(x + 1, (h - barH) / 2, Math.max(1, barW - 2), barH);
    });
  }, [decoded, trimStart, trimEnd, theme]);

  useEffect(() => {
    if (!decoded) {
      setProcessed(null);
      return;
    }
    let cancelled = false;
    setProcessing(true);
    processClipToSeca(decoded.buffer, trimStart, trimEnd)
      .then((res) => {
        if (!cancelled) setProcessed(res);
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setProcessing(false);
      });
    return () => {
      cancelled = true;
    };
  }, [decoded, trimStart, trimEnd]);

  const handleTogglePlay = async (sound: AlarmSoundMeta) => {
    if (playingId === sound.id) {
      stopAudioPreview();
      setPlayingId(null);
      return;
    }
    try {
      setPlayingId(sound.id);
      await playSecaFromUrl(`/api/sounds/${encodeURIComponent(sound.id)}/audio`, () => {
        setPlayingId(null);
      });
    } catch (err) {
      setPlayingId(null);
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Preview failed' });
    }
  };

  const handleSelect = async (id: string) => {
    try {
      await api.selectSound(id);
      setFeedback({ kind: 'ok', text: t.commandQueued });
      await loadSounds();
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Select failed' });
    }
  };

  const handleTestOnSpeaker = async (id: string) => {
    try {
      await api.sendCommand('test_sound', { soundId: id });
      setFeedback({ kind: 'ok', text: t.commandQueued });
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Test command failed' });
    }
  };

  const handleDelete = async (id: string) => {
    if (!window.confirm(t.deleteConfirm)) return;
    try {
      await api.deleteSound(id);
      await loadSounds();
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Delete failed' });
    }
  };

  const handleFileChange = async (file: File | undefined) => {
    if (!file) return;
    setFeedback(null);
    try {
      const clip = await decodeAudioFile(file);
      setDecoded(clip);
      setTrimStart(0);
      setTrimEnd(Number(Math.min(clip.durationSec, 15).toFixed(1)));
      const cleanName = file.name.replace(/\.[^.]+$/, '').slice(0, 40);
      setUploadName(cleanName);
    } catch {
      setFeedback({ kind: 'error', text: 'Could not decode that audio file in the browser.' });
    }
  };

  const handlePreviewProcessed = async () => {
    if (!processed) return;
    if (playingId === '__upload__') {
      stopAudioPreview();
      setPlayingId(null);
      return;
    }
    setPlayingId('__upload__');
    await playPcmPreview(processed.previewPcm, processed.sampleRate, () => setPlayingId(null));
  };

  const handleUpload = async () => {
    if (!processed || uploadName.trim().length < 2) return;
    setUploading(true);
    setFeedback(null);
    try {
      await api.uploadSound(uploadName.trim(), processed.base64);
      setFeedback({ kind: 'ok', text: t.uploadSuccess });
      setDecoded(null);
      setProcessed(null);
      setUploadName('');
      stopAudioPreview();
      setPlayingId(null);
      await loadSounds();
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof Error ? err.message : 'Upload failed' });
    } finally {
      setUploading(false);
    }
  };

  const builtins = sounds.filter((s) => s.isBuiltin);
  const customs = sounds.filter((s) => !s.isBuiltin);

  const renderSoundRow = (s: AlarmSoundMeta) => {
    const isActive = s.id === activeSoundId;
    const isPlaying = playingId === s.id;
    const displayName = lang === 'el' && s.nameEl ? s.nameEl : s.name;

    return (
      <div
        className={`list-row ${isActive ? 'list-row-active' : ''}`}
        style={{ flexWrap: 'wrap', gap: '0.75rem' }}
        key={s.id}
      >
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', flexWrap: 'wrap', fontWeight: 600, fontSize: '0.92rem' }}>
            <span className={`dot ${isActive ? 'dot-green' : 'dot-muted'}`} />
            <span>{displayName}</span>
            {isActive && <span className="tag tag-green">{t.badgeActive}</span>}
            <span className={`tag ${s.isBuiltin ? '' : 'tag-amber'}`}>
              {s.isBuiltin ? t.badgeBuiltin : t.badgeCustom}
            </span>
          </div>
          <div className="sound-meta">
            <span>{s.durationSec.toFixed(1)}s</span>
            <span>{(s.sizeBytes / 1024).toFixed(1)} KB</span>
            <span>Peak {s.peakPercent.toFixed(0)}%</span>
            <span className="mono">CRC {s.crc32}</span>
            {isActive && (
              <span style={{ color: mouthSyncStatus === 'synced' ? 'var(--green-ink)' : 'var(--amber-ink)', fontWeight: 550 }}>
                {mouthSyncStatus === 'synced' ? t.syncSynced : t.syncPending}
              </span>
            )}
          </div>
        </div>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: '0.4rem' }}>
          <button type="button" className="btn btn-sm" onClick={() => void handleTogglePlay(s)}>
            {isPlaying ? <Square size={13} /> : <Play size={13} />}
            {isPlaying ? t.btnStopPreview : t.btnPreview}
          </button>
          {isAdmin && !isActive && (
            <button type="button" className="btn btn-sm btn-green" onClick={() => void handleSelect(s.id)}>
              {t.btnSelect}
            </button>
          )}
          {isAdmin && isActive && (
            <button type="button" className="btn btn-sm btn-ink" onClick={() => void handleTestOnSpeaker(s.id)}>
              <Radio size={13} />
              {t.btnTestSpeaker}
            </button>
          )}
          {isAdmin && !s.isBuiltin && (
            <button type="button" className="btn btn-sm btn-red-outline" onClick={() => void handleDelete(s.id)} aria-label={t.btnDelete}>
              <Trash2 size={13} />
            </button>
          )}
        </div>
      </div>
    );
  };

  return (
    <div className="stack">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', flexWrap: 'wrap', gap: '0.75rem' }}>
        <div>
          <h2 className="page-heading">{t.soundsTitle}</h2>
          <p className="muted" style={{ margin: '0.25rem 0 0', fontSize: '0.86rem' }}>{t.soundsSubtitle}</p>
        </div>
        <span className="tag tag-red">{t.loudnessMaxBadge}</span>
      </div>

      {feedback && (
        <div className={`alert ${feedback.kind === 'ok' ? 'alert-ok' : 'alert-error'}`}>
          {feedback.text}
        </div>
      )}

      {/* Upload & Master Studio (Admin only) */}
      {isAdmin && (
        <section className="panel panel-pad stack">
          <div>
            <h3 className="panel-title"><Upload size={15} /> {t.uploadTitle}</h3>
            <p className="muted" style={{ margin: '0.3rem 0 0', fontSize: '0.83rem' }}>{t.uploadDesc}</p>
          </div>

          <div style={{ display: 'flex', gap: '0.75rem', alignItems: 'center', flexWrap: 'wrap' }}>
            <label className="btn btn-ink" style={{ cursor: 'pointer' }}>
              <Upload size={14} />
              {t.chooseAudioFile}
              <input
                type="file"
                accept="audio/*"
                style={{ display: 'none' }}
                onChange={(e) => void handleFileChange(e.target.files?.[0])}
              />
            </label>
            {decoded && (
              <span className="muted" style={{ fontSize: '0.82rem' }}>
                {decoded.durationSec.toFixed(1)}s source
              </span>
            )}
          </div>

          {decoded && (
            <div className="stack" style={{ gap: '0.85rem' }}>
              <canvas ref={canvasRef} width={760} height={92} className="waveform-canvas" />

              <div className="grid-3">
                <div className="field">
                  <label>{t.trimStart}: {trimStart.toFixed(1)}s</label>
                  <input
                    type="range"
                    min={0}
                    max={Math.max(0, decoded.durationSec - 0.5)}
                    step={0.1}
                    value={trimStart}
                    onChange={(e) => {
                      const nextStart = Number(e.target.value);
                      setTrimStart(nextStart);
                      if (trimEnd <= nextStart + 0.5) {
                        setTrimEnd(Math.min(decoded.durationSec, nextStart + 1));
                      } else if (trimEnd - nextStart > 30) {
                        setTrimEnd(nextStart + 30);
                      }
                    }}
                  />
                </div>

                <div className="field">
                  <label>{t.trimEnd}: {trimEnd.toFixed(1)}s</label>
                  <input
                    type="range"
                    min={Math.min(decoded.durationSec, trimStart + 0.5)}
                    max={Math.min(decoded.durationSec, trimStart + 30)}
                    step={0.1}
                    value={trimEnd}
                    onChange={(e) => setTrimEnd(Number(e.target.value))}
                  />
                </div>

                <div className="field">
                  <label>{t.soundNameLabel}</label>
                  <input
                    className="input"
                    type="text"
                    maxLength={60}
                    placeholder={t.soundNamePlaceholder}
                    value={uploadName}
                    onChange={(e) => setUploadName(e.target.value)}
                  />
                </div>
              </div>

              {processed && (
                <div className="grid-4">
                  <div className="metric-tile">
                    <div className="metric-label">{t.durationLabel}</div>
                    <div className="metric-val">{processed.durationSec.toFixed(1)}s</div>
                  </div>
                  <div className="metric-tile">
                    <div className="metric-label">{t.originalPeak}</div>
                    <div className="metric-val">{processed.originalPeakPct.toFixed(1)}%</div>
                  </div>
                  <div className="metric-tile">
                    <div className="metric-label">{t.masteredPeak}</div>
                    <div className="metric-val" style={{ color: 'var(--green-ink)' }}>
                      {processed.masteredPeakPct.toFixed(1)}%
                    </div>
                  </div>
                  <div className="metric-tile">
                    <div className="metric-label">{t.estSize}</div>
                    <div className="metric-val">{(processed.sizeBytes / 1024).toFixed(1)} KB</div>
                  </div>
                </div>
              )}

              <div style={{ display: 'flex', gap: '0.55rem', flexWrap: 'wrap' }}>
                <button
                  type="button"
                  className="btn"
                  disabled={!processed || processing}
                  onClick={() => void handlePreviewProcessed()}
                >
                  {playingId === '__upload__' ? <Square size={14} /> : <Play size={14} />}
                  {playingId === '__upload__' ? t.btnStopPreview : t.btnProcessPreview}
                </button>
                <button
                  type="button"
                  className="btn btn-green"
                  disabled={!processed || processing || uploading || uploadName.trim().length < 2}
                  onClick={() => void handleUpload()}
                >
                  <Upload size={14} />
                  {uploading ? t.uploading : t.btnUploadSound}
                </button>
              </div>
            </div>
          )}
        </section>
      )}

      {/* Built-in Defaults */}
      <section className="panel">
        <div className="panel-header">
          <h3 className="panel-title">{t.builtinsHeader}</h3>
        </div>
        {builtins.map(renderSoundRow)}
      </section>

      {/* Custom Library */}
      <section className="panel">
        <div className="panel-header">
          <h3 className="panel-title">{t.customHeader}</h3>
        </div>
        {customs.length === 0 ? (
          <div className="panel-pad muted" style={{ fontSize: '0.86rem' }}>{t.noCustomSounds}</div>
        ) : (
          customs.map(renderSoundRow)
        )}
      </section>
    </div>
  );
}
