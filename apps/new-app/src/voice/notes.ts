/** From pitch frames to what a singing teacher hears: phrases, notes, vibrato, slides. Pure. */
import { hzToMidi, mean, median, slope, std } from './music.ts';
import { HOP, type Frame } from './pitch.ts';

/** One point of the voice line. midi is null where there is no singing. */
export type Point = { t: number; midi: number | null; db: number; /** see Frame.ring */ ring?: number };

export type Note = {
  from: number;
  to: number;
  /** Middle of the note, in midi with cents. */
  midi: number;
  /** How much the pitch shakes around its own line, in cents, without the vibrato. */
  shake: number;
  /** Cents per second, up is positive. */
  drift: number;
  /** Cents the note starts below (minus) or above its middle. */
  scoop: number;
  vibrato: { hz: number; cents: number } | null;
  /** Loudness change from the first third to the last third, dB. */
  fade: number;
  db: number;
};
export type Phrase = { from: number; to: number };

const FPS = 1 / HOP;

/** Clean line: drops unclear frames, closes tiny holes, repairs short jumps of a full octave. */
export function cleanLine(frames: readonly Frame[]): Point[] {
  const loud = frames.filter((f) => f.hz > 0 && f.clarity > 0.8).map((f) => f.db).sort((a, b) => a - b);
  const top = loud.length ? loud[Math.floor(loud.length * 0.9)] : 0;
  const gate = Math.max(-58, top - 32);
  const out: Point[] = frames.map((f) => ({
    t: f.t, db: f.db, ring: f.ring, midi: f.hz > 0 && f.clarity >= 0.75 && f.db > gate ? hzToMidi(f.hz) : null,
  }));
  // Lonely frames are noise.
  forRuns(out, (a, b) => { if (b - a < 4) for (let i = a; i < b; i++) out[i].midi = null; });
  // An octave jump shorter than 0.12 s is a tracking mistake.
  forRuns(out, (a, b) => {
    for (let i = a + 1; i < b; i++) {
      const jump = out[i].midi! - out[i - 1].midi!;
      if (Math.abs(Math.abs(jump) - 12) > 1) continue;
      let j = i;
      while (j < b && Math.abs(out[j].midi! - out[i].midi!) < 1.5) j++;
      if (j - i <= 6 && (j === b || Math.abs(out[j].midi! - out[i - 1].midi!) < 3)) for (let k = i; k < j; k++) out[k].midi! -= Math.sign(jump) * 12;
    }
  });
  // Holes up to 0.06 s between close notes.
  for (let i = 1; i < out.length; i++) {
    if (out[i].midi !== null || out[i - 1].midi === null) continue;
    let j = i;
    while (j < out.length && out[j].midi === null) j++;
    if (j < out.length && j - i <= 3 && Math.abs(out[j].midi! - out[i - 1].midi!) < 1) {
      const a = out[i - 1].midi!, b = out[j].midi!;
      for (let k = i; k < j; k++) out[k].midi = a + ((b - a) * (k - i + 1)) / (j - i + 1);
    }
    i = j;
  }
  return out;
}

export function forRuns(line: readonly Point[], fn: (from: number, to: number) => void) {
  for (let i = 0; i < line.length; ) {
    if (line[i].midi === null) { i++; continue; }
    let j = i;
    while (j < line.length && line[j].midi !== null) j++;
    fn(i, j);
    i = j;
  }
}

/** Singing between breaths: a break of 0.25 s or more ends a phrase. */
export function phrases(line: readonly Point[]): Phrase[] {
  const out: Phrase[] = [];
  forRuns(line, (a, b) => {
    const from = line[a].t, to = line[b - 1].t + HOP, last = out[out.length - 1];
    if (last && from - last.to < 0.25) last.to = to;
    else out.push({ from, to });
  });
  return out.filter((p) => p.to - p.from >= 0.3);
}

/** Running average over about one vibrato wave. */
export function smooth(v: readonly number[], half = 5): number[] {
  return v.map((_, i) => {
    const r = Math.min(half, i, v.length - 1 - i);
    return mean(v.slice(i - r, i + r + 1));
  });
}

/** Regular waves of 4-8.5 a second around the middle. */
export function findVibrato(midi: readonly number[]): Note['vibrato'] {
  if (midi.length < 0.6 * FPS) return null;
  const base = smooth(midi, 7);
  const x = midi.map((m, i) => (m - base[i]) * 100).slice(4, -4);
  const power = mean(x.map((v) => v * v));
  if (!(power > 60)) return null;
  let best = 0, at = 0;
  const corr = (lag: number) => {
    let s = 0, a = 0, b = 0;
    for (let i = 0; i + lag < x.length; i++) { s += x[i] * x[i + lag]; a += x[i] ** 2; b += x[i + lag] ** 2; }
    return s / Math.sqrt(a * b + 1e-9);
  };
  const lo = Math.floor(FPS / 8.5), hi = Math.min(Math.ceil(FPS / 4), Math.floor(x.length / 2));
  for (let lag = lo; lag <= hi; lag++) { const c = corr(lag); if (c > best) { best = c; at = lag; } }
  if (best < 0.62 || at === 0) return null;
  const a = corr(at - 1), c = corr(at + 1), den = a - 2 * best + c;
  const lag = den < 0 ? at + Math.max(-0.5, Math.min(0.5, (0.5 * (a - c)) / den)) : at;
  // The running average eats a little of the wave, so the size is measured from its peaks' power.
  return { hz: FPS / lag, cents: Math.sqrt(2 * power) };
}

export function notes(line: readonly Point[]): Note[] {
  const out: Note[] = [];
  forRuns(line, (a, b) => {
    const midi = line.slice(a, b).map((p) => p.midi!);
    const s = smooth(midi);
    let from = 0;
    const close = (to: number) => {
      if (to - from >= 0.14 * FPS) {
        const n = describe(line.slice(a + from, a + to), midi.slice(from, to), s.slice(from, to));
        if (n) out.push(n);
      }
    };
    for (let i = 1; i < s.length; i++) {
      const mid = median(s.slice(Math.max(from, i - 20), i));
      // A new note: three frames in a row away from this one.
      if (i + 2 < s.length && [0, 1, 2].every((k) => Math.abs(s[i + k] - mid) > 0.6)) {
        close(i);
        from = i;
      }
    }
    close(s.length);
  });
  return out;
}

function describe(points: readonly Point[], raw: number[], line: number[]): Note | null {
  const n = raw.length, cut = Math.floor(n * 0.15);
  const core = line.slice(cut, n - cut);
  const middle = median(core);
  // A slide between two notes is not a note.
  if (Math.abs(core[core.length - 1] - core[0]) > 0.5 && n < 0.5 * FPS) return null;
  const step = slope(core);
  const vibrato = findVibrato(raw);
  const own = vibrato ? core : raw.slice(cut, n - cut);
  const first = raw.slice(0, Math.max(3, Math.round(0.1 * FPS)));
  const third = Math.max(1, Math.floor(n / 3));
  const db = points.map((p) => p.db);
  return {
    from: points[0].t, to: points[n - 1].t + HOP, midi: middle, vibrato,
    shake: std(own.map((m, i) => (m - step * i) * 100)),
    drift: step * FPS * 100,
    scoop: n > 0.3 * FPS ? (mean(first) - middle) * 100 : 0,
    fade: mean(db.slice(-third - 2, -2)) - mean(db.slice(2, third + 2)),
    db: mean(db),
  };
}
