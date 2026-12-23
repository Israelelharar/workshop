import assert from 'node:assert/strict';
import test from 'node:test';

import { hzToMidi, median, noteName } from '../src/voice/music.ts';
import { encodeWav, floatToInt16, renderTones } from '../src/voice/synth.ts';
import { sing, track } from './voice-kit.ts';

test('every note from low bass to high soprano is within a few cents, at every microphone rate', () => {
  for (const rate of [48000, 44100, 16000])
    for (let midi = 38; midi <= 84; midi += 2.3) {
      const f = track(sing([{ midi, dur: 0.8 }], rate), rate).filter((x) => x.hz > 0 && x.t > 0.35 && x.t < 0.85);
      assert.ok(f.length > 20, `${midi} at ${rate}: ${f.length} frames`);
      const err = f.map((x) => (hzToMidi(x.hz) - midi) * 100);
      assert.ok(Math.abs(median(err)) < (rate === 16000 ? 6 : 4), `${midi} at ${rate}: ${median(err)}`);
      assert.ok(err.filter((e) => Math.abs(e) > 50).length === 0, `${midi} at ${rate}: octave jumps`);
    }
});

test('silence and hiss have no pitch', () => {
  assert.ok(track(new Float32Array(48000)).every((f) => f.hz === 0));
  assert.ok(track(sing([], 48000, 0.2).slice(0, 48000)).filter((f) => f.hz > 0 && f.clarity > 0.75).length <= 1);
});

test('the size of the sound pieces does not matter', () => {
  const x = sing([{ midi: 60, dur: 0.6 }]);
  assert.deepEqual(track(x, 48000, 977).map((f) => f.hz.toFixed(3)), track(x, 48000, 9600).map((f) => f.hz.toFixed(3)));
});

test('guide tones are in tune, and the wav header is right', () => {
  const f = track(renderTones([{ midi: 57, dur: 0.6 }], 48000)).filter((x) => x.hz > 0 && x.t > 0.1 && x.t < 0.4);
  assert.ok(Math.abs(median(f.map((x) => hzToMidi(x.hz))) - 57) < 0.03);
  const w = encodeWav([floatToInt16(new Float32Array(10))], 24000);
  assert.equal(w.length, 64);
  assert.equal(new DataView(w.buffer).getUint32(40, true), 20);
  assert.equal(noteName(60), 'דו 4');
});

test('a voice with more ring at 2-4 kHz is heard as such, at every loudness and microphone rate', () => {
  for (const rate of [48000, 44100, 16000]) for (const level of [0.06, 0.25]) {
    const f = track(sing([{ midi: 57, dur: 1, gap: 0.5, ring: 0 }, { midi: 57, dur: 1, ring: 10 }], rate, 0.0005, level), rate).filter((x) => x.hz > 0);
    const ring = (a: number, b: number) => median(f.filter((x) => x.t > a && x.t < b).map((x) => x.ring)), gain = ring(1.9, 2.5) - ring(0.4, 1);
    assert.ok(gain > 7.5 && gain < 10.5, `${rate} ${level}: ${gain}`);
  }
});
