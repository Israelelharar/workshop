import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import test from 'node:test';

import type { TracePoint } from '../src/voice/trace.ts';
import { phrases, withoutSilence, zigzag } from '../src/voice/zigzag.ts';

const hold = (from: number, to: number, midi: number | null): TracePoint[] => Array.from({ length: Math.round((to - from) / 0.04) }, (_, i) => ({ t: from + i * 0.04, midi }));
const x = (t: number) => t * 50, y = (m: number) => 500 - m * 5;
const dots = (line: string) => [...line.matchAll(/[ML](-?[\d.]+) (-?[\d.]+)/g)].map((m) => [Number(m[1]), Number(m[2])]);

test('a silence and a leap begin a new phrase, a click is not drawn', () => {
  const p = [...hold(0, 1, 60), ...hold(1, 1.4, null), ...hold(1.4, 2, 62), ...hold(2, 3, 74), ...hold(3, 4, null), ...hold(4, 4.08, 60)];
  assert.equal(phrases(p).length, 3);
  assert.equal(zigzag(p, { x, y }).heads.length, 3);
  assert.deepEqual(zigzag(hold(0, 1, null), { x, y }), { line: '', heads: [] });
});

test('the teeth go up and down around the note, and close at both ends', () => {
  const d = dots(zigzag(hold(0, 2, 60), { x, y, tooth: 4, swing: 10 }).line), mid = y(60);
  assert.ok(d.every(([, v]) => Math.abs(v - mid) <= 10.05));
  assert.ok(Math.max(...d.map(([, v]) => v)) > mid + 9 && Math.min(...d.map(([, v]) => v)) < mid - 9);
  assert.equal(d[0][1], mid);
  assert.equal(d[d.length - 1][1], mid);
});

test('while the picture moves, the teeth that were drawn stay in place', () => {
  const one = dots(zigzag(hold(0, 3, 60), { x, y }).line), later = dots(zigzag(hold(0, 3.4, 60), { x, y }).line);
  assert.deepEqual(one.slice(0, 20), later.slice(0, 20));
});

test('the small picture has no long silences', () => {
  const p = withoutSilence([...hold(0, 1, 60), ...hold(1, 6, null), ...hold(6, 7, 62)]);
  assert.ok(p[p.length - 1].t < 2.4);
});

/** Android swaps `left` and `right` in a Hebrew layout and the browser does not, so what looks right here is wrong on the phone. */
test('left and right are used only inside the drawings that run left to right', () => {
  const allowed = new Set(['charts.tsx', 'session-screen.tsx']);
  const files = readdirSync('src', { recursive: true }).map(String).filter((f) => f.endsWith('.tsx') && !allowed.has(f.split(/[\\/]/).at(-1)!));
  const found = files.filter((f) => /\b(left|right|marginLeft|marginRight|paddingLeft|paddingRight): *-?[\w(]/.test(readFileSync(join('src', f), 'utf8').replace(/\/\*[\s\S]*?\*\//g, '')));
  assert.deepEqual(found, []);
});
