/**
 * Everything is saved on the phone first (SQLite). The cloud copy is optional, see src/cloud/.
 * `dirty` = changed since the last upload. `deleted` rows stay until the cloud knows about them.
 */
import * as SQLite from 'expo-sqlite';

let opening: Promise<SQLite.SQLiteDatabase> | null = null;

const STEPS = [
  `create table profile (id integer primary key check (id = 1), name text not null default '', voice text not null default 'low',
     range_low real, range_high real, goal_minutes integer not null default 10, updated_at integer not null default 0, dirty integer not null default 0);
   insert into profile (id) values (1);
   create table songs (id text primary key, title text not null, artist text not null default '', note text not null default '',
     status text not null default 'learning', created_at integer not null, updated_at integer not null, deleted integer not null default 0, dirty integer not null default 1);
   create table takes (id text primary key, exercise text, song_id text, created_at integer not null, updated_at integer not null,
     report text not null, line text not null default '', note text not null default '', starred integer not null default 0, audio text,
     deleted integer not null default 0, dirty integer not null default 1);
   create index takes_time on takes (created_at desc);
   create index takes_song on takes (song_id, created_at desc);
   create table kv (key text primary key, value text not null);`,
];

export function db(): Promise<SQLite.SQLiteDatabase> {
  opening ??= open().catch((e) => { opening = null; throw e; });
  return opening;
}

async function open() {
  const d = await SQLite.openDatabaseAsync('kol.db');
  await d.execAsync('pragma journal_mode = WAL;');
  const at = (await d.getFirstAsync<{ user_version: number }>('pragma user_version'))?.user_version ?? 0;
  for (let i = at; i < STEPS.length; i++) {
    await d.withTransactionAsync(async () => {
      await d.execAsync(STEPS[i]);
      await d.execAsync(`pragma user_version = ${i + 1}`);
    });
  }
  return d;
}

let line: Promise<unknown> = Promise.resolve();
/** One transaction at a time: SQLite refuses to open one inside another. */
export function inTransaction(run: (d: SQLite.SQLiteDatabase) => Promise<void>): Promise<void> {
  const mine = line.then(async () => { const d = await db(); await d.withTransactionAsync(() => run(d)); });
  line = mine.catch(() => {});
  return mine;
}
