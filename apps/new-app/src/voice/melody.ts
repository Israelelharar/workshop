/** A tune as phrases of notes, whoever it came from: the library (songs.ts) or a recording of the singer. Pure. */
import type { ExerciseRound } from './exercises.ts';
import { median } from './music.ts';
import { notes, type Point } from './notes.ts';
import type { Tone } from './synth.ts';
import { TRACE_STEP, type TracePoint } from './trace.ts';

/** midi null = a rest. Lengths in seconds. */
export type MelodyNote = { midi: number | null; dur: number };
export type Melody = MelodyNote[][];

const BREATH = 0.32, LONGEST = 14, MOST = 16;

/** The direction the singer's own tuning leans, -0.5 to 0.5 half tones, so a whole recording that is a little low still lands on the right notes. */
function lean(midi: readonly number[]): number {
  let x = 0, y = 0;
  for (const m of midi) { x += Math.cos(2 * Math.PI * m); y += Math.sin(2 * Math.PI * m); }
  return Math.atan2(y, x) / (2 * Math.PI);
}

/** Learns a tune from a solo recording. It knows only what it heard: a wrong note in the recording becomes a wrong note in the tune. */
export function melodyFrom(line: readonly TracePoint[]): Melody {
  const points: Point[] = line.map((p) => ({ t: p.t, midi: p.midi, db: 0 }));
  const heard = notes(stretch(points)).filter((n) => n.to - n.from >= 0.1);
  if (heard.length < 3) return [];
  const own = lean(heard.map((n) => n.midi));
  const parts: { midi: number; from: number; to: number }[][] = [[]];
  for (const n of heard) {
    const part = parts[parts.length - 1], last = part[part.length - 1], midi = Math.round(n.midi - own);
    if (last && (n.from - last.to >= BREATH || part.length >= MOST || n.to - part[0].from > LONGEST)) { parts.push([{ midi, from: n.from, to: n.to }]); continue; }
    // The tail of a slide is not a note of its own.
    if (last && last.midi === midi && n.from - last.to < 0.05 && n.to - n.from < 0.2) { last.to = n.to; continue; }
    part.push({ midi, from: n.from, to: n.to });
  }
  return parts.filter((p) => p.length >= 2 || (p.length === 1 && p[0].to - p[0].from > 0.6)).map((p) => p.flatMap((n, i): MelodyNote[] => {
    const next = p[i + 1], room = next ? next.from - n.from : n.to - n.from;
    // A small hole belongs to the note before it, a bigger one is a rest.
    return next && next.from - n.to > 0.18 ? [{ midi: n.midi, dur: r2(n.to - n.from) }, { midi: null, dur: r2(next.from - n.to) }] : [{ midi: n.midi, dur: r2(room) }];
  }));
}
const r2 = (x: number) => Math.round(x * 100) / 100;

/** notes() counts frames of 0.02 s and the saved line has 0.04 s, so every point is put in twice. */
function stretch(p: readonly Point[]): Point[] {
  return p.flatMap((a, i) => { const b = p[i + 1]; return [a, { ...a, t: a.t + TRACE_STEP / 2, midi: a.midi !== null && b && b.midi !== null && Math.abs(b.midi - a.midi) < 1 ? (a.midi + b.midi) / 2 : a.midi }]; });
}

export const sungOf = (phrase: readonly MelodyNote[]) => phrase.filter((n): n is { midi: number; dur: number } => n.midi !== null);
export const secondsOf = (phrase: readonly MelodyNote[]) => phrase.reduce((s, n) => s + n.dur, 0);
export function rangeOf(m: Melody): { low: number; high: number } | null {
  const all = m.flatMap((p) => sungOf(p).map((n) => n.midi));
  return all.length ? { low: Math.min(...all), high: Math.max(...all) } : null;
}
/** How many half tones to move a tune, so that it sits in the middle of the voice. `fits` = nothing is outside it. */
export function fitTo(m: Melody, voice: { low: number; high: number }): { move: number; fits: boolean } {
  const r = rangeOf(m);
  if (!r) return { move: 0, fits: true };
  // A little under the middle: high notes tire, low ones do not.
  const move = Math.round((voice.low + voice.high) / 2 - 1 - (r.low + r.high) / 2);
  return { move, fits: r.low + move >= voice.low && r.high + move <= voice.high };
}

export type Way = { /** half tones */ move: number; /** 1 = as written, 0.7 = slower */ speed: number; /** the whole tune is played before singing, or only its first note */ help: 'all' | 'first' };
/** One phrase to listen to and to sing back. */
export function roundOf(phrase: readonly MelodyNote[], { move, speed, help }: Way, say: string): ExerciseRound {
  const tones: Tone[] = [], sung = sungOf(phrase);
  for (const n of phrase) {
    if (n.midi === null) { if (tones.length) tones[tones.length - 1].gap = (tones[tones.length - 1].gap ?? 0) + n.dur / speed; continue; }
    // A repeated note needs a small break, or it is heard as one long note.
    const dur = n.dur / speed, gap = Math.min(0.06, dur * 0.15);
    tones.push({ midi: n.midi + move, dur: dur - gap, gap });
  }
  const starts: number[] = [];
  let at = 0;
  for (const n of phrase) { if (n.midi !== null) starts.push(at); at += n.dur / speed; }
  return { guide: help === 'all' ? tones : [{ midi: sung[0].midi + move, dur: 0.9 }], targets: sung.map((n) => n.midi + move), starts, sing: Math.max(2.4, at * 1.2 + 1), say };
}

/**
 * Rhythm: how far the beginnings of the notes are from where they should be, as a part of a middle note of the phrase.
 * Singing all of it faster or slower does not count. null = too few notes to tell.
 */
export function rhythmError(starts: readonly number[], sung: readonly (number | null)[]): number | null {
  const pairs = starts.flatMap((s, i): [number, number][] => (sung[i] === null || sung[i] === undefined ? [] : [[s, sung[i]!]]));
  if (pairs.length < 4) return null;
  const mx = pairs.reduce((a, p) => a + p[0], 0) / pairs.length, my = pairs.reduce((a, p) => a + p[1], 0) / pairs.length;
  const v = pairs.reduce((a, p) => a + (p[0] - mx) ** 2, 0), k = v > 0 ? pairs.reduce((a, p) => a + (p[0] - mx) * (p[1] - my), 0) / v : 1;
  if (!(k > 0.2)) return null;
  const step = median(pairs.slice(1).map((p, i) => p[0] - pairs[i][0]));
  return step > 0 ? median(pairs.map((p) => Math.abs(p[1] - my - k * (p[0] - mx)))) / (k * step) : null;
}
