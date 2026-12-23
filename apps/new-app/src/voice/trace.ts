/** The voice line, packed as short text for saving: a number every 0.04 s, empty = silence. Pure. */
import type { Point } from './notes.ts';

export const TRACE_STEP = 0.04;
export type TracePoint = { t: number; midi: number | null };

export function packLine(line: readonly Point[]): string {
  if (!line.length) return '';
  const out: string[] = [];
  let at = 0;
  const end = line[line.length - 1].t;
  for (let t = 0; t <= end; t += TRACE_STEP) {
    while (at < line.length - 1 && line[at].t < t) at++;
    const m = line[at].t - t > TRACE_STEP ? null : line[at].midi;
    out.push(m === null ? '' : Math.round(m * 20).toString(36));
  }
  return out.join(',');
}
export function unpackLine(text: string): TracePoint[] {
  return text ? text.split(',').map((s, i) => ({ t: i * TRACE_STEP, midi: s ? parseInt(s, 36) / 20 : null })) : [];
}
