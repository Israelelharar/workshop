import assert from 'node:assert/strict';
import test from 'node:test';

import { analyze } from '../src/voice/analyze.ts';
import { fitTo, melodyFrom, rangeOf, rhythmError, roundOf, secondsOf, sungOf, type MelodyNote } from '../src/voice/melody.ts';
import { packLine, unpackLine } from '../src/voice/trace.ts';
import { sing, track, type Sung } from './voice-kit.ts';

const learn = (n: Sung[]) => melodyFrom(unpackLine(packLine(analyze(track(sing(n)), 'free').line)));
const tune = [60, 62, 64, 60, 67, 65, 64, 62];

test('a tune is learned from a recording, phrase by phrase, also when all of it is a little low', () => {
  for (const off of [0, -0.3, 0.25]) {
    const part = tune.map((midi) => ({ midi: midi + off, dur: 0.45, gap: 0.03 }));
    const m = learn([...part.slice(0, 7), { ...part[7], gap: 0.8 }, ...part.slice(0, 7), { ...part[7], dur: 1.2 }]);
    assert.equal(m.length, 2, JSON.stringify(m));
    for (const p of m) assert.deepEqual(sungOf(p).map((n) => n.midi), tune, `${off}: ${JSON.stringify(p)}`);
    assert.ok(Math.abs(secondsOf(m[0]) - 3.8) < 0.3, String(secondsOf(m[0])));
  }
});

test('silence and one note are not a tune', () => {
  assert.deepEqual(learn([]), []);
  assert.deepEqual(learn([{ midi: 60, dur: 1 }]), []);
});

test('a tune moves into the voice of the singer, and it is said when it is too wide', () => {
  const m = [[60, 72].map((midi) => ({ midi, dur: 1 }))];
  assert.deepEqual(rangeOf(m), { low: 60, high: 72 });
  const f = fitTo(m, { low: 43, high: 62 });
  assert.ok(f.fits && 60 + f.move >= 43 && 72 + f.move <= 62);
  assert.equal(fitTo(m, { low: 50, high: 58 }).fits, false);
});

test('a round holds the notes, their beginnings and the pauses between them', () => {
  const p: MelodyNote[] = [{ midi: 60, dur: 1 }, { midi: null, dur: 0.5 }, { midi: 62, dur: 1 }];
  const r = roundOf(p, { move: -2, speed: 0.5, help: 'all' }, 'x');
  assert.deepEqual(r.targets, [58, 60]);
  assert.deepEqual(r.starts, [0, 3]);
  assert.ok(Math.abs(r.guide.reduce((s, t) => s + t.dur + (t.gap ?? 0), 0) - 5) < 1e-9);
  assert.equal(roundOf(p, { move: 0, speed: 1, help: 'first' }, 'x').guide.length, 1);
});

test('rhythm: slower is fine, uneven is not', () => {
  const s = [0, 1, 2, 3, 4, 5];
  assert.ok(rhythmError(s, s.map((x) => 7 + x * 1.3))! < 0.001);
  assert.ok(rhythmError(s, [0, 1.4, 2, 2.6, 4.4, 5])! > 0.15);
  assert.equal(rhythmError(s, [0, null, null, null, 4, 5]), null);
});

test('the ring of each round is in the report, so a bright note can be put next to a plain one', () => {
  const f = track(sing([{ midi: 57, dur: 2, gap: 0.5, ring: 0 }, { midi: 57, dur: 2, ring: 12 }], 48000, 0.0005));
  const r = analyze(f, 'notes', [{ targets: [57], from: 0, to: 2.4 }, { targets: [57], from: 2.4, to: 5 }]).report;
  assert.ok(r.ring![1]! - r.ring![0]! > 8, JSON.stringify(r.ring));
});
