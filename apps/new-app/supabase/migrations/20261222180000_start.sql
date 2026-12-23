-- קול מפותח: the cloud copy of what is on the phone. Recordings (sound) are never uploaded.
-- Every row belongs to one user, and only that user can read or write it.

create table public.profiles (
  user_id uuid primary key default auth.uid() references auth.users (id) on delete cascade,
  name text not null default '' check (char_length(name) <= 60),
  voice text not null default 'low' check (voice in ('low', 'high')),
  range_low real check (range_low between 20 and 110),
  range_high real check (range_high between 20 and 110),
  goal_minutes integer not null default 10 check (goal_minutes between 1 and 240),
  updated_at bigint not null check (updated_at > 0),
  synced_at timestamptz not null default clock_timestamp()
);

create table public.songs (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  id uuid not null,
  title text not null check (char_length(title) between 1 and 80),
  artist text not null default '' check (char_length(artist) <= 80),
  note text not null default '' check (char_length(note) <= 2000),
  status text not null default 'learning' check (status in ('learning', 'ready')),
  created_at bigint not null,
  updated_at bigint not null,
  deleted boolean not null default false,
  synced_at timestamptz not null default clock_timestamp(),
  primary key (user_id, id)
);

create table public.takes (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  id uuid not null,
  exercise text check (exercise ~ '^[a-z]{1,20}$'),
  song_id uuid,
  created_at bigint not null,
  updated_at bigint not null,
  report jsonb not null check (pg_column_size(report) < 40000),
  line text not null default '' check (char_length(line) <= 80000),
  note text not null default '' check (char_length(note) <= 2000),
  starred boolean not null default false,
  deleted boolean not null default false,
  synced_at timestamptz not null default clock_timestamp(),
  primary key (user_id, id)
);

create index songs_sync on public.songs (user_id, synced_at);
create index takes_sync on public.takes (user_id, synced_at);

-- synced_at is always the server's clock, whatever the phone sends.
create function public.stamp() returns trigger language plpgsql set search_path = '' as $$
begin
  new.synced_at := clock_timestamp();
  return new;
end $$;
create trigger stamp before insert or update on public.profiles for each row execute function public.stamp();
create trigger stamp before insert or update on public.songs for each row execute function public.stamp();
create trigger stamp before insert or update on public.takes for each row execute function public.stamp();

alter table public.profiles enable row level security;
alter table public.songs enable row level security;
alter table public.takes enable row level security;

create policy "own profile" on public.profiles for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own songs" on public.songs for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);
create policy "own takes" on public.takes for all to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

revoke all on public.profiles, public.songs, public.takes from anon, authenticated, public;
grant select, insert, update on public.profiles, public.songs, public.takes to authenticated;

-- Deleting the account from inside the app: the user, and by cascade every row above.
create function public.delete_my_account() returns void language plpgsql security definer set search_path = '' as $$
begin
  if auth.uid() is null then raise exception 'not signed in'; end if;
  delete from auth.users where id = auth.uid();
end $$;
revoke all on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;
revoke all on function public.stamp() from public, anon, authenticated;
