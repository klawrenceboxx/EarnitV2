-- Cloud Sync: one row per synced record, owned by the signed-in user.
-- Contract and merge rules: docs/CLOUD_SYNC.md.

create table public.sync_records (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  collection text not null check (collection in ('rules')),
  record_id text not null check (char_length(record_id) between 1 and 128),
  platform text not null check (platform in ('android', 'ios', 'web')),
  payload jsonb not null default '{}'::jsonb check (pg_column_size(payload) <= 32768),
  -- Client clock of the last write, in epoch milliseconds. Last writer wins.
  updated_at_ms bigint not null check (updated_at_ms > 0),
  deleted boolean not null default false,
  device_id text not null check (char_length(device_id) between 1 and 64),
  server_updated_at timestamptz not null default now(),
  primary key (user_id, collection, record_id)
);

alter table public.sync_records enable row level security;

revoke all on public.sync_records from anon;
grant select, insert, update on public.sync_records to authenticated;

-- A user can only ever see or write their own rows. Rows are never hard-deleted by clients:
-- deletion is a tombstone (deleted = true) so other devices learn about it.
create policy "sync_records_select_own" on public.sync_records
  for select to authenticated using ((select auth.uid()) = user_id);

create policy "sync_records_insert_own" on public.sync_records
  for insert to authenticated with check ((select auth.uid()) = user_id);

create policy "sync_records_update_own" on public.sync_records
  for update to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

-- Last-writer-wins is enforced here as well as in the client, so a device with a stale copy
-- can never overwrite a newer write that landed between its fetch and its push.
create or replace function public.sync_records_keep_newest()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.updated_at_ms < old.updated_at_ms then
    return null; -- skip the stale update, keep the stored row
  end if;
  new.user_id := old.user_id;
  new.server_updated_at := now();
  return new;
end;
$$;

create trigger sync_records_keep_newest
  before update on public.sync_records
  for each row execute function public.sync_records_keep_newest();

-- Abuse guard: a single account cannot grow without bound.
create or replace function public.sync_records_enforce_quota()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  -- Upserts of an existing record also pass through BEFORE INSERT; only count new records.
  if not exists (
    select 1 from public.sync_records
    where user_id = new.user_id and collection = new.collection and record_id = new.record_id
  ) and (select count(*) from public.sync_records where user_id = new.user_id) >= 500 then
    raise exception 'sync record limit reached' using errcode = 'check_violation';
  end if;
  return new;
end;
$$;

create trigger sync_records_enforce_quota
  before insert on public.sync_records
  for each row execute function public.sync_records_enforce_quota();

-- Shared reward ledger: one row per (user, Rule, day, device). Each device only ever writes its
-- own row, so rows never conflict. A device's balance is its own row plus everyone else's for
-- the same Rule and day. Contract: docs/CLOUD_SYNC.md.
create table public.reward_ledger (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  rule_id text not null check (char_length(rule_id) between 1 and 128),
  day text not null check (day ~ '^[0-9]{8}$'),
  device_id text not null check (char_length(device_id) between 1 and 64),
  platform text not null check (platform in ('android', 'ios', 'web')),
  issued_seconds bigint not null default 0 check (issued_seconds >= 0),
  consumed_seconds bigint not null default 0 check (consumed_seconds >= 0),
  progress jsonb not null default '{}'::jsonb check (pg_column_size(progress) <= 8192),
  updated_at_ms bigint not null check (updated_at_ms > 0),
  server_updated_at timestamptz not null default now(),
  primary key (user_id, rule_id, day, device_id)
);

alter table public.reward_ledger enable row level security;

revoke all on public.reward_ledger from anon;
grant select, insert, update, delete on public.reward_ledger to authenticated;

create policy "reward_ledger_select_own" on public.reward_ledger
  for select to authenticated using ((select auth.uid()) = user_id);

create policy "reward_ledger_insert_own" on public.reward_ledger
  for insert to authenticated with check ((select auth.uid()) = user_id);

create policy "reward_ledger_update_own" on public.reward_ledger
  for update to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

create policy "reward_ledger_delete_own" on public.reward_ledger
  for delete to authenticated using ((select auth.uid()) = user_id);

create index reward_ledger_user_day on public.reward_ledger (user_id, day);

create or replace function public.reward_ledger_keep_newest()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.updated_at_ms < old.updated_at_ms then
    return null;
  end if;
  new.user_id := old.user_id;
  new.server_updated_at := now();
  return new;
end;
$$;

create trigger reward_ledger_keep_newest
  before update on public.reward_ledger
  for each row execute function public.reward_ledger_keep_newest();

-- Abuse guard. Clients prune their own rows older than a week, so real use stays far below this.
create or replace function public.reward_ledger_enforce_quota()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if not exists (
    select 1 from public.reward_ledger
    where user_id = new.user_id and rule_id = new.rule_id and day = new.day and device_id = new.device_id
  ) and (select count(*) from public.reward_ledger where user_id = new.user_id) >= 5000 then
    raise exception 'ledger row limit reached' using errcode = 'check_violation';
  end if;
  return new;
end;
$$;

create trigger reward_ledger_enforce_quota
  before insert on public.reward_ledger
  for each row execute function public.reward_ledger_enforce_quota();
