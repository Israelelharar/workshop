/**
 * Phone <-> cloud. The phone always works alone; this only copies.
 * Up: rows marked dirty. Down: rows the server stamped since last time. The newest edit of a row wins.
 * Works on two small interfaces, so it is tested without a phone and without a server.
 */
export type Row = { id: string; updated_at: number } & Record<string, unknown>;
export type Table = 'profiles' | 'songs' | 'takes';
export const TABLES: Table[] = ['profiles', 'songs', 'takes'];

export type Local = {
  dirty: (t: Table, limit: number) => Promise<Row[]>;
  /** Uploaded. Only if it was not edited again meanwhile. */
  clean: (t: Table, rows: Row[]) => Promise<void>;
  /** Save rows from the cloud, unless the phone has a newer edit. Returns how many were saved. */
  merge: (t: Table, rows: Row[]) => Promise<number>;
  cursor: (t: Table) => Promise<string>;
  setCursor: (t: Table, at: string) => Promise<void>;
};
export type Remote = {
  push: (t: Table, rows: Row[]) => Promise<void>;
  pull: (t: Table, after: string, limit: number) => Promise<(Row & { synced_at: string })[]>;
};

const PUSH = 40, PULL = 200;
/** Two phones may write in the same moment, so the last minute is read again. */
const OVERLAP = 60_000;

export async function syncAll(local: Local, remote: Remote): Promise<{ up: number; down: number }> {
  let up = 0, down = 0;
  for (const t of TABLES) {
    for (;;) {
      const rows = await local.dirty(t, PUSH);
      if (!rows.length) break;
      await remote.push(t, rows);
      await local.clean(t, rows);
      up += rows.length;
      if (rows.length < PUSH) break;
    }
    const start = await local.cursor(t);
    let after = start ? new Date(Date.parse(start) - OVERLAP).toISOString() : '1970-01-01T00:00:00Z';
    for (;;) {
      const rows = await remote.pull(t, after, PULL);
      if (rows.length) {
        down += await local.merge(t, rows);
        after = rows[rows.length - 1].synced_at;
        await local.setCursor(t, after);
      }
      if (rows.length < PULL) break;
    }
  }
  return { up, down };
}
