/** Reads everything the lesson needs from the phone, and saves the level when it goes up. */
import type { Melody } from '@/voice/melody';
import { tuneRefs } from '@/voice/tunes';

import { lessonOf, START, type Lesson, type Reached } from './lesson';
import { changed } from './live';
import { dayKey } from './stats';
import { deleteValue, getProfile, getSongs, getTakes, getValue, setValue, type SongWithStats } from './store';
import type { Profile, Take } from './types';

export async function getReached(): Promise<Reached> {
  try { return { ...START, ...JSON.parse((await getValue('level')) ?? '{}') }; } catch { return START; }
}
/** `jump`: a test was passed, so the lesson of today moves to the new level at once. */
export async function reach(level: number, jump: boolean): Promise<void> {
  const old = await getReached(), day = dayKey(Date.now());
  if (level <= old.now) return;
  await setValue('level', JSON.stringify({ now: level, before: jump ? level : old.day === day ? old.before : old.now, day } satisfies Reached));
  changed();
}

// ---- the notes of songs that the singer brought
export async function getMelody(songId: string): Promise<Melody | null> {
  try { const v = await getValue(`melody:${songId}`); return v ? (JSON.parse(v) as Melody) : null; } catch { return null; }
}
export async function saveMelody(songId: string, m: Melody | null): Promise<void> {
  if (m?.length) await setValue(`melody:${songId}`, JSON.stringify(m)); else await deleteValue(`melody:${songId}`);
  changed();
}

export type Study = { lesson: Lesson; takes: Take[]; profile: Profile; songs: SongWithStats[]; mine: Set<string>; now: number };
export async function getStudy(): Promise<Study> {
  const [takes, profile, songs, reached] = await Promise.all([getTakes(), getProfile(), getSongs(), getReached()]), now = Date.now();
  const melodies = await Promise.all(songs.map((s) => getMelody(s.id))), mine = new Set(songs.filter((_, i) => melodies[i]).map((s) => s.id));
  const tunes = tuneRefs(songs.filter((s) => mine.has(s.id) && s.status === 'learning').map((s) => ({ id: s.id, title: s.title })));
  return { lesson: lessonOf(takes, profile, reached, tunes, now), takes, profile, songs, mine, now };
}
