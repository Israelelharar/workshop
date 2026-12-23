import assert from 'node:assert/strict';
import test from 'node:test';

import { isLive, move, type Status } from '../src/features/session-machine.ts';

test('a recording moves only along the allowed path', () => {
  let s: Status = 'ready';
  for (const to of ['asking', 'listening', 'singing', 'listening', 'singing', 'saving', 'saved'] as Status[]) s = move(s, to);
  assert.throws(() => move('saved', 'ready'));
  assert.throws(() => move('ready', 'singing'));
  assert.throws(() => move('saving', 'ready'));
  assert.equal(move('failed', 'asking'), 'asking');
  assert.ok(isLive('singing') && !isLive('saving'));
});
