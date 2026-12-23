import * as Crypto from 'expo-crypto';

import { removeAudio } from '@/audio/files';
import type { Report } from '@/voice/analyze';

import { db, inTransaction } from './db';
import { changed } from './live';
import { EMPTY_PROFILE, type Profile, type Song, type SongStatus, type Take, type TakeWithLine, type Voice } from './types';

// ---------------------------------------------------------------- profile
type ProfileRow = { name: string; voice: Voice; range_low: number | null; range_high: number | null; goal_minutes: number };
export async function getProfile(): Promise<Profile> {
  const r = await (await db()).getFirstAsync<ProfileRow>('select * from profile where id = 1');
  return r ? { name: r.name, voice: r.voice, rangeLow: r.range_low, rangeHigh: r.range_high, goalMinutes: r.goal_minutes } : EMPTY_PROFILE;
}
export async function saveProfile(patch: Partial<Profile>) {
  const p = { ...(await getProfile()), ...patch };
  await (await db()).runAsync('update profile set name=?, voice=?, range_low=?, range_high=?, goal_minutes=?, updated_at=?, dirty=1 where id=1',
    [p.name.trim().slice(0, 60), p.voice, p.rangeLow, p.rangeHigh, p.goalMinutes, Date.now()]);
  changed();
}

// ---------------------------------------------------------------- songs
type SongRow = { id: string; title: string; artist: string; note: string; status: SongStatus; created_at: number; updated_at: number };
const song = (r: SongRow): Song => ({ id: r.id, title: r.title, artist: r.artist, note: r.note, status: r.status, createdAt: r.created_at, updatedAt: r.updated_at });
export type SongWithStats = Song & { takes: number; best: number | null; lastAt: number | null };

export async function getSongs(): Promise<SongWithStats[]> {
  const rows = await (await db()).getAllAsync<SongRow & { takes: number; best: number | null; last_at: number | null }>(
    `select s.*, count(t.id) takes, max(json_extract(t.report, '$.scores.total')) best, max(t.created_at) last_at
     from songs s left join takes t on t.song_id = s.id and t.deleted = 0
     where s.deleted = 0 group by s.id order by coalesce(max(t.created_at), s.created_at) desc`);
  return rows.map((r) => ({ ...song(r), takes: r.takes, best: r.best, lastAt: r.last_at }));
}
export async function getSong(id: string): Promise<Song | null> {
  const r = await (await db()).getFirstAsync<SongRow>('select * from songs where id = ? and deleted = 0', [id]);
  return r ? song(r) : null;
}
export type SongInput = { title: string; artist: string; note: string; status: SongStatus };
export function checkSong(s: SongInput): string | null {
  if (!s.title.trim()) return 'צריך לכתוב שם לשיר.';
  if (s.title.trim().length > 80) return 'השם ארוך מדי. עד 80 אותיות.';
  return null;
}
export async function saveSong(input: SongInput, id?: string): Promise<string> {
  const wrong = checkSong(input);
  if (wrong) throw new Error(wrong);
  const now = Date.now(), key = id ?? Crypto.randomUUID();
  const v = [input.title.trim(), input.artist.trim().slice(0, 80), input.note.trim().slice(0, 2000), input.status];
  const d = await db();
  if (id) await d.runAsync('update songs set title=?, artist=?, note=?, status=?, updated_at=?, dirty=1 where id=?', [...v, now, id]);
  else await d.runAsync('insert into songs (title, artist, note, status, id, created_at, updated_at) values (?,?,?,?,?,?,?)', [...v, key, now, now]);
  changed();
  return key;
}
/** The recordings of the song stay, as free singing. */
export async function deleteSong(id: string) {
  const now = Date.now();
  await inTransaction(async (d) => {
    await d.runAsync('update takes set song_id=null, updated_at=?, dirty=1 where song_id=?', [now, id]);
    await d.runAsync('update songs set deleted=1, updated_at=?, dirty=1 where id=?', [now, id]);
  });
  changed();
}

// ---------------------------------------------------------------- takes
type TakeRow = { id: string; exercise: string | null; song_id: string | null; created_at: number; updated_at: number; report: string; line: string; note: string; starred: number; audio: string | null };
const take = (r: TakeRow): Take => ({
  id: r.id, exercise: r.exercise, songId: r.song_id, createdAt: r.created_at, updatedAt: r.updated_at,
  report: JSON.parse(r.report) as Report, note: r.note, starred: !!r.starred, audio: r.audio,
});
const COLUMNS = 'id, exercise, song_id, created_at, updated_at, report, note, starred, audio';

export async function getTakes(where: { songId?: string; since?: number; limit?: number } = {}): Promise<Take[]> {
  const rows = await (await db()).getAllAsync<TakeRow>(
    `select ${COLUMNS} from takes where deleted = 0 and (? is null or song_id = ?) and created_at >= ? order by created_at desc limit ?`,
    [where.songId ?? null, where.songId ?? null, where.since ?? 0, where.limit ?? 2000]);
  return rows.map(take);
}
export async function getTake(id: string): Promise<TakeWithLine | null> {
  const r = await (await db()).getFirstAsync<TakeRow>('select * from takes where id = ? and deleted = 0', [id]);
  return r ? { ...take(r), line: r.line } : null;
}
export const newId = () => Crypto.randomUUID();
export async function addTake(t: { id: string; exercise: string | null; songId: string | null; report: Report; line: string; audio: string | null }) {
  const now = Date.now();
  await (await db()).runAsync('insert into takes (id, exercise, song_id, created_at, updated_at, report, line, audio) values (?,?,?,?,?,?,?,?)',
    [t.id, t.exercise, t.songId, now, now, JSON.stringify(t.report), t.line, t.audio]);
  changed();
}
export async function updateTake(id: string, patch: { note?: string; starred?: boolean; songId?: string | null }) {
  const old = await getTake(id);
  if (!old) return;
  await (await db()).runAsync('update takes set note=?, starred=?, song_id=?, updated_at=?, dirty=1 where id=?',
    [(patch.note ?? old.note).slice(0, 2000), (patch.starred ?? old.starred) ? 1 : 0, patch.songId === undefined ? old.songId : patch.songId, Date.now(), id]);
  changed();
}
export async function deleteTake(id: string) {
  const old = await getTake(id);
  await (await db()).runAsync(`update takes set deleted=1, audio=null, line='', updated_at=?, dirty=1 where id=?`, [Date.now(), id]);
  if (old?.audio) await removeAudio(old.audio).catch(() => {});
  changed();
}

// ---------------------------------------------------------------- small settings
export async function getValue(key: string): Promise<string | null> {
  return (await (await db()).getFirstAsync<{ value: string }>('select value from kv where key = ?', [key]))?.value ?? null;
}
export async function setValue(key: string, value: string) {
  await (await db()).runAsync('insert into kv (key, value) values (?, ?) on conflict (key) do update set value = excluded.value', [key, value]);
}
export async function deleteValue(key: string) {
  await (await db()).runAsync('delete from kv where key = ?', [key]);
}
export async function hasOwnData(): Promise<boolean> {
  const r = await (await db()).getFirstAsync<{ n: number }>('select (select count(*) from takes) + (select count(*) from songs) n');
  return (r?.n ?? 0) > 0;
}

/** Erases everything on this phone, recordings too. */
export async function wipe() {
  const d = await db();
  const audio = await d.getAllAsync<{ audio: string }>('select audio from takes where audio is not null');
  await d.execAsync(`delete from takes; delete from songs; delete from kv where key like 'cursor:%' or key like 'melody:%' or key = 'level';
    update profile set name='', voice='low', range_low=null, range_high=null, goal_minutes=10, updated_at=0, dirty=0;`);
  for (const a of audio) await removeAudio(a.audio).catch(() => {});
  changed();
}
