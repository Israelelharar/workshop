/** Measures one recording. Numbers only; the words are in coach.ts. Pure. */
import { alignNotes, type Hit } from './align.ts';
import { rhythmError } from './melody.ts';
import { curve, mean, median, std } from './music.ts';
import { cleanLine, notes, phrases, type Note, type Point } from './notes.ts';
import { HOP, type Frame } from './pitch.ts';
import type { Mark } from './programme.ts';

export type Round = { /** notes to sing, midi. Empty = no fixed notes */ targets: number[]; from: number; to: number; /** when each target should begin, see ExerciseRound */ starts?: number[] };
export type Kind = 'free' | 'notes' | 'long' | 'siren' | 'range' | 'swell' | 'ear';

/** Scores are 0-100. null = this could not be measured here, and the app says so instead of guessing. */
export type Scores = { total: number | null; pitch: number | null; steady: number | null; breath: number | null; volume: number | null };

export type Report = {
  v: 1;
  kind: Kind;
  seconds: number;
  sungSeconds: number;
  scores: Scores;
  /** Why the result may be wrong. */
  warnings: ('silent' | 'quiet' | 'clipped' | 'noisy')[];
  hits: Hit[];
  /** Middle of |error| in cents. For free singing: from the nearest note of the singer's own tuning. */
  error: number | null;
  /** Free singing: how far the singer's own tuning is from a piano, cents. */
  tuning: number | null;
  /** Free singing: tuning at the end minus tuning at the start, cents. */
  sink: number | null;
  shake: number | null;
  vibrato: { hz: number; cents: number; share: number } | null;
  scoops: number;
  longest: number;
  phrase: number | null;
  fade: number | null;
  range: { low: number; high: number } | null;
  swell: number | null;
  breaks: number;
  /** Notes worth listening to again. */
  spots: { t: number; cents: number; midi: number }[];
  noteCount: number;
  /** How far note beginnings are from their place, as a part of one middle note. Only for tunes. */
  rhythm?: number | null;
  /** For each round: energy at 2-4 kHz against the energy below it, dB. Comparable only inside one recording. */
  ring?: (number | null)[];
  /** For each round: middle loudness of the singing, dB. */
  loud?: (number | null)[];
  /** Set when it is saved, see programme.ts. */
  mark?: Mark;
};

export type Analysis = { report: Report; line: Point[]; notes: Note[] };

export const PITCH_CURVE = [[8, 100], [15, 92], [25, 80], [35, 66], [50, 48], [75, 22], [100, 5], [150, 0]] as const;
/** With no known tune the error can never pass 50, and pure luck gives 25. */
const FREE_CURVE = [[5, 100], [8, 92], [12, 78], [16, 58], [20, 36], [25, 12], [30, 0]] as const;
const SHAKE_CURVE = [[5, 100], [10, 90], [18, 72], [28, 50], [45, 22], [70, 0]] as const;
const LONG_CURVE = [[1, 5], [4, 30], [8, 55], [12, 75], [18, 92], [25, 100]] as const;
const FADE_CURVE = [[2, 100], [5, 84], [9, 58], [14, 28], [20, 5]] as const;

export function analyze(frames: readonly Frame[], kind: Kind, rounds: readonly Round[] = [], clippedShare = 0): Analysis {
  const line = cleanLine(frames);
  const all = notes(line);
  const parts = phrases(line);
  const sung = line.filter((p) => p.midi !== null);
  const sungSeconds = sung.length * HOP;
  const seconds = frames.length * HOP;
  const warnings: Report['warnings'] = [];
  const quiet = line.filter((p) => p.midi === null).map((p) => p.db).sort((a, b) => a - b);
  const loud = sung.length ? median(sung.map((p) => p.db)) : -99;
  if (sungSeconds < (kind === 'long' || kind === 'range' ? 0.6 : 1)) warnings.push('silent');
  else {
    if (loud < -46) warnings.push('quiet');
    if (clippedShare > 0.002) warnings.push('clipped');
    // Room noise, against the voice. Quietest fifth, so breaths do not count.
    if (quiet.length > 15 && loud - quiet[Math.floor(quiet.length / 5)] < 14) warnings.push('noisy');
  }
  const silent = warnings.includes('silent');
  const held = all.filter((n) => n.to - n.from >= 0.35);
  const weight = (n: Note) => Math.min(2, n.to - n.from);

  // ---- pitch
  let error: number | null = null, pitch: number | null = null, tuning: number | null = null, sink: number | null = null;
  let hits: Hit[] = [];
  let rhythm: number | null = null;
  let spots: Report['spots'] = [];
  if (kind === 'notes' || kind === 'long' || kind === 'swell') {
    const byRound = rounds.map((r) => alignNotes(line.filter((p) => p.t >= r.from && p.t < r.to), r.targets));
    hits = byRound.flat();
    const beats = rounds.map((r, i) => (r.starts ? rhythmError(r.starts, byRound[i].map((h) => (h.cents === null ? null : h.from))) : null)).filter((x): x is number => x !== null);
    if (beats.length) rhythm = mean(beats);
    const got = hits.filter((h) => h.cents !== null);
    if (got.length && !silent) {
      error = median(got.map((h) => Math.abs(h.cents!)));
      pitch = Math.round(mean(hits.map((h) => (h.cents === null ? 0 : curve(Math.abs(h.cents), PITCH_CURVE)))));
      spots = got.filter((h) => Math.abs(h.cents!) >= 30).map((h) => ({ t: h.from, cents: h.cents!, midi: h.target }));
    } else if (!silent) pitch = 0;
  } else if (kind === 'free' && all.length >= 5 && !silent) {
    const own = tuningOf(all);
    tuning = own;
    const off = all.map((n) => ({ n, cents: wrap((n.midi - own / 100 - Math.round(n.midi - own / 100)) * 100) }));
    error = weightedMedian(off.map((o) => [Math.abs(o.cents), weight(o.n)]));
    pitch = Math.round(curve(error, FREE_CURVE));
    spots = off.filter((o) => Math.abs(o.cents) >= 28 && o.n.to - o.n.from >= 0.25).map((o) => ({ t: o.n.from, cents: o.cents, midi: Math.round(o.n.midi - own / 100) }));
    const half = Math.floor(all.length / 2);
    if (all.length >= 12) sink = wrap(tuningOf(all.slice(half)) - tuningOf(all.slice(0, half)));
  }
  spots = spots.sort((a, b) => Math.abs(b.cents) - Math.abs(a.cents)).slice(0, 5).sort((a, b) => a.t - b.t);

  // ---- steadiness
  const shake = held.length && kind !== 'siren' && kind !== 'range' && !silent ? weightedMedian(held.map((n) => [n.shake, weight(n)])) : null;
  const steady = shake === null ? null : Math.round(curve(shake, SHAKE_CURVE));
  const waves = held.filter((n) => n.vibrato);
  const longEnough = held.filter((n) => n.to - n.from >= 0.6).length;
  // One wavy note by chance is not a vibrato.
  const vibrato = waves.length && waves.length / longEnough >= 0.34 ? { hz: median(waves.map((n) => n.vibrato!.hz)), cents: median(waves.map((n) => n.vibrato!.cents)), share: waves.length / longEnough } : null;

  // ---- breath
  const lengths = parts.map((p) => p.to - p.from);
  const longest = lengths.length ? Math.max(...lengths) : 0;
  const longNotes = all.filter((n) => n.to - n.from >= 1.2);
  const fade = longNotes.length && kind !== 'swell' ? median(longNotes.map((n) => -n.fade)) : null;
  let breath: number | null = null;
  if (!silent && kind === 'long') breath = Math.round(0.7 * curve(longest, LONG_CURVE) + 0.3 * curve(fade ?? 2, FADE_CURVE));
  else if (!silent && kind === 'free' && fade !== null) breath = Math.round(curve(fade, FADE_CURVE));

  // ---- volume, range, slides
  const volumeWaves = held.length && kind !== 'swell' && kind !== 'siren' && kind !== 'range' ? median(held.map((n) => dbShake(line, n))) : null;
  let swell: number | null = null, volume = volumeWaves === null || silent ? null : Math.round(curve(volumeWaves, [[0.8, 100], [1.6, 84], [2.6, 60], [4, 32], [6, 5]]));
  if (kind === 'swell' && longNotes.length && !silent) {
    const n = longNotes.reduce((a, b) => (b.to - b.from > a.to - a.from ? b : a));
    const db = smoothDb(line, n), k = Math.max(3, Math.floor(db.length * 0.12));
    const peak = Math.max(...db.slice(k, -k));
    swell = Math.max(0, Math.min(peak - mean(db.slice(2, k)), peak - mean(db.slice(-k, -2))));
    volume = Math.round(curve(swell, [[1, 5], [4, 40], [8, 75], [12, 95], [16, 100]]));
  }
  const heldRange = all.filter((n) => n.to - n.from >= (kind === 'range' ? 0.4 : 0.25)).map((n) => n.midi);
  const moving = kind === 'siren' ? sung.map((p) => p.midi!) : heldRange;
  const range = moving.length && !silent ? { low: Math.min(...moving), high: Math.max(...moving) } : null;
  let breaks = 0;
  if (kind === 'siren' && !silent) {
    for (const p of parts) {
      const m = line.filter((x) => x.t >= p.from && x.t < p.to);
      for (let i = 2; i < m.length; i++) {
        if (m[i].midi === null || m[i - 1].midi === null) { if (m[i].midi === null && m[i - 1].midi !== null) breaks++; continue; }
        if (Math.abs(m[i].midi! - m[i - 1].midi!) > 1.5) breaks++;
      }
    }
    const width = range ? range.high - range.low : 0;
    pitch = null;
    volume = null;
    // A smooth slide over a wide range.
    const s = Math.round(0.55 * curve(breaks, [[0, 100], [1, 78], [2, 58], [4, 30], [8, 0]]) + 0.45 * curve(width, [[3, 5], [7, 45], [12, 80], [19, 100]]));
    return done({ total: s, pitch: null, steady: s, breath: null, volume: null });
  }
  if (kind === 'range') return done({ total: null, pitch: null, steady: null, breath: null, volume: null });

  const mix: [number | null, number][] =
    kind === 'long' ? [[pitch, 0.25], [steady, 0.35], [breath, 0.4]]
    : kind === 'swell' ? [[pitch, 0.25], [steady, 0.25], [volume, 0.5]]
    : kind === 'notes' ? [[pitch, 0.75], [steady, 0.25]]
    : [[pitch, 0.5], [steady, 0.25], [breath, 0.15], [volume, 0.1]];
  const known = mix.filter((x): x is [number, number] => x[0] !== null);
  // Without the main measure there is no honest total.
  const total = silent || !known.length || mix[0][0] === null ? null : Math.round(known.reduce((s, [v, w]) => s + v * w, 0) / known.reduce((s, [, w]) => s + w, 0));
  return done({ total, pitch, steady, breath, volume });

  function done(scores: Scores): Analysis {
    return {
      line, notes: all,
      report: {
        v: 1, kind, seconds: round(seconds, 1), sungSeconds: round(sungSeconds, 1), scores, warnings,
        hits: hits.map((h) => ({ ...h, cents: h.cents === null ? null : round(h.cents, 0), from: round(h.from, 2), to: round(h.to, 2) })),
        error: orNull(error, 0), tuning: orNull(tuning, 0), sink: orNull(sink, 0), shake: orNull(shake, 0),
        vibrato: vibrato && { hz: round(vibrato.hz, 1), cents: round(vibrato.cents, 0), share: round(vibrato.share, 2) },
        scoops: held.filter((n) => n.scoop < -60).length, longest: round(longest, 1),
        phrase: lengths.length >= 3 ? round(median(lengths), 1) : null, fade: orNull(fade, 1),
        range: range && { low: round(range.low, 1), high: round(range.high, 1) }, swell: orNull(swell, 1), breaks, rhythm: orNull(rhythm, 2), ring: rounds.length ? rounds.map((r) => middleOf(line, r, (p) => p.ring)) : undefined, loud: rounds.length ? rounds.map((r) => middleOf(line, r, (p) => p.db)) : undefined,
        spots: spots.map((s) => ({ t: round(s.t, 2), cents: round(s.cents, 0), midi: round(s.midi, 1) })), noteCount: all.length,
      },
    };
  }
}

/** The result of an ear exercise, in the same shape as a recording. */
export function earReport(right: number, of: number, seconds: number): Report {
  return { v: 1, kind: 'ear', seconds: round(seconds, 1), sungSeconds: 0, scores: { total: Math.round((right / of) * 100), pitch: null, steady: null, breath: null, volume: null }, warnings: [], hits: [], error: null, tuning: null, sink: null, shake: null,
    vibrato: null, scoops: 0, longest: 0, phrase: null, fade: null, range: null, swell: null, breaks: 0, spots: [], noteCount: 0 };
}

const round = (x: number, d: number) => Math.round(x * 10 ** d) / 10 ** d || 0;
const orNull = (x: number | null, d: number) => (x === null || !Number.isFinite(x) ? null : round(x, d));
const wrap = (c: number) => c - 100 * Math.round(c / 100);

/** The singer's own grid: average direction of all notes on a circle of 100 cents. */
function tuningOf(list: readonly Note[]): number {
  let x = 0, y = 0;
  for (const n of list) {
    const a = 2 * Math.PI * n.midi, w = Math.min(2, n.to - n.from);
    x += w * Math.cos(a); y += w * Math.sin(a);
  }
  return (Math.atan2(y, x) / (2 * Math.PI)) * 100;
}

function weightedMedian(v: [number, number][]): number {
  const s = [...v].sort((a, b) => a[0] - b[0]);
  const half = s.reduce((t, x) => t + x[1], 0) / 2;
  let run = 0;
  for (const [x, w] of s) if ((run += w) >= half) return x;
  return s.length ? s[s.length - 1][0] : NaN;
}

/** The middle of the sung part of a round, without its first and last moments. */
function middleOf(line: readonly Point[], r: Round, get: (p: Point) => number | undefined): number | null {
  const v = line.filter((p) => p.t >= r.from && p.t < r.to && p.midi !== null).map(get).filter((x): x is number => x !== undefined);
  const cut = Math.floor(v.length * 0.15), core = v.slice(cut, v.length - cut);
  return core.length >= 25 ? round(median(core), 1) : null;
}

function inNote(line: readonly Point[], n: Note) { return line.filter((p) => p.t >= n.from && p.t < n.to).map((p) => p.db); }
function smoothDb(line: readonly Point[], n: Note) {
  const db = inNote(line, n);
  return db.map((_, i) => mean(db.slice(Math.max(0, i - 3), i + 4)));
}
function dbShake(line: readonly Point[], n: Note): number {
  const db = inNote(line, n), s = smoothDb(line, n);
  return std(db.slice(3, -3).map((v, i) => v - s[i + 3])) * 1.6;
}
