import { crc32Hex, crc32Uint32 } from './crc32.js';

export const SECA_MAGIC = [0x53, 0x45, 0x43, 0x41] as const; // "SECA"
export const SECA_VERSION = 1;
export const SECA_HEADER_BYTES = 16;
export const SECA_DEFAULT_SAMPLE_RATE = 22050;
export const SECA_MAX_UPLOAD_BYTES = 400 * 1024; // ~36 seconds @ 22.05kHz mono ADPCM
export const SECA_MAX_DURATION_SEC = 32;

// Standard Intel/DVI IMA-ADPCM tables
const IMA_INDEX_TABLE = new Int8Array([
  -1, -1, -1, -1, 2, 4, 6, 8,
  -1, -1, -1, -1, 2, 4, 6, 8,
]);

const IMA_STEP_TABLE = new Int16Array([
  7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
  19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
  50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
  130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
  337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
  876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
  2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
  5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
  15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
]);

export interface SecaHeader {
  version: number;
  channels: number;
  sampleRate: number;
  totalSamples: number;
  payloadCrc32: number;
  payloadCrc32Hex: string;
  durationSec: number;
}

export interface LoudnessStats {
  peakRatio: number;
  rmsRatio: number;
  peakPercent: number;
  rmsPercent: number;
}

export function measureFloatPcm(samples: Float32Array): LoudnessStats {
  let maxAbs = 0;
  let sumSq = 0;
  for (let i = 0; i < samples.length; i++) {
    const a = Math.abs(samples[i]);
    if (a > maxAbs) maxAbs = a;
    sumSq += samples[i] * samples[i];
  }
  const rms = samples.length > 0 ? Math.sqrt(sumSq / samples.length) : 0;
  return {
    peakRatio: maxAbs,
    rmsRatio: rms,
    peakPercent: Math.min(100, maxAbs * 100),
    rmsPercent: Math.min(100, rms * 100),
  };
}

/**
 * Removes DC offset, normalizes gain, applies gentle tanh soft-clipping loudness
 * maximization so quiet clips become loud alarm sirens, and caps peak at ~99% (32400).
 */
export function masterAndNormalizePcm(
  input: Float32Array,
  driveFactor = 2.4,
  targetPeak = 0.989
): Int16Array {
  const n = input.length;
  const out = new Int16Array(n);
  if (n === 0) return out;

  // 1. Remove DC offset
  let sum = 0;
  for (let i = 0; i < n; i++) sum += input[i];
  const mean = sum / n;

  // 2. Measure peak after DC removal
  let peak = 0;
  for (let i = 0; i < n; i++) {
    const a = Math.abs(input[i] - mean);
    if (a > peak) peak = a;
  }
  if (peak < 1e-6) return out;

  // 3. Pre-normalize to full scale, then soft-limit for loud perceived RMS
  const invPeak = 1 / peak;
  const norm = Math.tanh(driveFactor);
  let postPeak = 0;
  const temp = new Float32Array(n);

  for (let i = 0; i < n; i++) {
    const centered = (input[i] - mean) * invPeak;
    const limited = Math.tanh(centered * driveFactor) / norm;
    temp[i] = limited;
    const a = Math.abs(limited);
    if (a > postPeak) postPeak = a;
  }

  const finalScale = postPeak > 1e-6 ? (32767 * targetPeak) / postPeak : 0;
  for (let i = 0; i < n; i++) {
    const v = Math.round(temp[i] * finalScale);
    out[i] = v > 32767 ? 32767 : v < -32768 ? -32768 : v;
  }
  return out;
}

function encodeImaSample(
  sample: number,
  state: { predictor: number; stepIndex: number }
): number {
  const step = IMA_STEP_TABLE[state.stepIndex];
  let diff = sample - state.predictor;
  let nibble = 0;

  if (diff < 0) {
    nibble = 8;
    diff = -diff;
  }

  let delta = step >> 3;
  if (diff >= step) {
    nibble |= 4;
    diff -= step;
    delta += step;
  }
  if (diff >= step >> 1) {
    nibble |= 2;
    diff -= step >> 1;
    delta += step >> 1;
  }
  if (diff >= step >> 2) {
    nibble |= 1;
    delta += step >> 2;
  }

  state.predictor += nibble & 8 ? -delta : delta;
  if (state.predictor > 32767) state.predictor = 32767;
  else if (state.predictor < -32768) state.predictor = -32768;

  state.stepIndex += IMA_INDEX_TABLE[nibble];
  if (state.stepIndex < 0) state.stepIndex = 0;
  else if (state.stepIndex > 88) state.stepIndex = 88;

  return nibble & 0x0f;
}

function decodeImaNibble(
  nibble: number,
  state: { predictor: number; stepIndex: number }
): number {
  const step = IMA_STEP_TABLE[state.stepIndex];
  let delta = step >> 3;
  if (nibble & 4) delta += step;
  if (nibble & 2) delta += step >> 1;
  if (nibble & 1) delta += step >> 2;

  state.predictor += nibble & 8 ? -delta : delta;
  if (state.predictor > 32767) state.predictor = 32767;
  else if (state.predictor < -32768) state.predictor = -32768;

  state.stepIndex += IMA_INDEX_TABLE[nibble & 0x0f];
  if (state.stepIndex < 0) state.stepIndex = 0;
  else if (state.stepIndex > 88) state.stepIndex = 88;

  return state.predictor;
}

export function encodeSecaAdpcm(
  pcm: Int16Array,
  sampleRate = SECA_DEFAULT_SAMPLE_RATE
): Uint8Array {
  const totalSamples = pcm.length;
  const payloadBytes = Math.ceil(totalSamples / 2);
  const out = new Uint8Array(SECA_HEADER_BYTES + payloadBytes);

  const state = { predictor: 0, stepIndex: 0 };
  let byteOffset = SECA_HEADER_BYTES;
  for (let i = 0; i < totalSamples; i += 2) {
    const low = encodeImaSample(pcm[i], state);
    const high = i + 1 < totalSamples ? encodeImaSample(pcm[i + 1], state) : 0;
    out[byteOffset++] = (high << 4) | low;
  }

  const crc = crc32Uint32(out, SECA_HEADER_BYTES, out.length);
  const view = new DataView(out.buffer, out.byteOffset, out.byteLength);

  out[0] = SECA_MAGIC[0];
  out[1] = SECA_MAGIC[1];
  out[2] = SECA_MAGIC[2];
  out[3] = SECA_MAGIC[3];
  out[4] = SECA_VERSION;
  out[5] = 1; // mono
  view.setUint16(6, sampleRate, true);
  view.setUint32(8, totalSamples, true);
  view.setUint32(12, crc, true);

  return out;
}

export function parseSecaHeader(data: Uint8Array): SecaHeader {
  if (data.byteLength < SECA_HEADER_BYTES) {
    throw new Error('Audio file is too small to be a valid SECA container.');
  }
  if (
    data[0] !== SECA_MAGIC[0] ||
    data[1] !== SECA_MAGIC[1] ||
    data[2] !== SECA_MAGIC[2] ||
    data[3] !== SECA_MAGIC[3]
  ) {
    throw new Error('Invalid SECA magic header.');
  }
  const view = new DataView(data.buffer, data.byteOffset, data.byteLength);
  const version = data[4];
  const channels = data[5];
  const sampleRate = view.getUint16(6, true);
  const totalSamples = view.getUint32(8, true);
  const payloadCrc32 = view.getUint32(12, true);

  if (version !== SECA_VERSION) {
    throw new Error(`Unsupported SECA version: ${version}`);
  }
  if (channels !== 1) {
    throw new Error(`Unsupported channel count: ${channels} (expected mono)`);
  }
  if (sampleRate < 8000 || sampleRate > 48000) {
    throw new Error(`Invalid sample rate: ${sampleRate}`);
  }
  const expectedPayload = Math.ceil(totalSamples / 2);
  if (data.byteLength - SECA_HEADER_BYTES < expectedPayload) {
    throw new Error('SECA payload is truncated.');
  }

  const actualCrc = crc32Uint32(data, SECA_HEADER_BYTES, data.byteLength);
  if (actualCrc !== payloadCrc32) {
    throw new Error('SECA payload CRC32 mismatch.');
  }

  return {
    version,
    channels,
    sampleRate,
    totalSamples,
    payloadCrc32,
    payloadCrc32Hex: crc32Hex(data, SECA_HEADER_BYTES, data.byteLength),
    durationSec: totalSamples / sampleRate,
  };
}

export function decodeSecaAdpcm(data: Uint8Array): { sampleRate: number; pcm: Int16Array } {
  const header = parseSecaHeader(data);
  const pcm = new Int16Array(header.totalSamples);
  const state = { predictor: 0, stepIndex: 0 };

  let sampleIdx = 0;
  for (let i = SECA_HEADER_BYTES; i < data.byteLength && sampleIdx < header.totalSamples; i++) {
    const packed = data[i];
    pcm[sampleIdx++] = decodeImaNibble(packed & 0x0f, state);
    if (sampleIdx < header.totalSamples) {
      pcm[sampleIdx++] = decodeImaNibble((packed >> 4) & 0x0f, state);
    }
  }
  return { sampleRate: header.sampleRate, pcm };
}

export function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const slice = bytes.subarray(i, i + chunkSize);
    binary += String.fromCharCode(...slice);
  }
  return btoa(binary);
}

export function base64ToBytes(base64: string): Uint8Array {
  const binary = atob(base64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}
