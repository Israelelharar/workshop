/** Guide tones and WAV files, made on the phone. Pure. */
import { midiToHz } from './music.ts';

export type Tone = { midi: number; /** seconds */ dur: number; /** glide to this note */ to?: number; gap?: number };
export const GUIDE_RATE = 24000;

/** A soft tone with a few harmonics, close to a warm piano or an "אה". Phases run on, so glides have no clicks. */
export function renderTones(tones: readonly Tone[], rate = GUIDE_RATE): Float32Array {
  const total = tones.reduce((s, x) => s + x.dur + (x.gap ?? 0), 0) + 0.15;
  const out = new Float32Array(Math.ceil(total * rate));
  const amps = [1, 0.45, 0.22, 0.1, 0.05];
  let pos = 0, phase = 0;
  for (const tone of tones) {
    const n = Math.round(tone.dur * rate);
    const attack = 0.02 * rate, release = Math.min(0.09 * rate, n / 3);
    for (let i = 0; i < n; i++) {
      const midi = tone.to === undefined ? tone.midi : tone.midi + (tone.to - tone.midi) * (0.5 - 0.5 * Math.cos((Math.PI * i) / n));
      phase += (2 * Math.PI * midiToHz(midi)) / rate;
      let s = 0;
      for (let h = 0; h < amps.length; h++) s += amps[h] * Math.sin(phase * (h + 1));
      const env = Math.min(1, i / attack, (n - i) / release) * (0.75 + 0.25 * Math.exp((-3 * i) / rate));
      out[pos + i] = s * env * 0.3;
    }
    pos += n + Math.round((tone.gap ?? 0) * rate);
  }
  return out;
}

export function floatToInt16(x: Float32Array): Int16Array {
  const out = new Int16Array(x.length);
  for (let i = 0; i < x.length; i++) out[i] = Math.max(-32768, Math.min(32767, Math.round(x[i] * 32767)));
  return out;
}

/** 16 bit mono WAV from pieces of sound. */
export function encodeWav(parts: readonly Int16Array[], rate: number): Uint8Array {
  const samples = parts.reduce((s, p) => s + p.length, 0);
  const bytes = new Uint8Array(44 + samples * 2);
  const v = new DataView(bytes.buffer);
  const text = (at: number, s: string) => { for (let i = 0; i < 4; i++) bytes[at + i] = s.charCodeAt(i); };
  text(0, 'RIFF'); v.setUint32(4, 36 + samples * 2, true); text(8, 'WAVE'); text(12, 'fmt ');
  v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true);
  v.setUint32(24, Math.round(rate), true); v.setUint32(28, Math.round(rate) * 2, true);
  v.setUint16(32, 2, true); v.setUint16(34, 16, true); text(36, 'data'); v.setUint32(40, samples * 2, true);
  let at = 44;
  for (const p of parts) {
    // Phones and computers here are all little-endian, like WAV.
    bytes.set(new Uint8Array(p.buffer, p.byteOffset, p.byteLength), at);
    at += p.byteLength;
  }
  return bytes;
}
