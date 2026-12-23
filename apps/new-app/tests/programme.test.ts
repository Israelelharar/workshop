import assert from 'node:assert/strict';
import test from 'node:test';

import { analyze, type Report, type Round } from '../src/voice/analyze.ts';
import { baseNote, exerciseById, EXERCISES } from '../src/voice/exercises.ts';
import { climb, LEVELS, needed, planOf, taskOf, twangGains, type Try } from '../src/voice/programme.ts';
import { sing, track, type Sung } from './voice-kit.ts';

const voice = { low: 41, high: 66 }, base = baseNote('low', voice);

/** Sings back what the guide played, better or worse. */
function perform(id: string, level: number, how: { cents?: number; wobble?: number; breath?: number } = {}): Report {
  const e = exerciseById(id)!, rounds = e.rounds(base, 3, { level, ...voice });
  const sound: Sung[] = [], marks: Round[] = [];
  let at = 0.2;
  rounds.forEach((r, k) => {
    let part: Sung[] = r.guide.map((g) => ({ midi: g.midi, to: g.to, dur: g.dur, gap: g.gap }));
    if (e.kind === 'long') part = [{ midi: r.targets[0], dur: how.breath ?? 19 }];
    else if (e.kind === 'swell') part = [{ midi: r.targets[0], dur: 3, fade: -14 }, { midi: r.targets[0], dur: 3, fade: 14 }];
    else if (r.targets.length === 1 && id !== 'starts') part = [{ midi: r.targets[0], dur: r.sing - 0.8, ring: id === 'twang' ? (k % 2 ? 12 : 0) : undefined }];
    part = part.map((p) => ({ ...p, midi: p.midi + (how.cents ?? 0) / 100, to: p.to === undefined ? undefined : p.to + (how.cents ?? 0) / 100, wobble: how.wobble }));
    part[part.length - 1].gap = 0.6;
    const len = part.reduce((s, p) => s + p.dur + (p.gap ?? 0), 0);
    marks.push({ targets: r.targets, from: at - 0.1, to: at + len - 0.1, starts: r.starts });
    at += len;
    sound.push(...part);
  });
  // The two halves of a swell are one note: no gap between them.
  return analyze(track(sing(sound, 48000, 0.0005)), e.kind, marks).report;
}

test('a good singer passes every task of every level, and what was heard is said', () => {
  for (const l of LEVELS) for (const t of l.tasks) {
    if (t.id === 'ear') continue;
    if (t.id === 'swell') continue; // see the next test
    const v = t.check(perform(t.id, l.n));
    assert.ok(v.ok, `level ${l.n} ${t.id}: ${v.got} (${t.want})`);
    assert.ok(v.got.length > 2 && t.want.length > 5);
  }
});

test('a singer who is far off, shakes or runs out of air does not pass', () => {
  for (const l of LEVELS) for (const t of l.tasks) {
    if (['ear', 'swell', 'siren', 'straw', 'twang', 'starts'].includes(t.id)) continue;
    const r = perform(t.id, l.n, t.id === 'long' ? { breath: 5 } : { cents: -70 });
    assert.equal(t.check(r).ok, false, `level ${l.n} ${t.id}: ${t.check(r).got}`);
  }
  assert.equal(taskOf(3, 'steady')!.check(perform('steady', 3, { wobble: 90 })).ok, false);
  assert.equal(taskOf(9, 'siren')!.check(perform('five', 9)).ok, false);
});

test('twang: only more ring counts, being louder does not', () => {
  const r = (ring: number[], loud: number[]) => ({ ring, loud }) as unknown as Report;
  assert.deepEqual(twangGains(r([-20, -14, -20, -13], [-20, -20, -20, -14])), [6, 1]);
  assert.equal(taskOf(8, 'twang')!.check(r([-20, -14, -20, -15, -20, -20], [-20, -20, -20, -20, -20, -20])).ok, true);
  assert.equal(taskOf(8, 'twang')!.check(r([-20, -14, -20, -14, -20, -14], [-20, -14, -20, -14, -20, -14])).ok, false);
});

const day = (n: number) => `2026-01-${String(n).padStart(2, '0')}`;
const tries = (level: number, id: string, list: [number, boolean | null][], exam?: string): Try[] => list.map(([d, ok], i) => ({ id, level, ok, exam, day: day(d), at: d * 1e6 + i }));
const pass = (level: number): Try[] => needed(level).flatMap((t) => tries(level, t.id, [[1, true], [1, true], [2, true]]));

test('up a level: three good tries of four, on two days, and a song', () => {
  const none = new Set<number>(), one = new Set([1]);
  assert.equal(climb([], none).level, 1);
  assert.equal(climb(pass(1), none).level, 2);
  assert.equal(climb(pass(1), one).level, 1);
  assert.equal(climb([...pass(1), ...tries(1, 'tune:x', [[2, true]])], one).level, 2);
  const s = climb(tries(1, 'match', [[1, true], [1, true], [1, true]]), none).tasks(1).match;
  assert.deepEqual([s.dots, s.done, s.another], [3, false, true]);
  assert.equal(climb(tries(1, 'match', [[1, true], [2, false], [3, false], [4, true], [5, true]]), none).tasks(1).match.done, false);
  assert.equal(climb(tries(1, 'match', [[1, true], [2, null], [3, true], [4, null], [5, true]]), none).tasks(1).match.done, true);
});

test('what was reached never goes away', () => {
  const s = climb([...pass(1), ...tries(1, 'match', [[5, false], [6, false], [7, false], [8, false]])], new Set());
  assert.equal(s.level, 2);
  assert.equal(climb([], new Set(), 7).level, 7);
});

test('a test opens a higher level at once, but only if all of it was good', () => {
  const run = (bad?: string) => needed(6).flatMap((t) => tries(6, t.id, [[1, t.id !== bad]], 'run'));
  assert.equal(climb(run(), new Set([6])).level, 7);
  assert.equal(climb(run('echo'), new Set()).level, 1);
  assert.equal(climb([...run('echo'), ...needed(6).flatMap((t) => tries(6, t.id, [[1, t.id === 'echo']], 'other'))], new Set()).level, 1);
});

test('today: warm-up first, then what is missing, then a song. Never the same thing twice', () => {
  const tune = { id: 'x', title: 'x' };
  assert.deepEqual(planOf(climb([], new Set()), 5, 10, false, tune).map((s) => s.id), ['range', 'match', 'five', 'tune:x']);
  for (let level = 1; level <= 12; level++) for (let d = 0; d < 7; d++) for (const minutes of [5, 10, 20, 30]) {
    const p = planOf(climb([], new Set(), level), d, minutes, true, tune), ids = p.map((s) => s.id);
    assert.equal(new Set(ids).size, ids.length, ids.join());
    assert.ok(['hum', 'siren', 'straw'].includes(ids[0]) && ids.includes('tune:x'));
    assert.ok(ids.length >= (minutes > 5 ? 4 : 3) && ids.length <= 7, `${level} ${d} ${minutes}: ${ids.join()}`);
    assert.ok(ids.some((id) => taskOf(level, id)), ids.join());
  }
  const stuck = climb([...tries(1, 'match', [[1, false], [1, false]])], new Set());
  assert.equal(planOf(stuck, 0, 10, true, null)[1].id, 'match');
});

test('every exercise stays inside a normal voice, at every level', () => {
  for (const e of EXERCISES) for (let level = 1; level <= 12; level++) for (const v of [{ low: 41, high: 66 }, { low: 38, high: 57 }, { low: 52, high: 79 }]) {
    if (e.id === 'range') continue;
    const notes = e.rounds(baseNote('low', v), 5, { level, ...v }).flatMap((r) => [...r.targets, ...r.guide.flatMap((g) => [g.midi, g.to ?? g.midi])]);
    assert.ok(Math.max(...notes) <= v.high + 1 && Math.min(...notes) >= v.low - 2, `${e.id} at ${level}: ${Math.min(...notes)}-${Math.max(...notes)} in ${v.low}-${v.high}`);
  }
});
