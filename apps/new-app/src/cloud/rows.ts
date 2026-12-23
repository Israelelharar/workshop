/** Where syncAll meets the real database on the phone and the real one in Supabase. */
import type { SupabaseClient } from '@supabase/supabase-js';

import { db, inTransaction } from '@/data/db';
import { getValue, setValue } from '@/data/store';

import type { Local, Remote, Row, Table } from './sync.ts';

const COLUMNS: Record<Table, string[]> = {
  profiles: ['name', 'voice', 'range_low', 'range_high', 'goal_minutes', 'updated_at'],
  songs: ['title', 'artist', 'note', 'status', 'created_at', 'updated_at', 'deleted'],
  takes: ['exercise', 'song_id', 'created_at', 'updated_at', 'report', 'line', 'note', 'starred', 'deleted'],
};
const LOCAL: Record<Table, string> = { profiles: 'profile', songs: 'songs', takes: 'takes' };
const YES_NO = ['deleted', 'starred'];
/** The phone has one profile, with the number 1 as its id. */
const PROFILE = '1';

type Cell = string | number | null;

export const localRows: Local = {
  dirty: async (t, limit) => {
    const rows = await (await db()).getAllAsync<Record<string, Cell>>(`select id, ${COLUMNS[t].join(', ')} from ${LOCAL[t]} where dirty = 1 limit ?`, [limit]);
    return rows.map((r) => {
      const out: Record<string, unknown> = { ...r, id: String(r.id) };
      for (const k of YES_NO) if (k in out) out[k] = !!out[k];
      if (t === 'takes') out.report = JSON.parse(String(r.report));
      return out as Row;
    });
  },
  clean: async (t, rows) => {
    await inTransaction(async (d) => {
      for (const r of rows) await d.runAsync(`update ${LOCAL[t]} set dirty = 0 where id = ? and updated_at = ?`, [r.id, r.updated_at]);
    });
  },
  merge: async (t, rows) => {
    const cols = COLUMNS[t];
    let saved = 0;
    await inTransaction(async (d) => {
      for (const r of rows) {
        const id = t === 'profiles' ? PROFILE : r.id;
        const have = await d.getFirstAsync<{ updated_at: number }>(`select updated_at from ${LOCAL[t]} where id = ?`, [id]);
        if (have && Number(have.updated_at) >= Number(r.updated_at)) continue;
        const v = cols.map((c): Cell => (YES_NO.includes(c) ? (r[c] ? 1 : 0) : c === 'report' ? JSON.stringify(r[c]) : (r[c] as Cell)));
        if (have) await d.runAsync(`update ${LOCAL[t]} set ${cols.map((c) => `${c} = ?`).join(', ')}, dirty = 0 where id = ?`, [...v, id]);
        else await d.runAsync(`insert into ${LOCAL[t]} (id, ${cols.join(', ')}, dirty) values (?, ${cols.map(() => '?').join(', ')}, 0)`, [id, ...v]);
        saved++;
      }
    });
    return saved;
  },
  cursor: async (t) => (await getValue(`cursor:${t}`)) ?? '',
  setCursor: (t, at) => setValue(`cursor:${t}`, at),
};

export const remoteRows = (cloud: SupabaseClient): Remote => ({
  push: async (t, rows) => {
    // user_id is filled by the server from the signed-in user, never by the phone.
    const send = t === 'profiles' ? rows.map(({ id: _, ...r }) => r) : rows;
    const { error } = await cloud.from(t).upsert(send, { onConflict: t === 'profiles' ? 'user_id' : 'user_id,id' });
    if (error) throw error;
  },
  pull: async (t, after, limit) => {
    const { data, error } = await cloud.from(t).select([...(t === 'profiles' ? [] : ['id']), ...COLUMNS[t], 'synced_at'].join(', '))
      .gt('synced_at', after).order('synced_at').limit(limit);
    if (error) throw error;
    return (data as unknown as (Row & { synced_at: string })[]).map((r) => ({ ...r, id: t === 'profiles' ? PROFILE : r.id }));
  },
});
