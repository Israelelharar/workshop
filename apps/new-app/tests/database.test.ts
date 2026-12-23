/** Runs the real migration in a small Postgres, and tries to break in as another user. */
import { PGlite } from '@electric-sql/pglite';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import test from 'node:test';

const A = '00000000-0000-4000-8000-00000000000a', B = '00000000-0000-4000-8000-00000000000b', ID = '11111111-1111-4111-8111-111111111111';
const dir = new URL('../supabase/migrations/', import.meta.url);

test('each user reaches only their own rows', async () => {
  const pg = new PGlite();
  // What Supabase has before our migration.
  await pg.exec(`create role anon; create role authenticated; create schema auth; grant usage on schema auth to anon, authenticated;
    create table auth.users (id uuid primary key);
    create function auth.uid() returns uuid language sql stable as $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
    alter default privileges in schema public grant all on tables to anon, authenticated;
    grant usage on schema public to anon, authenticated;
    insert into auth.users values ('${A}'), ('${B}');`);
  for (const f of readdirSync(dir).sort()) await pg.exec(readFileSync(new URL(f, dir), 'utf8'));
  const as = async (role: string, id: string, sql: string) => {
    await pg.exec(`set role ${role}; select set_config('request.jwt.claim.sub', '${id}', false);`);
    try { return await pg.query<Record<string, unknown>>(sql); } finally { await pg.exec('reset role'); }
  };
  const add = `insert into songs (id, title, created_at, updated_at) values ('${ID}', 'שיר', 1, 1)`;

  await as('authenticated', A, add);
  await as('authenticated', A, `insert into takes (id, exercise, report, created_at, updated_at) values ('${ID}', 'match', '{}', 1, 1)`);
  await as('authenticated', A, `insert into profiles (name, updated_at) values ('א', 1)`);
  for (const t of ['songs', 'takes', 'profiles']) {
    assert.equal((await as('authenticated', A, `select * from ${t}`)).rows.length, 1);
    assert.equal((await as('authenticated', B, `select * from ${t}`)).rows.length, 0, t);
    assert.equal((await as('authenticated', B, `update ${t} set updated_at = 5`)).affectedRows, 0, t);
    await assert.rejects(as('anon', '', `select * from ${t}`), /permission denied/);
    await assert.rejects(as('authenticated', A, `delete from ${t}`), /permission denied/);
  }
  await assert.rejects(as('authenticated', B, `insert into songs (user_id, id, title, created_at, updated_at) values ('${A}', gen_random_uuid(), 'x', 1, 1)`), /row-level security/);
  await assert.rejects(as('authenticated', A, `update songs set user_id = '${B}'`), /row-level security/);
  // The same id for two users is two different rows.
  await as('authenticated', B, add);

  await as('authenticated', A, `update songs set synced_at = '2000-01-01'`);
  assert.ok(new Date(String((await as('authenticated', A, 'select synced_at from songs')).rows[0].synced_at)).getFullYear() > 2020);

  await assert.rejects(as('anon', '', 'select delete_my_account()'), /permission denied/);
  await as('authenticated', A, 'select delete_my_account()');
  assert.equal((await pg.query('select * from takes')).rows.length, 0);
  assert.equal((await pg.query('select * from songs')).rows.length, 1);
  await pg.close();
});
