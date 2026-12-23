import assert from 'node:assert/strict';
import test from 'node:test';

import { lessonOf, markOf, START, stepId, tuneFor, type TuneRef } from '../src/data/lesson.ts';
import type { Take } from '../src/data/types.ts';
import type { Report } from '../src/voice/analyze.ts';
import { TUNES, tuneRefs, tuneRounds } from '../src/voice/tunes.ts';
import { needed } from '../src/voice/programme.ts';
import { rangeOf, secondsOf, sungOf } from '../src/voice/melody.ts';

const now = new Date(2026, 2, 29, 9, 0).getTime(), DAY = 86_400_000;
let n = 0;
const take = (exercise: string | null, daysAgo = 0, mark?: Report['mark']) => ({ exercise, createdAt: now - daysAgo * DAY - 60_000 + n++, report: { scores: {}, mark } }) as unknown as Take;
const newest = (l: Take[]) => [...l].sort((a, b) => b.createdAt - a.createdAt);
const who = { rangeLow: 45, goalMinutes: 10 }, tunes: TuneRef[] = [{ id: 'a', title: 'א', level: 1 }, { id: 'b', title: 'ב', level: 2 }];

test('on the first day every step leads to the next one, and the range that was just measured does not change the plan', () => {
  const list: Take[] = [];
  const next = () => lessonOf(newest(list), { ...who, rangeLow: list.length ? 45 : null }, START, tunes, now).next?.id ?? null;
  for (const id of ['range', 'match', 'five', 'tune:a']) { assert.equal(next(), id); list.push(take(id.startsWith('tune') ? `${id}:0` : id)); }
  assert.equal(next(), null);
});

test('going up a level in the middle of a day leaves the plan of the day as it was, and tomorrow is new', () => {
  const good = needed(1).flatMap((t) => [take(t.id, 2, { level: 1, ok: true }), take(t.id, 1, { level: 1, ok: true })]);
  const before = lessonOf(newest(good), who, START, tunes, now);
  const after = lessonOf(newest([...good, ...needed(1).map((t) => take(t.id, 0, { level: 1, ok: true })), take('tune:a:all', 0, { level: 1, ok: true })]), who, START, tunes, now);
  assert.equal(before.climb.level, 1);
  assert.equal(after.climb.level, 2);
  assert.deepEqual(after.steps.map((s) => s.id), before.steps.map((s) => s.id));
  assert.ok(lessonOf(newest([...good, take('tune:a:all', 0, { level: 1, ok: true }), ...needed(1).map((t) => take(t.id, 0, { level: 1, ok: true }))]), who, { now: 2, before: 1, day: '2026-03-29' }, tunes, now + DAY).steps.every((s) => s.level === 2 || s.reason.includes('למדת')));
});

test('a song of the singer comes every second day, and one that went well makes room for the next', () => {
  const mine = { id: 'my-x', title: 'שלי', level: 1, mine: true };
  assert.equal(tuneFor([...tunes, mine], 1, [], 1)!.id, 'my-x');
  assert.equal(tuneFor([...tunes, mine], 2, [], 2)!.id, 'b');
  assert.equal(tuneFor(tunes, 2, [{ id: 'tune:b', level: 2, ok: true, at: 0, day: 'x' }], 2)!.id, 'a');
  assert.equal(tuneFor([], 2, [], 2), null);
  assert.equal(stepId('tune:my-1-2-3:4'), 'tune:my-1-2-3');
});

test('a bad recording is not held against the singer', () => {
  const r = { hits: [{ cents: 90 }], error: 90, warnings: ['noisy'] } as unknown as Report;
  assert.deepEqual(markOf(1, 'match', r), { level: 1, ok: null });
  assert.deepEqual(markOf(1, 'match', { ...r, warnings: [] }, 'e'), { level: 1, ok: false, exam: 'e' });
  assert.equal(markOf(1, 'swell', r), undefined);
});

test('every song of the library can be sung phrase by phrase, and fits a voice of a normal size', () => {
  assert.ok(TUNES.length >= 10 && tuneRefs([{ id: '1', title: 'x' }]).at(-1)!.mine);
  for (const t of TUNES) {
    const r = rangeOf(t.melody)!;
    assert.ok(/^[a-z0-9-]+$/.test(t.id) && r.high - r.low <= 20, `${t.id}: ${r.high - r.low}`);
    for (const p of t.melody) assert.ok(secondsOf(p) >= 1.5 && secondsOf(p) <= 15 && sungOf(p).length >= 2, `${t.id}: ${secondsOf(p)}`);
    const all = tuneRounds(t.melody, 'all', { move: -3, speed: 0.85 }, false), alone = tuneRounds(t.melody, 'all', { move: 0, speed: 1 }, true);
    assert.equal(all.length, t.melody.length);
    assert.equal(alone[0].targets.length, all.reduce((s, x) => s + x.targets.length, 0));
    assert.equal(alone[0].guide.length, 1);
    for (const x of all) assert.equal(x.starts!.length, x.targets.length);
  }
});
