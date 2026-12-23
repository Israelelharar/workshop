import assert from 'node:assert/strict';
import test from 'node:test';

import { analyze } from '../src/voice/analyze.ts';
import { tips } from '../src/voice/coach.ts';
import { baseNote, EXERCISES, exerciseById } from '../src/voice/exercises.ts';
import { sing, track, type Sung } from './voice-kit.ts';

/** A singer who does each exercise with a fault. */
function perform(id: string, change: (n: Sung) => Sung) {
  const e = exerciseById(id)!, frames = [], rounds = [];
  let t = 0;
  for (const r of e.rounds(50, 5, { level: 3, low: null, high: null })) {
    const part = track(sing(r.guide.map((g) => change({ midi: g.midi, to: g.to, dur: e.kind === 'long' ? 9 : e.kind === 'swell' ? 7 : r.targets.length === 1 ? r.sing - 0.4 : Math.max(0.42, g.dur), gap: 0.02 }))));
    frames.push(...part.map((f) => ({ ...f, t: f.t + t })));
    const to = t + part.length * 0.02;
    rounds.push({ targets: r.targets, from: t, to });
    t = to;
  }
  return analyze(frames, e.kind, rounds).report;
}

test('every exercise done well gets a high score and praise', () => {
  for (const e of EXERCISES.filter((x) => x.kind !== 'swell' && x.kind !== 'range')) {
    const r = perform(e.id, (n) => n), t = tips(r);
    assert.ok((r.scores.total ?? 0) >= 72, `${e.id} ${JSON.stringify(r.scores)}`);
    if (e.kind !== 'long') assert.ok(t.length && t[0].good, `${e.id} ${JSON.stringify(t)}`);
  }
});

test('the teacher names the real fault', () => {
  const first = (id: string, f: (n: Sung) => Sung) => tips(perform(id, f)).filter((t) => !t.good)[0]?.id;
  assert.equal(first('five', (n) => ({ ...n, midi: n.midi - 0.35 })), 'flat');
  assert.equal(first('five', (n) => ({ ...n, midi: n.midi + 0.35 })), 'sharp');
  assert.equal(first('steady', (n) => ({ ...n, wobble: 70 })), 'shake');
  assert.equal(first('long', (n) => ({ ...n, dur: 5 })), 'short');
  assert.equal(first('long', (n) => ({ ...n, dur: 16, fade: 16 })), 'fade');
});

test('tips lead only to exercises that exist', () => {
  for (const f of [(n: Sung) => ({ ...n, wobble: 90, midi: n.midi - 0.4 }), (n: Sung) => ({ ...n, scoop: 250, fade: 20 })])
    for (const e of EXERCISES) for (const t of tips(perform(e.id, f))) assert.ok(!t.exercise || exerciseById(t.exercise), t.id);
});

test('exercises stay inside the measured range', () => {
  assert.equal(baseNote('low', null), 50);
  assert.equal(baseNote('high', { low: 52, high: 76 }), 59);
});
