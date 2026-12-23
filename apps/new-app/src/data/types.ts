import type { Report } from '../voice/analyze.ts';

export type Voice = 'low' | 'high';
export type Profile = { name: string; voice: Voice; rangeLow: number | null; rangeHigh: number | null; goalMinutes: number };
export type SongStatus = 'learning' | 'ready';
export type Song = { id: string; title: string; artist: string; note: string; status: SongStatus; createdAt: number; updatedAt: number };
/** One practice: an exercise, or free singing (exercise = null), maybe of a song. */
export type Take = {
  id: string;
  exercise: string | null;
  songId: string | null;
  createdAt: number;
  updatedAt: number;
  report: Report;
  note: string;
  starred: boolean;
  /** Only on the phone that recorded it. */
  audio: string | null;
};
export type TakeWithLine = Take & { line: string };

export const EMPTY_PROFILE: Profile = { name: '', voice: 'low', rangeLow: null, rangeHigh: null, goalMinutes: 10 };
