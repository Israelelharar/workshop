import assert from 'node:assert/strict';
import test from 'node:test';

import { lastDays, lengthText, streak, trend, whenText } from '../src/data/stats.ts';
import type { Take } from '../src/data/types.ts';
import { packLine, unpackLine } from '../src/voice/trace.ts';

const now = new Date(2026, 2, 29, 9, 0).getTime();
const take = (daysAgo: number, total: number | null = 70, hour = 20) => {
  const d = new Date(2026, 2, 29 - daysAgo, hour);
  return { createdAt: d.getTime(), report: { seconds: 90, scores: { total } } } as unknown as Take;
};

test('days in a row, also over the clock change', () => {
  assert.equal(streak([], now), 0);
  assert.equal(streak([take(1), take(2), take(3), take(5)], now), 3);
  assert.equal(streak([take(0, 70, 1), take(1), take(2)], now), 3);
  assert.equal(streak([take(2)], now), 0);
});

test('last days: minutes, average, empty days', () => {
  const d = lastDays([take(1, 60), take(1, 80), take(1, null)], now, 7);
  assert.equal(d.length, 7);
  assert.equal(d[5].minutes, 4.5);
  assert.equal(d[5].score, 70);
  assert.equal(d[6].score, null);
  assert.equal(new Set(d.map((x) => x.day)).size, 7);
});

test('trend needs enough results', () => {
  assert.equal(trend([1, 2, 3]), null);
  assert.equal(trend([50, 50, 50, 60, 60, 60]), 10);
});

test('words and the packed line', () => {
  assert.equal(whenText(take(1).createdAt, now), 'אתמול, 20:00');
  assert.equal(lengthText(125), '2:05 דקות');
  const line = Array.from({ length: 100 }, (_, i) => ({ t: i * 0.02 + 0.03, midi: i > 40 && i < 60 ? null : 60 + i / 50, db: -20 }));
  const back = unpackLine(packLine(line));
  assert.ok(Math.abs(back[45].midi! - 61.8) < 0.1 && back[25].midi === null);
});
