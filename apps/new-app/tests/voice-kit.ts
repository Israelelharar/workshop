/** Synthetic singers for the tests: harmonics, vibrato, drift, breath noise. */
import { midiToHz } from '../src/voice/music.ts';
import { PitchTracker, type Frame } from '../src/voice/pitch.ts';

export type Sung = { midi: number; dur: number; gap?: number; vibrato?: { hz: number; cents: number }; drift?: number; wobble?: number; fade?: number; scoop?: number; to?: number; /** dB added to the part of the voice between 2 and 4 kHz */ ring?: number };

export function sing(notes: Sung[], rate = 48000, noise = 0.003, level = 0.25): Float32Array {
  const total = notes.reduce((s, n) => s + n.dur + (n.gap ?? 0), 0) + 0.4;
  const out = new Float32Array(Math.round(total * rate));
  let seed = 7;
  const rnd = () => ((seed = (seed * 16807) % 2147483647) / 2147483647) * 2 - 1;
  const formant = [1, 0.8, 0.6, 0.5, 0.25, 0.15, 0.1, 0.06];
  let pos = Math.round(0.2 * rate), phase = 0;
  for (const n of notes) {
    const len = Math.round(n.dur * rate);
    let walk = 0;
    for (let i = 0; i < len; i++) {
      const t = i / rate, p = i / len;
      if (n.wobble && i % 1200 === 0) walk = walk * 0.8 + rnd() * n.wobble;
      let m = n.to === undefined ? n.midi : n.midi + (n.to - n.midi) * p;
      m += ((n.drift ?? 0) * t + walk) / 100;
      if (n.vibrato) m += (n.vibrato.cents / 100) * Math.sin(2 * Math.PI * n.vibrato.hz * t);
      if (n.scoop) m -= (n.scoop / 100) * Math.exp(-t / 0.08);
      phase += (2 * Math.PI * midiToHz(m)) / rate;
      let s = 0;
      for (let h = 0; h < formant.length; h++) s += formant[h] * Math.sin(phase * (h + 1) + h);
      // A weak upper part, stronger when the voice rings.
      const hz = midiToHz(m);
      for (let h = Math.ceil(2000 / hz); n.ring !== undefined && h * hz < 4000; h++) s += 0.02 * 10 ** (n.ring / 20) * Math.sin(phase * h + h);
      const env = Math.min(1, t / 0.03, (n.dur - t) / 0.04) * 10 ** ((-(n.fade ?? 0) * p) / 20);
      out[pos + i] = s * env * level * 0.5;
    }
    pos += len + Math.round((n.gap ?? 0) * rate);
  }
  for (let i = 0; i < out.length; i++) out[i] += rnd() * noise;
  return out;
}

export function track(x: Float32Array, rate = 48000, chunk = 4800): Frame[] {
  const tr = new PitchTracker(rate);
  const frames: Frame[] = [];
  for (let i = 0; i < x.length; i += chunk) frames.push(...tr.push(x.subarray(i, i + chunk)).frames);
  return frames;
}
