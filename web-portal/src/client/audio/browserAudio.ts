import {
  bytesToBase64,
  decodeSecaAdpcm,
  encodeSecaAdpcm,
  masterAndNormalizePcm,
  measureFloatPcm,
  SECA_DEFAULT_SAMPLE_RATE,
} from '../../shared/adpcm.ts';

export interface DecodedClip {
  buffer: AudioBuffer;
  durationSec: number;
  peaks: number[];
}

export interface ProcessedClip {
  secaBytes: Uint8Array;
  base64: string;
  durationSec: number;
  sizeBytes: number;
  originalPeakPct: number;
  masteredPeakPct: number;
  masteredRmsPct: number;
  previewPcm: Int16Array;
  sampleRate: number;
}

export async function decodeAudioFile(file: File): Promise<DecodedClip> {
  const arrayBuf = await file.arrayBuffer();
  const ctx = new AudioContext();
  try {
    const buffer = await ctx.decodeAudioData(arrayBuf.slice(0));
    const peaks = computeWaveformPeaks(buffer, 120);
    return { buffer, durationSec: buffer.duration, peaks };
  } finally {
    await ctx.close().catch(() => {});
  }
}

export function computeWaveformPeaks(buffer: AudioBuffer, bars = 120): number[] {
  const ch0 = buffer.getChannelData(0);
  const blockSize = Math.max(1, Math.floor(ch0.length / bars));
  const peaks: number[] = [];
  for (let i = 0; i < bars; i++) {
    let max = 0;
    const start = i * blockSize;
    const end = Math.min(ch0.length, start + blockSize);
    for (let j = start; j < end; j++) {
      const a = Math.abs(ch0[j]);
      if (a > max) max = a;
    }
    peaks.push(max);
  }
  return peaks;
}

export async function processClipToSeca(
  source: AudioBuffer,
  startSec: number,
  endSec: number,
  sampleRate = SECA_DEFAULT_SAMPLE_RATE
): Promise<ProcessedClip> {
  const safeStart = Math.max(0, Math.min(startSec, source.duration - 0.2));
  const safeEnd = Math.max(safeStart + 0.2, Math.min(endSec, safeStart + 30, source.duration));
  const duration = safeEnd - safeStart;
  const frameCount = Math.max(1, Math.ceil(duration * sampleRate));

  const offline = new OfflineAudioContext(1, frameCount, sampleRate);
  const srcNode = offline.createBufferSource();
  srcNode.buffer = source;
  srcNode.connect(offline.destination);
  srcNode.start(0, safeStart, duration);

  const rendered = await offline.startRendering();
  const monoFloat = rendered.getChannelData(0);
  const origStats = measureFloatPcm(monoFloat);

  const mastered = masterAndNormalizePcm(monoFloat, 2.5, 0.989);
  let maxAbs = 0;
  let sumSq = 0;
  for (let i = 0; i < mastered.length; i++) {
    const a = Math.abs(mastered[i]);
    if (a > maxAbs) maxAbs = a;
    sumSq += mastered[i] * mastered[i];
  }
  const masteredPeakPct = Number(((maxAbs / 32767) * 100).toFixed(1));
  const masteredRmsPct = Number(((Math.sqrt(sumSq / mastered.length) / 32767) * 100).toFixed(1));

  const secaBytes = encodeSecaAdpcm(mastered, sampleRate);
  return {
    secaBytes,
    base64: bytesToBase64(secaBytes),
    durationSec: Number((mastered.length / sampleRate).toFixed(2)),
    sizeBytes: secaBytes.byteLength,
    originalPeakPct: Number(origStats.peakPercent.toFixed(1)),
    masteredPeakPct,
    masteredRmsPct,
    previewPcm: mastered,
    sampleRate,
  };
}

let activeCtx: AudioContext | null = null;
let activeSource: AudioBufferSourceNode | null = null;

export function stopAudioPreview(): void {
  if (activeSource) {
    try {
      activeSource.stop();
    } catch {
      // already stopped
    }
    activeSource.disconnect();
    activeSource = null;
  }
  if (activeCtx) {
    activeCtx.close().catch(() => {});
    activeCtx = null;
  }
}

export async function playPcmPreview(
  pcm: Int16Array,
  sampleRate: number,
  onEnded?: () => void
): Promise<void> {
  stopAudioPreview();
  const ctx = new AudioContext();
  const buf = ctx.createBuffer(1, pcm.length, sampleRate);
  const ch = buf.getChannelData(0);
  for (let i = 0; i < pcm.length; i++) {
    ch[i] = pcm[i] / 32768;
  }
  const src = ctx.createBufferSource();
  src.buffer = buf;
  const gain = ctx.createGain();
  // Comfortable browser preview level (actual Mouth hardware plays at 100% 0 dBFS!)
  gain.gain.value = 0.5;
  src.connect(gain);
  gain.connect(ctx.destination);
  src.onended = () => {
    if (activeSource === src) {
      stopAudioPreview();
      onEnded?.();
    }
  };
  activeCtx = ctx;
  activeSource = src;
  src.start();
}

export async function playSecaFromUrl(url: string, onEnded?: () => void): Promise<void> {
  const res = await fetch(url, { credentials: 'include' });
  if (!res.ok) throw new Error(`Failed to fetch audio (${res.status})`);
  const bytes = new Uint8Array(await res.arrayBuffer());
  const { pcm, sampleRate } = decodeSecaAdpcm(bytes);
  await playPcmPreview(pcm, sampleRate, onEnded);
}
