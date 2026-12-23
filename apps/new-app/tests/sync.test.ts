import assert from 'node:assert/strict';
import test from 'node:test';

import { syncAll, type Local, type Remote, type Row, type Table } from '../src/cloud/sync.ts';

let clock = Date.parse('2026-01-01');
function cloud() {
  const rows = new Map<string, Row & { synced_at: string }>();
  const remote: Remote = {
    push: async (t, list) => { for (const r of list) rows.set(`${t}/${r.id}`, { ...r, synced_at: new Date((clock += 7)).toISOString() }); },
    pull: async (t, after, limit) => [...rows].filter(([k, r]) => k.startsWith(`${t}/`) && r.synced_at > after).map(([, r]) => r)
      .sort((a, b) => (a.synced_at < b.synced_at ? -1 : 1)).slice(0, limit),
  };
  return { remote, rows };
}
function phone() {
  const data = new Map<string, Row & { dirty: boolean }>(), cur: Record<string, string> = {};
  const local: Local = {
    dirty: async (t, n) => [...data].filter(([k, r]) => k.startsWith(`${t}/`) && r.dirty).slice(0, n).map(([, { dirty: _, ...r }]) => r as Row),
    clean: async (t, list) => { for (const r of list) { const x = data.get(`${t}/${r.id}`)!; if (x.updated_at === r.updated_at) x.dirty = false; } },
    merge: async (t, list) => { let n = 0; for (const r of list) { const x = data.get(`${t}/${r.id}`); if (!x || r.updated_at > x.updated_at) { data.set(`${t}/${r.id}`, { ...r, dirty: false }); n++; } } return n; },
    cursor: async (t) => cur[t] ?? '', setCursor: async (t, at) => { cur[t] = at; },
  };
  const edit = (t: Table, id: string, at: number, title: string) => data.set(`${t}/${id}`, { id, updated_at: at, title, dirty: true });
  return { local, data, edit };
}

test('two phones end up the same, and the newest edit wins', async () => {
  const c = cloud(), a = phone(), b = phone();
  for (let i = 0; i < 530; i++) a.edit('takes', `t${i}`, 10, `take ${i}`);
  a.edit('songs', 's', 10, 'old');
  assert.equal((await syncAll(a.local, c.remote)).up, 531);
  assert.equal((await syncAll(b.local, c.remote)).down, 531);
  a.edit('songs', 's', 20, 'from a');
  b.edit('songs', 's', 30, 'from b');
  await syncAll(a.local, c.remote);
  await syncAll(b.local, c.remote);
  await syncAll(a.local, c.remote);
  assert.equal(a.data.get('songs/s')!.title, 'from b');
  assert.equal(b.data.get('songs/s')!.title, 'from b');
  assert.deepEqual(await syncAll(a.local, c.remote), { up: 0, down: 0 });
});

test('a failed upload stays waiting, and an edit during the upload is not lost', async () => {
  const c = cloud(), a = phone();
  a.edit('songs', 's', 10, 'one');
  await assert.rejects(syncAll(a.local, { ...c.remote, push: async () => { throw new Error('offline'); } }));
  assert.ok(a.data.get('songs/s')!.dirty);
  let once = true;
  await syncAll(a.local, { ...c.remote, push: async (t, r) => { await c.remote.push(t, r); if (once) { once = false; a.edit('songs', 's', 11, 'two'); } } });
  await syncAll(a.local, c.remote);
  assert.equal(c.rows.get('songs/s')!.title, 'two');
});
