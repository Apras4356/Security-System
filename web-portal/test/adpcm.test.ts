import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  decodeSecaAdpcm,
  encodeSecaAdpcm,
  masterAndNormalizePcm,
  measureFloatPcm,
  parseSecaHeader,
  base64ToBytes,
} from '../src/shared/adpcm.js';
import { crc32Hex } from '../src/shared/crc32.js';
import { BUILTIN_SOUNDS } from '../src/server/audio/builtin-sounds.js';

test('CRC32 matches standard IEEE test vector', () => {
  const bytes = new TextEncoder().encode('123456789');
  assert.equal(crc32Hex(bytes), 'cbf43926');
});

test('masterAndNormalizePcm boosts quiet audio to ~99% full scale and removes DC offset', () => {
  const sr = 22050;
  const input = new Float32Array(sr);
  for (let i = 0; i < sr; i++) {
    // Quiet 0.2 amplitude sine with +0.1 DC offset
    input[i] = 0.1 + 0.2 * Math.sin((2 * Math.PI * 880 * i) / sr);
  }
  const before = measureFloatPcm(input);
  assert.ok(before.peakPercent < 35);

  const mastered = masterAndNormalizePcm(input, 2.5, 0.989);
  let maxAbs = 0;
  let sum = 0;
  for (let i = 0; i < mastered.length; i++) {
    const a = Math.abs(mastered[i]);
    if (a > maxAbs) maxAbs = a;
    sum += mastered[i];
  }
  const peakPct = (maxAbs / 32767) * 100;
  assert.ok(peakPct > 97 && peakPct <= 100, `Expected near 99% peak, got ${peakPct}`);
  assert.ok(Math.abs(sum / mastered.length) < 100, 'DC offset should be near zero');
});

test('SECA IMA-ADPCM encode/decode roundtrip preserves signal and validates CRC32', () => {
  const sr = 22050;
  const input = new Float32Array(4096);
  for (let i = 0; i < input.length; i++) {
    input[i] = 0.8 * Math.sin((2 * Math.PI * 660 * i) / sr);
  }
  const pcm = masterAndNormalizePcm(input, 1.5, 0.989);
  const seca = encodeSecaAdpcm(pcm, sr);
  const header = parseSecaHeader(seca);

  assert.equal(header.version, 1);
  assert.equal(header.channels, 1);
  assert.equal(header.sampleRate, sr);
  assert.equal(header.totalSamples, pcm.length);

  const decoded = decodeSecaAdpcm(seca);
  assert.equal(decoded.pcm.length, pcm.length);

  // Verify high correlation / low quantization error
  let errSum = 0;
  let sigSum = 0;
  for (let i = 0; i < pcm.length; i++) {
    const diff = pcm[i] - decoded.pcm[i];
    errSum += diff * diff;
    sigSum += pcm[i] * pcm[i];
  }
  const snrDb = 10 * Math.log10(sigSum / Math.max(1, errSum));
  assert.ok(snrDb > 25, `Expected SNR > 25 dB, got ${snrDb.toFixed(1)} dB`);

  // Corrupt one payload byte and assert CRC check fails
  const corrupted = new Uint8Array(seca);
  corrupted[corrupted.length - 1] ^= 0xff;
  assert.throws(() => parseSecaHeader(corrupted), /CRC32 mismatch/);
});

test('all 5 built-in default sounds are valid SECA clips mastered at full loudness', () => {
  assert.equal(BUILTIN_SOUNDS.length, 5);
  const v1 = BUILTIN_SOUNDS.find((s) => s.id === 'builtin-v1-siren');
  assert.ok(v1, 'Remastered V1 siren must exist');
  assert.ok(v1.peakPercent >= 98, `Expected V1 siren peak >= 98%, got ${v1.peakPercent}%`);

  for (const s of BUILTIN_SOUNDS) {
    const bytes = base64ToBytes(s.base64);
    const header = parseSecaHeader(bytes);
    assert.equal(header.payloadCrc32Hex, s.crc32);
    assert.equal(bytes.byteLength, s.sizeBytes);
    assert.ok(s.sizeBytes < 200 * 1024, `${s.id} should be compact`);
  }
});
