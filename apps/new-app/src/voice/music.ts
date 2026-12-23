/** Notes, in Hebrew names. midi 69 = A4 = 440 Hz. Pure. */
const NAMES = ['דו', 'דו דיאז', 'רה', 'רה דיאז', 'מי', 'פה', 'פה דיאז', 'סול', 'סול דיאז', 'לה', 'לה דיאז', 'סי'];

export const hzToMidi = (hz: number) => 69 + 12 * Math.log2(hz / 440);
export const midiToHz = (midi: number) => 440 * 2 ** ((midi - 69) / 12);

/** "דו 4": the note name and its octave. */
export function noteName(midi: number, withOctave = true): string {
  const m = Math.round(midi);
  const name = NAMES[((m % 12) + 12) % 12];
  return withOctave ? `${name} ${Math.floor(m / 12) - 1}` : name;
}

/** Distance in cents to a target, when singing it in another octave counts as the same note. */
export function centsOff(midi: number, target: number): { cents: number; octaves: number } {
  const octaves = Math.round((midi - target) / 12);
  return { cents: (midi - target - 12 * octaves) * 100, octaves };
}

export function median(values: readonly number[]): number {
  if (values.length === 0) return NaN;
  const s = [...values].sort((a, b) => a - b);
  const h = s.length >> 1;
  return s.length % 2 ? s[h] : (s[h - 1] + s[h]) / 2;
}
export const mean = (v: readonly number[]) => (v.length ? v.reduce((a, b) => a + b, 0) / v.length : NaN);
export function std(v: readonly number[]): number {
  const m = mean(v);
  return v.length ? Math.sqrt(mean(v.map((x) => (x - m) ** 2))) : NaN;
}
/** Straight line fit: slope per step. */
export function slope(v: readonly number[]): number {
  const n = v.length;
  if (n < 2) return 0;
  const mx = (n - 1) / 2, my = mean(v);
  let a = 0, b = 0;
  for (let i = 0; i < n; i++) { a += (i - mx) * (v[i] - my); b += (i - mx) ** 2; }
  return a / b;
}
/** A score from a table of [value, score] points, straight lines between them. */
export function curve(x: number, points: readonly (readonly [number, number])[]): number {
  if (x <= points[0][0]) return points[0][1];
  for (let i = 1; i < points.length; i++) {
    const [x1, y1] = points[i], [x0, y0] = points[i - 1];
    if (x <= x1) return y0 + ((x - x0) / (x1 - x0)) * (y1 - y0);
  }
  return points[points.length - 1][1];
}
