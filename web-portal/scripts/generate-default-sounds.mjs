import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const SAMPLE_RATE = 22050;

// CRC32 table (IEEE 802.3)
const CRC_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
  let c = i;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  CRC_TABLE[i] = c >>> 0;
}
function crc32Uint32(bytes, start = 0, end = bytes.length) {
  let crc = 0xffffffff;
  for (let i = start; i < end; i++) crc = CRC_TABLE[(crc ^ bytes[i]) & 0xff] ^ (crc >>> 8);
  return (crc ^ 0xffffffff) >>> 0;
}
function crc32Hex(bytes, start = 0, end = bytes.length) {
  return crc32Uint32(bytes, start, end).toString(16).padStart(8, '0');
}

// IMA-ADPCM tables
const IMA_INDEX_TABLE = new Int8Array([-1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8]);
const IMA_STEP_TABLE = new Int16Array([
  7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
  50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
  337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
  2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
  15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767,
]);

function masterAndNormalizePcm(input, driveFactor = 2.6, targetPeak = 0.989) {
  const n = input.length;
  let sum = 0;
  for (let i = 0; i < n; i++) sum += input[i];
  const mean = sum / n;

  let peak = 0;
  for (let i = 0; i < n; i++) {
    const a = Math.abs(input[i] - mean);
    if (a > peak) peak = a;
  }
  const out = new Int16Array(n);
  if (peak < 1e-6) return out;

  const invPeak = 1 / peak;
  const norm = Math.tanh(driveFactor);
  const temp = new Float32Array(n);
  let postPeak = 0;
  for (let i = 0; i < n; i++) {
    const c = (input[i] - mean) * invPeak;
    const l = Math.tanh(c * driveFactor) / norm;
    temp[i] = l;
    if (Math.abs(l) > postPeak) postPeak = Math.abs(l);
  }
  const scale = (32767 * targetPeak) / postPeak;
  for (let i = 0; i < n; i++) {
    const v = Math.round(temp[i] * scale);
    out[i] = v > 32767 ? 32767 : v < -32768 ? -32768 : v;
  }
  return out;
}

function measureStats(pcm) {
  let maxAbs = 0;
  let sumSq = 0;
  for (let i = 0; i < pcm.length; i++) {
    const a = Math.abs(pcm[i]);
    if (a > maxAbs) maxAbs = a;
    sumSq += pcm[i] * pcm[i];
  }
  return {
    peakPct: Number(((maxAbs / 32767) * 100).toFixed(1)),
    rmsPct: Number(((Math.sqrt(sumSq / pcm.length) / 32767) * 100).toFixed(1)),
  };
}

function encodeSecaAdpcm(pcm, sampleRate = SAMPLE_RATE) {
  const totalSamples = pcm.length;
  const payloadBytes = Math.ceil(totalSamples / 2);
  const out = new Uint8Array(16 + payloadBytes);
  const state = { predictor: 0, stepIndex: 0 };

  function enc(sample) {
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

  let off = 16;
  for (let i = 0; i < totalSamples; i += 2) {
    const lo = enc(pcm[i]);
    const hi = i + 1 < totalSamples ? enc(pcm[i + 1]) : 0;
    out[off++] = (hi << 4) | lo;
  }

  const crc = crc32Uint32(out, 16, out.length);
  const view = new DataView(out.buffer, out.byteOffset, out.byteLength);
  out[0] = 0x53; out[1] = 0x45; out[2] = 0x43; out[3] = 0x41; // "SECA"
  out[4] = 1; // version
  out[5] = 1; // mono
  view.setUint16(6, sampleRate, true);
  view.setUint32(8, totalSamples, true);
  view.setUint32(12, crc, true);
  return out;
}

function loadV1Siren() {
  const headerPath = path.resolve(__dirname, '../../firmware/mouth-esp32/src/seinagermos.h');
  const text = fs.readFileSync(headerPath, 'utf8');
  const hexMatches = text.match(/0x([0-9A-Fa-f]{2})/g);
  if (!hexMatches || hexMatches.length < 4) {
    throw new Error('Could not parse PCM bytes from seinagermos.h');
  }
  const bytes = new Uint8Array(hexMatches.length);
  for (let i = 0; i < hexMatches.length; i++) bytes[i] = parseInt(hexMatches[i].slice(2), 16);

  // Source is 44.1kHz stereo 16-bit LE PCM -> downmix to mono & decimate 2:1 to 22.05kHz
  const frameCount44 = Math.floor(bytes.length / 4);
  const outLen = Math.floor(frameCount44 / 2);
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const mono = new Float32Array(outLen);

  let rawMax = 0;
  for (let i = 0; i < outLen; i++) {
    const f0 = i * 2 * 4;
    const f1 = f0 + 4;
    const l0 = view.getInt16(f0, true);
    const r0 = view.getInt16(f0 + 2, true);
    const l1 = view.getInt16(f1, true);
    const r1 = view.getInt16(f1 + 2, true);
    const avg = ((l0 + r0 + l1 + r1) / 4) / 32768;
    mono[i] = avg;
    if (Math.abs(avg) > rawMax) rawMax = Math.abs(avg);
  }
  console.log(`V1 Siren raw peak: ${(rawMax * 100).toFixed(1)}% (${outLen} samples @ 22050Hz)`);
  return mono;
}

// 1. Classic Burglar Siren (6s smooth aggressive sweep 680Hz <-> 1780Hz)
function synthClassicBurglar(durationSec = 6) {
  const n = Math.floor(SAMPLE_RATE * durationSec);
  const out = new Float32Array(n);
  let phase = 0;
  for (let i = 0; i < n; i++) {
    const t = i / SAMPLE_RATE;
    const sweep = 0.5 - 0.5 * Math.cos(2 * Math.PI * (t / 1.5));
    const freq = 680 + sweep * 1100;
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    const wave =
      0.65 * Math.sin(phase) +
      0.28 * Math.sin(phase * 2) +
      0.18 * Math.sin(phase * 3) +
      0.10 * Math.sign(Math.sin(phase));
    out[i] = wave;
  }
  return out;
}

// 2. Loud Industrial Klaxon Horn (6s double-blast horn cycle)
function synthLoudKlaxon(durationSec = 6) {
  const n = Math.floor(SAMPLE_RATE * durationSec);
  const out = new Float32Array(n);
  let p1 = 0, p2 = 0;
  for (let i = 0; i < n; i++) {
    const t = i / SAMPLE_RATE;
    const cycle = t % 1.5;
    let env = 0;
    if (cycle < 0.52) env = 1;
    else if (cycle >= 0.65 && cycle < 1.17) env = 1;
    // Fast click-free ramps (10ms)
    if (cycle < 0.01) env *= cycle / 0.01;
    else if (cycle > 0.51 && cycle < 0.52) env *= (0.52 - cycle) / 0.01;
    else if (cycle >= 0.65 && cycle < 0.66) env *= (cycle - 0.65) / 0.01;
    else if (cycle > 1.16 && cycle < 1.17) env *= (1.17 - cycle) / 0.01;

    p1 += (2 * Math.PI * 392) / SAMPLE_RATE;
    p2 += (2 * Math.PI * 523.25) / SAMPLE_RATE;
    const brass =
      0.5 * Math.sin(p1) + 0.35 * Math.sin(p1 * 2) + 0.25 * Math.sin(p1 * 3) +
      0.4 * Math.sin(p2) + 0.28 * Math.sin(p2 * 2) + 0.16 * Math.sin(p2 * 3);
    out[i] = brass * env;
  }
  return out;
}

// 3. European Hi-Lo Police Siren (6s alternating 660Hz / 880Hz rich harmonic)
function synthEuroPolice(durationSec = 6) {
  const n = Math.floor(SAMPLE_RATE * durationSec);
  const out = new Float32Array(n);
  let phase = 0;
  for (let i = 0; i < n; i++) {
    const t = i / SAMPLE_RATE;
    const stepPos = t % 0.75;
    const freq = stepPos < 0.375 ? 660 : 880;
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    out[i] =
      0.7 * Math.sin(phase) +
      0.32 * Math.sin(phase * 2) +
      0.22 * Math.sin(phase * 3) +
      0.12 * Math.sin(phase * 5);
  }
  return out;
}

// 4. High-Frequency Panic Deterrent (5s rapid piercing strobe pulse)
function synthHighDeterrent(durationSec = 5) {
  const n = Math.floor(SAMPLE_RATE * durationSec);
  const out = new Float32Array(n);
  let phase = 0;
  for (let i = 0; i < n; i++) {
    const t = i / SAMPLE_RATE;
    const rapid = (t % 0.2) < 0.14 ? 1 : 0.08;
    const wob = Math.sin(2 * Math.PI * 10 * t);
    const freq = 2750 + wob * 480;
    phase += (2 * Math.PI * freq) / SAMPLE_RATE;
    out[i] = (0.75 * Math.sin(phase) + 0.25 * Math.sign(Math.sin(phase))) * rapid;
  }
  return out;
}

const catalog = [
  {
    id: 'builtin-v1-siren',
    name: 'Original V1 Siren (Remastered Loud)',
    nameEl: 'Αυθεντική Σειρήνα V1 (Δυνατή)',
    floatPcm: loadV1Siren(),
    drive: 2.8,
  },
  {
    id: 'builtin-classic-burglar',
    name: 'Classic Burglar Siren',
    nameEl: 'Κλασική Σειρήνα Συναγερμού',
    floatPcm: synthClassicBurglar(6),
    drive: 2.6,
  },
  {
    id: 'builtin-loud-klaxon',
    name: 'Industrial Klaxon Horn',
    nameEl: 'Βιομηχανική Κόρνα Klaxon',
    floatPcm: synthLoudKlaxon(6),
    drive: 2.8,
  },
  {
    id: 'builtin-euro-police',
    name: 'European Hi-Lo Siren',
    nameEl: 'Ευρωπαϊκή Σειρήνα Διπλού Τόνου',
    floatPcm: synthEuroPolice(6),
    drive: 2.5,
  },
  {
    id: 'builtin-high-deterrent',
    name: 'High-Frequency Panic Strobe',
    nameEl: 'Υψίσυχνος Αποτρεπτικός Συναγερμός',
    floatPcm: synthHighDeterrent(5),
    drive: 2.4,
  },
];

const entries = catalog.map((item) => {
  const mastered = masterAndNormalizePcm(item.floatPcm, item.drive);
  const stats = measureStats(mastered);
  const seca = encodeSecaAdpcm(mastered, SAMPLE_RATE);
  const crc32 = crc32Hex(seca, 16, seca.length);
  const durationSec = Number((mastered.length / SAMPLE_RATE).toFixed(2));
  const b64 = Buffer.from(seca).toString('base64');
  console.log(
    `  ${item.id}: ${durationSec}s, ${(seca.length / 1024).toFixed(1)} KB, peak=${stats.peakPct}%, rms=${stats.rmsPct}%, crc32=${crc32}`
  );
  return {
    id: item.id,
    name: item.name,
    nameEl: item.nameEl,
    durationSec,
    sampleRate: SAMPLE_RATE,
    sizeBytes: seca.length,
    crc32,
    peakPercent: stats.peakPct,
    base64: b64,
  };
});

const outPath = path.resolve(__dirname, '../src/server/audio/builtin-sounds.ts');
fs.mkdirSync(path.dirname(outPath), { recursive: true });
const fileContent = `// AUTO-GENERATED by scripts/generate-default-sounds.mjs — do not edit manually.
export interface BuiltinSoundSeed {
  id: string;
  name: string;
  nameEl: string;
  durationSec: number;
  sampleRate: number;
  sizeBytes: number;
  crc32: string;
  peakPercent: number;
  base64: string;
}

export const BUILTIN_SOUNDS: BuiltinSoundSeed[] = ${JSON.stringify(entries, null, 2)};
`;
fs.writeFileSync(outPath, fileContent, 'utf8');
console.log(`Wrote ${entries.length} built-in sounds to ${outPath}`);
