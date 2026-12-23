/** Today's lesson: which steps, which of them were done, and what comes next. Pure. */
import type { Report } from '../voice/analyze.ts';
import { climb, planOf, songCheck, levelOf, taskOf, type Climb, type Mark, type Step, type Try } from '../voice/programme.ts';
import { dayKey } from './stats.ts';
import type { Take } from './types.ts';

/** The level as it is saved. `before` = the level when this day began, so that the lesson of the day does not change in the middle. */
export type Reached = { now: number; before: number; day: string };
export const START: Reached = { now: 1, before: 1, day: '' };
export type TuneRef = { id: string; title: string; level: number; mine?: boolean };
export type Lesson = { steps: (Step & { done: boolean })[]; done: number; next: Step | null; climb: Climb };

/** "tune:ode:3" is a part of the song "tune:ode". */
export const stepId = (exercise: string) => (exercise.startsWith('tune:') ? exercise.split(':').slice(0, 2).join(':') : exercise);
export const triesOf = (takes: readonly Take[]): Try[] => takes.flatMap((t) => (t.exercise && t.report.mark ? [{ ...t.report.mark, id: stepId(t.exercise), at: t.createdAt, day: dayKey(t.createdAt) }] : []));
export const levelsWithSongs = (tunes: readonly TuneRef[]) => new Set(tunes.filter((t) => !t.mine).map((t) => t.level));

/** `takes`: newest first. */
export function lessonOf(takes: readonly Take[], who: { rangeLow: number | null; goalMinutes: number }, reached: Reached, tunes: readonly TuneRef[], now: number): Lesson {
  const day = dayKey(now), today = takes.filter((t) => dayKey(t.createdAt) === day), past = takes.filter((t) => dayKey(t.createdAt) !== day);
  const songs = levelsWithSongs(tunes), number = Math.floor(new Date(now).setHours(12) / 86_400_000);
  const morning = climb(triesOf(past), songs, reached.day === day ? reached.before : reached.now);
  // The first day keeps its plan also after the range was measured in it.
  const measured = who.rangeLow !== null && !(!past.length && today.some((t) => t.exercise === 'range'));
  const plan = planOf(morning, number, who.goalMinutes, measured, tuneFor(tunes, morning.level, triesOf(past), number));
  const did = new Set(today.flatMap((t) => (t.exercise ? [stepId(t.exercise)] : [])));
  const steps = plan.map((s) => ({ ...s, done: did.has(s.id) }));
  return { steps, done: steps.filter((s) => s.done).length, next: steps.find((s) => !s.done) ?? null, climb: climb(triesOf(takes), songs, reached.now) };
}

/** Every second day a song that the singer brought. Otherwise the song of the level, or an older one that did not go well yet. */
export function tuneFor(tunes: readonly TuneRef[], level: number, tries: readonly Try[], day: number): TuneRef | null {
  const mine = tunes.filter((t) => t.mine), good = new Set(tries.filter((t) => t.ok).map((t) => t.id));
  if (mine.length && day % 2) return mine[Math.floor(day / 2) % mine.length];
  const fit = tunes.filter((t) => !t.mine && t.level <= level).sort((a, b) => b.level - a.level);
  return fit.find((t) => !good.has(`tune:${t.id}`)) ?? (fit.length ? fit[day % fit.length] : mine[0] ?? null);
}

/** What is written into the report when it is saved. A recording that could not be judged counts neither way. */
export function markOf(level: number, id: string, r: Report, exam?: string): Mark | undefined {
  const v = id.startsWith('tune:') ? songCheck(r, levelOf(level).song) : taskOf(level, id)?.check(r);
  if (!v) return undefined;
  const doubt = r.warnings.includes('silent') || (!v.ok && r.warnings.length > 0);
  return { level, ok: doubt ? null : v.ok, ...(exam ? { exam } : {}) };
}
