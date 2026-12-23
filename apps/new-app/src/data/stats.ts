/** Numbers for the home and progress screens. Days are the phone's local days. Pure. */
import type { Take } from './types.ts';

export type DayStat = { day: string; label: string; minutes: number; score: number | null };
const pad = (n: number) => String(n).padStart(2, '0');
export const dayKey = (t: number) => { const d = new Date(t); return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`; };
const shift = (t: number, days: number) => { const d = new Date(t); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() + days); return d.getTime(); };
const LETTERS = ['א', 'ב', 'ג', 'ד', 'ה', 'ו', 'ש'];

export const minutesOf = (takes: readonly Take[]) => takes.reduce((s, t) => s + t.report.seconds, 0) / 60;

export function lastDays(takes: readonly Take[], now: number, count: number): DayStat[] {
  const by = new Map<string, Take[]>();
  for (const t of takes) by.set(dayKey(t.createdAt), [...(by.get(dayKey(t.createdAt)) ?? []), t]);
  return Array.from({ length: count }, (_, i) => {
    const at = shift(now, i - count + 1), key = dayKey(at), list = by.get(key) ?? [];
    const scores = list.map((t) => t.report.scores.total).filter((x): x is number => x !== null);
    const d = new Date(at);
    return { day: key, label: count <= 7 ? LETTERS[d.getDay()] : `${d.getDate()}.${d.getMonth() + 1}`, minutes: minutesOf(list),
      score: scores.length ? Math.round(scores.reduce((a, b) => a + b, 0) / scores.length) : null };
  });
}

/** Days in a row with practice. A day that has not ended yet does not break it. */
export function streak(takes: readonly Take[], now: number): number {
  const days = new Set(takes.map((t) => dayKey(t.createdAt)));
  let n = 0, at = days.has(dayKey(now)) ? 0 : -1;
  while (days.has(dayKey(shift(now, at)))) { n++; at--; }
  return n;
}

/** Change between the last results and the ones before them. null = too few to say. */
export function trend(values: readonly number[]): number | null {
  if (values.length < 6) return null;
  const k = Math.min(5, Math.floor(values.length / 2));
  const avg = (v: readonly number[]) => v.reduce((a, b) => a + b, 0) / v.length;
  return Math.round(avg(values.slice(-k)) - avg(values.slice(-2 * k, -k)));
}

export function whenText(t: number, now = Date.now()): string {
  const d = new Date(t), hour = `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  if (dayKey(t) === dayKey(now)) return `היום, ${hour}`;
  if (dayKey(t) === dayKey(shift(now, -1))) return `אתמול, ${hour}`;
  return `${d.getDate()}.${d.getMonth() + 1}.${d.getFullYear()}, ${hour}`;
}
export function lengthText(seconds: number): string {
  const s = Math.round(seconds);
  return s < 60 ? `${s} שניות` : `${Math.floor(s / 60)}:${pad(s % 60)} דקות`;
}
