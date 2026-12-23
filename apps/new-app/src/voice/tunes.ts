/** Songs to train on, from the library (songs.ts) and from the singer's own recordings, in one shape. Pure. */
import type { ExerciseRound } from './exercises.ts';
import { fitTo, roundOf, secondsOf, type Melody, type Way } from './melody.ts';
import { SONGS, type Song } from './songs.ts';

export type Tune = { id: string; title: string; by: string; how: string; level: number; melody: Melody };

/** From half tones above the key note and quarter notes, to midi and seconds. */
const toMelody = (s: Song): Melody => s.phrases.map((p) => p.notes.map(([up, quarters]) => ({ midi: up === null ? null : s.key + up, dur: Math.round((quarters * 60_000) / s.beat) / 1000 })));
export const TUNES: Tune[] = SONGS.map((s) => ({ id: s.id, title: s.title, by: s.by, how: s.how, level: s.level, melody: toMelody(s) })).sort((a, b) => a.level - b.level);
export const tuneById = (id: string) => TUNES.find((t) => t.id === id);

/** "tune:ode:3" = the fourth phrase, "tune:ode:all" = the whole song. Songs of the singer: "tune:my-<id of the song>:all". */
export function partOf(code: string): { id: string; part: number | 'all' } | null {
  const [kind, id, part] = code.split(':');
  return kind === 'tune' && id ? { id, part: part === undefined || part === 'all' ? 'all' : Number(part) } : null;
}
export const mySong = (id: string) => (id.startsWith('my-') ? id.slice(3) : null);
export const tuneRefs = (mine: readonly { id: string; title: string }[]): { id: string; title: string; level: number; mine?: boolean }[] => [...TUNES.map((t) => ({ id: t.id, title: t.title, level: t.level })), ...mine.map((s) => ({ id: `my-${s.id}`, title: s.title, level: 1, mine: true }))];

export type Settings = { move: number; speed: number };
export const SPEEDS = [{ id: 0.7, label: 'לאט' }, { id: 0.85, label: 'בינוני' }, { id: 1, label: 'רגיל' }] as const;
/** A song from the library moves to the middle of the voice. A song that the singer sang is already there. */
export function firstSettings(m: Melody, own: boolean, voice: { low: number; high: number }): Settings {
  return { move: own ? 0 : fitTo(m, voice).move, speed: own ? 1 : 0.85 };
}

/** One phrase, three times. The whole song: phrase after phrase. `alone`: only the first note is given, and then all of it without a stop. */
export function tuneRounds(m: Melody, part: number | 'all', set: Settings, alone: boolean): ExerciseRound[] {
  const way: Way = { ...set, help: 'all' };
  if (part !== 'all') { const p = m[part]; return p ? [0, 1, 2].map((i) => roundOf(p, way, i ? 'עוד פעם' : 'לשיר את המשפט')) : []; }
  if (!alone) return m.map((p, i) => roundOf(p, way, `משפט ${i + 1}`));
  const whole = m.flatMap((p, i) => (i + 1 < m.length ? [...p, { midi: null, dur: 0.5 }] : p));
  const r = roundOf(whole, { ...way, help: 'first' }, 'לשיר את כל השיר');
  return [{ ...r, sing: secondsOf(whole) / set.speed * 1.5 + 6, open: true, hide: true }];
}
