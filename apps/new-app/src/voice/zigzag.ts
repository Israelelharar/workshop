/** The voice drawn as a zigzag, like a sound wave that climbs and falls with the melody. Every sung phrase opens with a note head and ends in a point. Pure. */
import type { TracePoint } from './trace.ts';

type Dot = { t: number; midi: number };
export type Zigzag = { /** the zigzag of all phrases */ line: string; /** the note heads */ heads: { x: number; y: number }[] };
export type ZigzagOptions = {
  x: (t: number) => number;
  y: (midi: number) => number;
  /** Width of half a tooth, in pixels. */
  tooth?: number;
  /** Height of a tooth above and below the voice, in pixels. */
  swing?: number;
};

/** Silences shorter than this do not break a phrase, and shorter sounds are not drawn: they are breath, not singing. */
const GAP = 0.14, SHORTEST = 0.16, LEAP = 9;

export function phrases(points: readonly TracePoint[]): Dot[][] {
  const out: Dot[][] = [];
  let now: Dot[] = [];
  for (const p of points) {
    if (p.midi === null) continue;
    const last = now[now.length - 1];
    if (last && (p.t - last.t > GAP || Math.abs(p.midi - last.midi) > LEAP)) { out.push(now); now = []; }
    now.push({ t: p.t, midi: p.midi });
  }
  if (now.length) out.push(now);
  return out.filter((d) => d[d.length - 1].t - d[0].t >= SHORTEST);
}

/** The mean height around a moment, so that a shaky measurement does not break the teeth. */
function smooth(d: readonly Dot[], reach: number): Dot[] {
  let a = 0, b = 0, sum = 0;
  return d.map((p) => {
    while (b < d.length && d[b].t <= p.t + reach) sum += d[b++].midi;
    while (d[a].t < p.t - reach) sum -= d[a++].midi;
    return { t: p.t, midi: sum / (b - a) };
  });
}

/** The teeth stand on fixed moments in time, so they do not run about while the picture moves. */
export function zigzag(points: readonly TracePoint[], { x, y, tooth = 5, swing = 8 }: ZigzagOptions): Zigzag {
  const speed = x(1) - x(0);
  if (!(speed > 0)) return { line: '', heads: [] };
  const step = tooth / speed, heads: Zigzag['heads'] = [];
  let line = '';
  for (const raw of phrases(points)) {
    const d = smooth(raw, Math.min(0.12, Math.max(0.05, step))), from = d[0].t, to = d[d.length - 1].t;
    // Grows out of the note head quickly, and closes slowly.
    const rise = Math.min((to - from) * 0.25, step * 3), fall = Math.min((to - from) * 0.5, step * 7);
    let i = 0;
    const at = (t: number) => {
      while (i < d.length - 2 && d[i + 1].t < t) i++;
      const p = d[i], q = d[Math.min(i + 1, d.length - 1)], k = q.t > p.t ? Math.min(1, Math.max(0, (t - p.t) / (q.t - p.t))) : 0;
      return p.midi + (q.midi - p.midi) * k;
    };
    const X = (n: number) => n.toFixed(1);
    line += `M${X(x(from))} ${X(y(d[0].midi))}`;
    for (let n = Math.floor(from / step) + 1; n * step < to; n++) {
      const t = n * step, size = swing * Math.min(1, (t - from) / rise, (to - t) / fall);
      line += `L${X(x(t))} ${X(y(at(t)) + (n % 2 ? size : -size))}`;
    }
    line += `L${X(x(to))} ${X(y(d[d.length - 1].midi))}`;
    heads.push({ x: x(from), y: y(d[0].midi) });
  }
  return { line, heads };
}

/** Only the singing, with the silences cut short. For a small picture of a whole recording. */
export function withoutSilence(points: readonly TracePoint[], pause = 0.3): TracePoint[] {
  const out: TracePoint[] = [];
  let at = 0;
  for (const d of phrases(points)) {
    const from = d[0].t;
    out.push(...d.map((p) => ({ t: at + p.t - from, midi: p.midi })));
    at += d[d.length - 1].t - from + pause;
  }
  return out;
}
