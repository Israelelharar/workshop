/** Fits what was sung to the notes that were asked for, in order, whatever the speed. Pure. */
import { centsOff, median } from './music.ts';
import { HOP } from './pitch.ts';
import type { Point } from './notes.ts';

export type Hit = {
  target: number;
  /** Cents from the target, minus is low. null = the note was not sung. */
  cents: number | null;
  /** Sung this many octaves away. */
  octaves: number;
  from: number;
  to: number;
};

const MISSED = 180;

/** Best split of the sung frames into the asked notes (dynamic programming). Every note gets at least 0.08 s. */
export function alignNotes(line: readonly Point[], targets: readonly number[]): Hit[] {
  const sung = line.filter((p) => p.midi !== null) as { t: number; midi: number; db: number }[];
  const n = sung.length, m = targets.length, least = 4;
  if (m === 0) return [];
  if (n < m * least) return targets.map((target) => ({ target, cents: null, octaves: 0, from: 0, to: 0 }));
  // The same octave for the whole round: singing all of it an octave lower is fine.
  const shift = Math.round((median(sung.map((p) => p.midi)) - median(targets)) / 12) * 12;
  const cost = (i: number, j: number) => Math.min(300, Math.abs(sung[i].midi - targets[j] - shift) * 100);
  // best[j][i]: frames 0..i-1 given to notes 0..j
  const best = Array.from({ length: m }, () => new Float64Array(n + 1).fill(Infinity));
  const cut = Array.from({ length: m }, () => new Int32Array(n + 1));
  const sum = targets.map((_, j) => {
    const s = new Float64Array(n + 1);
    for (let i = 0; i < n; i++) s[i + 1] = s[i] + cost(i, j);
    return s;
  });
  for (let i = least; i <= n; i++) best[0][i] = sum[0][i];
  for (let j = 1; j < m; j++) {
    let low = Infinity, at = 0;
    for (let i = (j + 1) * least; i <= n; i++) {
      const k = i - least, v = best[j - 1][k] - sum[j][k];
      if (v < low) { low = v; at = k; }
      best[j][i] = low + sum[j][i];
      cut[j][i] = at;
    }
  }
  const ends = new Array<number>(m);
  ends[m - 1] = n;
  for (let j = m - 1; j > 0; j--) ends[j - 1] = cut[j][ends[j]];
  return targets.map((target, j) => {
    const a = j ? ends[j - 1] : 0, b = ends[j];
    // The slide into the note and out of it do not count.
    const trim = Math.floor((b - a) * 0.25);
    const mid = median(sung.slice(a + trim, b - trim).map((p) => p.midi));
    const off = (mid - target - shift) * 100;
    const { octaves } = centsOff(mid, target);
    return { target, cents: Math.abs(off) > MISSED ? null : off, octaves, from: sung[a].t, to: sung[b - 1].t + HOP };
  });
}
