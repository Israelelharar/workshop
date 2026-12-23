import assert from 'node:assert/strict';
import test from 'node:test';

import { analyze } from '../src/voice/analyze.ts';
import { sing, track, type Sung } from './voice-kit.ts';

const run = (n: Sung[], kind: Parameters<typeof analyze>[1], targets: number[][] = [], noise?: number, level?: number) => {
  const f = track(sing(n, 48000, noise, level));
  const end = f[f.length - 1].t + 1;
  return analyze(f, kind, targets.length ? targets.map((t, i) => ({ targets: t, from: (end * i) / targets.length, to: (end * (i + 1)) / targets.length })) : []);
};
const tune = [60, 62, 64, 65, 67, 65, 64, 62, 60, 67, 69, 67, 65, 64, 62, 60];

test('a scale in tune scores high, 45 cents low scores low, and the direction is right', () => {
  const scale = [60, 62, 64, 65, 67, 65, 64, 62, 60];
  const good = run(scale.map((midi) => ({ midi, dur: 0.45 })), 'notes', [scale]).report;
  assert.ok(good.scores.pitch! >= 97, JSON.stringify(good.scores));
  assert.ok(good.hits.every((h) => Math.abs(h.cents!) <= 6), JSON.stringify(good.hits));
  const flat = run(scale.map((midi) => ({ midi: midi - 0.45, dur: 0.45 })), 'notes', [scale]).report;
  assert.ok(flat.scores.pitch! < 60 && flat.hits.every((h) => Math.abs(h.cents! + 45) <= 7), JSON.stringify(flat.hits));
});

test('an octave down is the same tune, a skipped note is reported as missing', () => {
  const t = [60, 64, 67, 64, 60];
  const low = run(t.map((midi) => ({ midi: midi - 12, dur: 0.5 })), 'notes', [t]).report;
  assert.ok(low.scores.pitch! >= 97 && low.hits.every((h) => h.octaves === -1));
  const miss = run([60, 67, 60].map((midi) => ({ midi, dur: 0.6 })), 'notes', [[60, 64, 67, 64, 60]]).report;
  assert.equal(miss.hits.filter((h) => h.cents === null).length, 2, JSON.stringify(miss.hits));
});

test('long note: length, shaking and fading are told apart', () => {
  const calm = run([{ midi: 57, dur: 10 }], 'long', [[57]]).report;
  assert.ok(Math.abs(calm.longest - 10) < 0.2 && calm.scores.steady! >= 95, JSON.stringify(calm.scores));
  const shaky = run([{ midi: 57, dur: 10, wobble: 60 }], 'long', [[57]]).report;
  assert.ok(shaky.scores.steady! < calm.scores.steady! - 25, `${shaky.shake} ${shaky.scores.steady}`);
  assert.equal(shaky.vibrato, null);
  const tired = run([{ midi: 57, dur: 10, fade: 18 }], 'long', [[57]]).report;
  assert.ok(tired.fade! > 8 && tired.scores.breath! < calm.scores.breath!, `${tired.fade}`);
});

test('vibrato is measured and does not count as shaking', () => {
  const r = run([{ midi: 64, dur: 4, vibrato: { hz: 5.6, cents: 50 } }], 'long', [[64]]).report;
  assert.ok(r.vibrato && Math.abs(r.vibrato.hz - 5.6) < 0.4 && r.vibrato.cents > 35 && r.vibrato.cents < 60, JSON.stringify(r.vibrato));
  assert.ok(r.scores.steady! >= 85 && Math.abs(r.hits[0].cents!) < 8, `${r.shake}`);
});

test('free singing: own tuning is found, and random pitch is not praised', () => {
  const clean = run(tune.map((midi) => ({ midi: midi + 0.3, dur: 0.4, gap: 0.05 })), 'free').report;
  assert.ok(Math.abs(clean.tuning! - 30) < 5 && clean.scores.pitch! >= 92, JSON.stringify(clean));
  let k = 3;
  const wild = run(tune.map((midi) => ({ midi: midi + ((k = (k * 37) % 101) / 101 - 0.5), dur: 0.4, gap: 0.05 })), 'free').report;
  assert.ok(wild.scores.pitch! < 45, `${wild.error} ${wild.scores.pitch}`);
  const sinking = run(tune.map((midi, i) => ({ midi: midi - i * 0.025, dur: 0.4, gap: 0.05 })), 'free').report;
  assert.ok(sinking.sink! < -12, `${sinking.sink}`);
});

test('silence, noise and a weak microphone are said out loud instead of scored', () => {
  const none = run([], 'free').report;
  assert.deepEqual(none.warnings, ['silent']);
  assert.equal(none.scores.total, null);
  assert.ok(run([{ midi: 57, dur: 3, gap: 1 }], 'long', [[57]], 0.09).report.warnings.includes('noisy'));
  assert.ok(run([{ midi: 57, dur: 3, gap: 1 }], 'long', [[57]], 0.00005, 0.006).report.warnings.includes('quiet'));
  assert.deepEqual(run([{ midi: 57, dur: 3, gap: 1 }], 'long', [[57]]).report.warnings, []);
});

test('siren and range', () => {
  const s = run([{ midi: 50, to: 65, dur: 2.5 }, { midi: 65, to: 50, dur: 2.5 }], 'siren').report;
  assert.equal(s.breaks, 0);
  assert.ok(s.range!.high - s.range!.low > 14 && s.scores.total! > 85, JSON.stringify(s.range));
  const broken = run([{ midi: 50, to: 57, dur: 1.2 }, { midi: 61, to: 65, dur: 1 }, { midi: 60, to: 50, dur: 1.5 }], 'siren').report;
  assert.ok(broken.breaks >= 2 && broken.scores.total! < s.scores.total!, `${broken.breaks}`);
  const r = run([55, 52, 48, 45, 60, 64, 69].map((midi) => ({ midi, dur: 0.8, gap: 0.3 })), 'range').report;
  assert.ok(Math.abs(r.range!.low - 45) < 0.2 && Math.abs(r.range!.high - 69) < 0.2);
});
