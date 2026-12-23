/**
 * Live pitch tracking (YIN), one frame every 20 ms, in plain TypeScript.
 *
 * Phones run this in Hermes, without a fast compiler, so the search is done twice:
 * a rough one on a third of the samples, then a precise one only around the answer.
 * Pure: no React, no Expo. Tested with synthetic voices in tests/voice.test.ts.
 */
export type Frame = {
  /** Seconds from the start of the recording, middle of the window. */
  t: number;
  /** 0 when there is no clear note. */
  hz: number;
  /** 0..1, how clearly the sound repeats itself. */
  clarity: number;
  /** Loudness, dB below full scale. */
  db: number;
  /** The ringing part of the voice: energy at 2-4 kHz against energy below 2 kHz, dB. Says something only next to another note of the same singer in the same recording. */
  ring: number;
};

export const HOP = 0.02;
export const MIN_HZ = 65;
export const MAX_HZ = 1200;
const WINDOW_S = 0.043;

/** Low-pass filter, windowed sinc. cutoff is a fraction of the sample rate. */
function lowpass(taps: number, cutoff: number): Float32Array {
  const h = new Float32Array(taps), m = (taps - 1) / 2;
  let sum = 0;
  for (let i = 0; i < taps; i++) {
    const x = i - m;
    const sinc = x === 0 ? 2 * cutoff : Math.sin(2 * Math.PI * cutoff * x) / (Math.PI * x);
    h[i] = sinc * (0.54 - 0.46 * Math.cos((2 * Math.PI * i) / (taps - 1)));
    sum += h[i];
  }
  for (let i = 0; i < taps; i++) h[i] /= sum;
  return h;
}

/** Keeps every n-th sample, after removing what would fold back. Keeps state between chunks. */
class Decimator {
  private readonly h: Float32Array;
  private tail: Float32Array;
  private phase = 0;
  readonly factor: number;
  constructor(factor: number) {
    this.factor = factor;
    this.h = lowpass(factor * 8 + 1, 0.42 / factor);
    this.tail = new Float32Array(this.h.length - 1);
  }
  push(x: Float32Array): Float32Array {
    if (this.factor === 1) return x;
    const { h, tail, factor } = this;
    const all = new Float32Array(tail.length + x.length);
    all.set(tail); all.set(x, tail.length);
    const out = new Float32Array(Math.ceil((x.length - this.phase) / factor));
    let n = 0, i = this.phase;
    for (; i < x.length; i += factor) {
      let s = 0;
      for (let k = 0; k < h.length; k++) s += h[k] * all[i + k];
      out[n++] = s;
    }
    this.phase = i - x.length;
    this.tail = all.slice(all.length - tail.length);
    return out.subarray(0, n);
  }
}

/** Two-pole filter (RBJ), used in pairs. */
class Biquad {
  private x1 = 0; private x2 = 0; private y1 = 0; private y2 = 0;
  private readonly b0: number; private readonly b1: number; private readonly b2: number; private readonly a1: number; private readonly a2: number;
  constructor(kind: 'low' | 'high', hz: number, rate: number) {
    const w = (2 * Math.PI * hz) / rate, c = Math.cos(w), a = Math.sin(w) / Math.SQRT2, n = 1 + a, side = kind === 'low' ? 1 - c : 1 + c;
    this.b0 = side / 2 / n; this.b1 = (kind === 'low' ? side : -side) / n; this.b2 = this.b0; this.a1 = (-2 * c) / n; this.a2 = (1 - a) / n;
  }
  run(x: number): number {
    const y = this.b0 * x + this.b1 * this.x1 + this.b2 * this.x2 - this.a1 * this.y1 - this.a2 * this.y2;
    this.x2 = this.x1; this.x1 = x; this.y2 = this.y1; this.y1 = y;
    return y;
  }
}
/** Energy of the two parts of the voice, one number for each hop. */
class Ring {
  private readonly low: Biquad[]; private readonly band: Biquad[]; private readonly hop: number;
  private at = 0; private first = 0;
  private lows: number[] = [0]; private bands: number[] = [0];
  constructor(rate: number, hop: number) {
    this.hop = hop;
    this.low = [new Biquad('low', 2000, rate), new Biquad('low', 2000, rate)];
    this.band = [new Biquad('high', 2150, rate), new Biquad('high', 2150, rate), new Biquad('high', 2150, rate), new Biquad('low', 4000, rate), new Biquad('low', 4000, rate)];
  }
  push(x: number) {
    let l = x, b = x;
    for (const f of this.low) l = f.run(l);
    for (const f of this.band) b = f.run(b);
    const i = this.lows.length - 1;
    this.lows[i] += l * l; this.bands[i] += b * b;
    if (++this.at === this.hop) { this.at = 0; this.lows.push(0); this.bands.push(0); }
  }
  /** For frame number n, which begins at sample n * hop and is about two hops long. */
  of(n: number): number {
    const i = n - this.first, l = this.lows[i] + this.lows[i + 1], b = this.bands[i] + this.bands[i + 1];
    if (i > 400) { this.lows.splice(0, i); this.bands.splice(0, i); this.first = n; }
    return 10 * Math.log10((b + 1e-9) / (l + 1e-9));
  }
}

export class PitchTracker {
  /** Sample rate of the stored sound and of the precise search. */
  readonly rate: number;
  private readonly first: Decimator;
  private readonly second: Decimator;
  /** Rough search runs on every 3rd sample, or every 2nd when the microphone is slow. */
  private readonly k: number;
  private readonly hop: number;
  private readonly win: number;
  private readonly maxTau: number;
  private fine: Float32Array;
  private coarse: Float32Array;
  private have = 0;
  private haveCoarse = 0;
  private frameNo = 0;
  private hpX = 0;
  private hpY = 0;
  private readonly hpA: number;
  private readonly norm: Float32Array;
  private readonly ring: Ring;

  constructor(inputRate: number) {
    this.first = new Decimator(Math.max(1, Math.floor(inputRate / 22000)));
    this.rate = inputRate / this.first.factor;
    const k = (this.k = this.rate >= 20000 ? 3 : 2);
    this.second = new Decimator(k);
    // Coarse frames must line up with fine ones, so the hop and the window divide by k.
    this.hop = Math.round((this.rate * HOP) / k) * k;
    this.win = Math.round((this.rate * WINDOW_S) / k) * k;
    this.maxTau = Math.ceil(this.rate / MIN_HZ / k) * k;
    this.fine = new Float32Array((this.win + this.maxTau + 8) * 4);
    this.coarse = new Float32Array(Math.ceil(this.fine.length / k) + 8);
    this.hpA = Math.exp((-2 * Math.PI * 50) / this.rate);
    this.norm = new Float32Array(this.maxTau / k + 2);
    this.ring = new Ring(this.rate, this.hop);
  }

  /** Feed sound of any length. Returns the new frames, and the sound at `rate` for saving. */
  push(input: Float32Array): { frames: Frame[]; pcm: Float32Array } {
    const pcm = this.first.push(input);
    const clean = new Float32Array(pcm.length);
    for (let i = 0; i < pcm.length; i++) {
      // Rumble and constant offset out (below 50 Hz).
      this.hpY = this.hpA * (this.hpY + pcm[i] - this.hpX);
      this.hpX = pcm[i];
      clean[i] = this.hpY;
      this.ring.push(this.hpY);
    }
    const low = this.second.push(clean);
    this.fine = append(this.fine, this.have, clean);
    this.coarse = append(this.coarse, this.haveCoarse, low);
    this.have += clean.length;
    this.haveCoarse += low.length;

    const frames: Frame[] = [];
    const need = this.win + this.maxTau + 6;
    let start = 0;
    while (start + need <= this.have && start / this.k + need / this.k <= this.haveCoarse) {
      frames.push(this.frame(start));
      start += this.hop;
      this.frameNo++;
    }
    if (start > 0) {
      this.fine.copyWithin(0, start, this.have);
      this.coarse.copyWithin(0, start / this.k, this.haveCoarse);
      this.have -= start;
      this.haveCoarse -= start / this.k;
    }
    return { frames, pcm };
  }

  private frame(start: number): Frame {
    const { fine, coarse, win, maxTau, norm, rate, k: step } = this;
    const t = (this.frameNo * this.hop + (win + maxTau) / 2) / rate;
    let e = 0;
    for (let i = start; i < start + win; i++) e += fine[i] * fine[i];
    const db = 10 * Math.log10(e / win + 1e-12), ring = this.ring.of(this.frameNo);
    if (db < -65) return { t, hz: 0, clarity: 0, db, ring };

    // Rough search.
    const c0 = start / step, cw = win / step, cMax = maxTau / step;
    const cMin = Math.max(2, Math.floor(rate / step / MAX_HZ));
    let run = 0, best = -1;
    norm[0] = 1;
    for (let tau = 1; tau <= cMax; tau++) {
      let d = 0;
      for (let i = c0, end = c0 + cw; i < end; i++) {
        const v = coarse[i] - coarse[i + tau];
        d += v * v;
      }
      run += d;
      norm[tau] = run > 0 ? (d * tau) / run : 1;
      // The first clear dip is the note. Nothing after it matters, so the search stops there.
      if (tau > cMin && norm[tau - 1] < 0.15 && norm[tau] >= norm[tau - 1]) { best = tau - 1; break; }
    }
    if (best < 0) {
      best = cMin;
      for (let tau = cMin; tau < cMax; tau++) if (norm[tau] < norm[best]) best = tau;
    }
    const clarity = Math.max(0, Math.min(1, 1 - norm[best]));
    if (clarity < 0.5) return { t, hz: 0, clarity, db, ring };

    // Precise search around it.
    const from = Math.max(2, best * step - 4), to = Math.min(maxTau + 4, best * step + 4);
    const d: number[] = [];
    let at = from;
    for (let tau = from; tau <= to; tau++) {
      let s = 0;
      for (let i = start, end = start + win; i < end; i++) {
        const v = fine[i] - fine[i + tau];
        s += v * v;
      }
      d.push(s);
      if (s < d[at - from]) at = tau;
    }
    const k = at - from;
    let shift = 0;
    if (k > 0 && k < d.length - 1) {
      const a = d[k - 1], b = d[k], c = d[k + 1];
      const den = a - 2 * b + c;
      if (den > 0) shift = (0.5 * (a - c)) / den;
    }
    const hz = rate / (at + shift);
    return hz < MIN_HZ || hz > MAX_HZ ? { t, hz: 0, clarity, db, ring } : { t, hz, clarity, db, ring };
  }
}

function append(buf: Float32Array, have: number, more: Float32Array): Float32Array {
  if (have + more.length > buf.length) {
    const bigger = new Float32Array((have + more.length) * 2);
    bigger.set(buf.subarray(0, have));
    buf = bigger;
  }
  buf.set(more, have);
  return buf;
}
