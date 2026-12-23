import assert from 'node:assert/strict';
import test from 'node:test';

import { phrase, SONGS, type Song } from '../src/voice/songs.ts';

const near = (a: number, b: number) => Math.abs(a - b) < 1e-9;
const quarters = (notes: readonly [number | null, number][]) => notes.reduce((s, [, q]) => s + q, 0);
const sung = (s: Song) => s.phrases.flatMap((p) => p.notes).flatMap(([n]) => (n === null ? [] : [s.key + n]));
const opening = (id: string, n: number) => sung(SONGS.find((s) => s.id === id)!).slice(0, n);

test('the list runs from easy to hard, with a song in every level and a source for each', () => {
  assert.equal(new Set(SONGS.map((s) => s.id)).size, SONGS.length);
  assert.deepEqual([...new Set(SONGS.map((s) => s.level))], [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]);
  assert.deepEqual(SONGS.map((s) => s.level), SONGS.map((s) => s.level).sort((a, b) => a - b));
  for (const s of SONGS) {
    assert.match(s.id, /^[a-z0-9-]+$/);
    assert.ok(s.year < 1900 && s.beat >= 50 && s.beat <= 140 && s.source.startsWith('https://'), s.id);
    assert.ok(s.title && s.by && s.how && ['Public domain', 'CC0'].includes(s.licence), s.id);
  }
});

test('every written bar is exactly as long as the meter, also when a song starts before the first bar', () => {
  for (const s of SONGS) {
    const [beats, unit] = s.meter.split('/').map(Number), full = (beats * 4) / unit;
    const bars = s.phrases.map((p) => p.score).join(' ').replace(/~/g, '').split('|').filter((b) => b.trim()).map((b) => quarters(phrase(b).notes));
    const pickup = bars[0], last = bars[bars.length - 1];
    assert.ok(pickup <= full + 1e-9, `${s.id} starts with ${pickup}`);
    bars.slice(1, -1).forEach((b, i) => assert.ok(near(b, full), `${s.id} bar ${i + 1}: ${b}`));
    assert.ok(near(last, full) || near(last + pickup, full), `${s.id} ends with ${last}`);
    assert.ok(bars.length >= 8 && bars.length <= 34, `${s.id} has ${bars.length} bars`);
    assert.ok(near(bars.reduce((a, b) => a + b, 0), s.phrases.reduce((a, p) => a + quarters(p.notes), 0)), s.id);
  }
});

test('a note held over the bar line is one note, and a mistake in the writing is caught', () => {
  assert.deepEqual(phrase('7 | 12:4~ | 12 r:.5').notes, [[7, 1], [12, 5], [null, 0.5]]);
  assert.throws(() => phrase('7 x:2'));
  assert.throws(() => phrase('7:0'));
});

test('ranges suit an amateur, and every phrase is one breath of 3 to 10 seconds', () => {
  for (const s of SONGS) {
    const low = Math.min(...sung(s)), high = Math.max(...sung(s));
    assert.ok(high - low >= 7 && high - low <= 16, `${s.id} ${high - low}`);
    assert.ok(low >= 48 && high <= 80, `${s.id} ${low} ${high}`);
    for (const p of s.phrases) {
      const t = (quarters(p.notes) * 60) / s.beat;
      assert.ok(t >= 3 && t <= 10, `${s.id} ${t.toFixed(1)}s ${p.score}`);
      assert.notEqual(p.notes[0][0], null, `${s.id} starts with a rest`);
    }
  }
});

test('famous openings, note by note', () => {
  assert.deepEqual(opening('twinkle', 14), [60, 60, 67, 67, 69, 69, 67, 65, 65, 64, 64, 62, 62, 60]);
  assert.deepEqual(opening('joy', 15), [71, 71, 72, 74, 74, 72, 71, 69, 67, 67, 69, 71, 71, 69, 69]);
  assert.deepEqual(opening('lullaby', 12), [67, 67, 70, 67, 67, 70, 67, 70, 75, 74, 72, 72]);
});
