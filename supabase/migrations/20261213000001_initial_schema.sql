-- WhisperFlow AI — Initial Database Schema, RLS Policies, Triggers, and RPC Functions
-- Migration: 20261213000001_initial_schema.sql

-- ============================================================================
-- 1. TABLES
-- ============================================================================

-- User preferences & profile (1:1 with auth.users)
create table if not exists public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  display_name text,
  speech_language text not null default 'en-IN',
  target_language text not null default 'en',
  cloud_sync_enabled boolean not null default false,
  created_at timestamptz not null default now()
);

-- Assistant chat conversations
create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  title text not null default 'New chat',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Chat messages belonging to a conversation
create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  role text not null check (role in ('user', 'assistant', 'system')),
  content text not null,
  created_at timestamptz not null default now()
);

-- Daily per-user AI usage metering (written exclusively by backend service_role)
create table if not exists public.usage_daily (
  user_id uuid not null references auth.users (id) on delete cascade,
  day date not null default current_date,
  requests integer not null default 0 check (requests >= 0),
  tokens_in integer not null default 0 check (tokens_in >= 0),
  tokens_out integer not null default 0 check (tokens_out >= 0),
  primary key (user_id, day)
);

-- Opt-in cloud-synced dictation history (only populated when cloud_sync_enabled = true)
create table if not exists public.dictations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users (id) on delete cascade,
  original_text text not null,
  final_text text not null,
  speech_language text not null,
  translated_to text,
  created_at timestamptz not null default now()
);

-- Public website contact/support submissions (written only by backend service_role)
create table if not exists public.support_messages (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  email text not null,
  subject text not null,
  message text not null,
  created_at timestamptz not null default now()
);

-- ============================================================================
-- 2. INDEXES
-- ============================================================================

create index if not exists conversations_user_id_updated_at_idx
  on public.conversations (user_id, updated_at desc);

create index if not exists messages_conversation_id_created_at_idx
  on public.messages (conversation_id, created_at asc);

-- Foreign key & RLS lookup index on messages.user_id for fast deletes/cascades
create index if not exists messages_user_id_idx
  on public.messages (user_id);

create index if not exists dictations_user_id_created_at_idx
  on public.dictations (user_id, created_at desc);

-- ============================================================================
-- 3. ROW LEVEL SECURITY (RLS) & LEAST-PRIVILEGE GRANTS
-- ============================================================================

alter table public.profiles enable row level security;
alter table public.conversations enable row level security;
alter table public.messages enable row level security;
alter table public.usage_daily enable row level security;
alter table public.dictations enable row level security;
alter table public.support_messages enable row level security;

-- Explicit table grants (supports auto_expose_new_tables = false)
grant usage on schema public to anon, authenticated, service_role;

revoke all on public.profiles from public, anon;
grant select, insert, update, delete on public.profiles to authenticated;
grant all on public.profiles to service_role;

revoke all on public.conversations from public, anon;
grant select, insert, update, delete on public.conversations to authenticated;
grant all on public.conversations to service_role;

revoke all on public.messages from public, anon;
grant select, insert, update, delete on public.messages to authenticated;
grant all on public.messages to service_role;

revoke all on public.usage_daily from public, anon, authenticated;
grant select on public.usage_daily to authenticated;
grant all on public.usage_daily to service_role;

revoke all on public.dictations from public, anon;
grant select, insert, update, delete on public.dictations to authenticated;
grant all on public.dictations to service_role;

revoke all on public.support_messages from public, anon, authenticated;
grant all on public.support_messages to service_role;

-- 3a. profiles policies
create policy "profiles_select_own"
  on public.profiles
  for select
  to authenticated
  using (id = (select auth.uid()));

create policy "profiles_insert_own"
  on public.profiles
  for insert
  to authenticated
  with check (id = (select auth.uid()));

create policy "profiles_update_own"
  on public.profiles
  for update
  to authenticated
  using (id = (select auth.uid()))
  with check (id = (select auth.uid()));

create policy "profiles_delete_own"
  on public.profiles
  for delete
  to authenticated
  using (id = (select auth.uid()));

-- 3b. conversations policies
create policy "conversations_select_own"
  on public.conversations
  for select
  to authenticated
  using (user_id = (select auth.uid()));

create policy "conversations_insert_own"
  on public.conversations
  for insert
  to authenticated
  with check (user_id = (select auth.uid()));

create policy "conversations_update_own"
  on public.conversations
  for update
  to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));

create policy "conversations_delete_own"
  on public.conversations
  for delete
  to authenticated
  using (user_id = (select auth.uid()));

-- 3c. messages policies (enforces both user_id and parent conversation ownership)
create policy "messages_select_own"
  on public.messages
  for select
  to authenticated
  using (
    user_id = (select auth.uid())
    and exists (
      select 1
      from public.conversations c
      where c.id = messages.conversation_id
        and c.user_id = (select auth.uid())
    )
  );

create policy "messages_insert_own"
  on public.messages
  for insert
  to authenticated
  with check (
    user_id = (select auth.uid())
    and exists (
      select 1
      from public.conversations c
      where c.id = messages.conversation_id
        and c.user_id = (select auth.uid())
    )
  );

create policy "messages_update_own"
  on public.messages
  for update
  to authenticated
  using (
    user_id = (select auth.uid())
    and exists (
      select 1
      from public.conversations c
      where c.id = messages.conversation_id
        and c.user_id = (select auth.uid())
    )
  )
  with check (
    user_id = (select auth.uid())
    and exists (
      select 1
      from public.conversations c
      where c.id = messages.conversation_id
        and c.user_id = (select auth.uid())
    )
  );

create policy "messages_delete_own"
  on public.messages
  for delete
  to authenticated
  using (
    user_id = (select auth.uid())
    and exists (
      select 1
      from public.conversations c
      where c.id = messages.conversation_id
        and c.user_id = (select auth.uid())
    )
  );

-- 3d. usage_daily policies (read-only for authenticated owner; writes restricted to service_role)
create policy "usage_daily_select_own"
  on public.usage_daily
  for select
  to authenticated
  using (user_id = (select auth.uid()));

-- 3e. dictations policies
create policy "dictations_select_own"
  on public.dictations
  for select
  to authenticated
  using (user_id = (select auth.uid()));

create policy "dictations_insert_own"
  on public.dictations
  for insert
  to authenticated
  with check (user_id = (select auth.uid()));

create policy "dictations_update_own"
  on public.dictations
  for update
  to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));

create policy "dictations_delete_own"
  on public.dictations
  for delete
  to authenticated
  using (user_id = (select auth.uid()));

-- 3f. support_messages: RLS enabled with zero anon/authenticated policies.
-- Only service_role (which bypasses RLS) can read/write support_messages.

-- ============================================================================
-- 4. TRIGGERS
-- ============================================================================

-- Keep conversations.updated_at current on row updates
create or replace function public.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists set_conversations_updated_at on public.conversations;
create trigger set_conversations_updated_at
  before update on public.conversations
  for each row
  execute function public.set_updated_at();

-- Automatically provision a profile row when a new auth.users record is created
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.profiles (id, display_name)
  values (
    new.id,
    coalesce(
      nullif(trim(new.raw_user_meta_data ->> 'full_name'), ''),
      nullif(trim(new.raw_user_meta_data ->> 'name'), '')
    )
  )
  on conflict (id) do nothing;

  return new;
end;
$$;

revoke all on function public.handle_new_user() from public, anon, authenticated;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row
  execute function public.handle_new_user();

-- ============================================================================
-- 5. RPC FUNCTIONS (USAGE METERING, DATA EXPORT, ACCOUNT DATA DELETION)
-- ============================================================================

-- Atomic daily usage incrementer (strictly restricted to service_role)
create or replace function public.increment_usage_daily(
  p_user_id uuid,
  p_day date,
  p_requests integer,
  p_tokens_in integer,
  p_tokens_out integer
)
returns public.usage_daily
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_row public.usage_daily;
begin
  if p_user_id is null then
    raise exception 'p_user_id is required' using errcode = '22004';
  end if;

  if coalesce(p_requests, 0) < 0
     or coalesce(p_tokens_in, 0) < 0
     or coalesce(p_tokens_out, 0) < 0 then
    raise exception 'Usage increments must be non-negative' using errcode = '22023';
  end if;

  insert into public.usage_daily (user_id, day, requests, tokens_in, tokens_out)
  values (
    p_user_id,
    coalesce(p_day, current_date),
    coalesce(p_requests, 0),
    coalesce(p_tokens_in, 0),
    coalesce(p_tokens_out, 0)
  )
  on conflict (user_id, day) do update
  set
    requests   = public.usage_daily.requests + excluded.requests,
    tokens_in  = public.usage_daily.tokens_in + excluded.tokens_in,
    tokens_out = public.usage_daily.tokens_out + excluded.tokens_out
  returning * into v_row;

  return v_row;
end;
$$;

revoke all on function public.increment_usage_daily(uuid, date, integer, integer, integer)
  from public, anon, authenticated;
grant execute on function public.increment_usage_daily(uuid, date, integer, integer, integer)
  to service_role;

-- Privacy data export (SECURITY INVOKER — RLS enforced for the calling user)
create or replace function public.export_my_data()
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_uid uuid;
begin
  v_uid := (select auth.uid());
  if v_uid is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  return jsonb_build_object(
    'exported_at', now(),
    'user_id', v_uid,
    'profile', (
      select to_jsonb(p)
      from public.profiles p
      where p.id = v_uid
    ),
    'conversations', coalesce((
      select jsonb_agg(to_jsonb(c) order by c.updated_at desc)
      from public.conversations c
      where c.user_id = v_uid
    ), '[]'::jsonb),
    'messages', coalesce((
      select jsonb_agg(to_jsonb(m) order by m.created_at asc)
      from public.messages m
      where m.user_id = v_uid
    ), '[]'::jsonb),
    'dictations', coalesce((
      select jsonb_agg(to_jsonb(d) order by d.created_at desc)
      from public.dictations d
      where d.user_id = v_uid
    ), '[]'::jsonb),
    'usage_daily', coalesce((
      select jsonb_agg(to_jsonb(u) order by u.day desc)
      from public.usage_daily u
      where u.user_id = v_uid
    ), '[]'::jsonb)
  );
end;
$$;

revoke all on function public.export_my_data() from public, anon;
grant execute on function public.export_my_data() to authenticated;

-- User-initiated cloud data wipe (SECURITY INVOKER — deletes user-owned rows under RLS).
-- Note: Full account deletion (including auth.users & usage_daily via ON DELETE CASCADE)
-- must be performed server-side by the backend using `supabaseAdmin.auth.admin.deleteUser(userId)`
-- after signing out / revoking active sessions.
create or replace function public.delete_my_data()
returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_uid uuid;
  v_deleted_dictations integer := 0;
  v_deleted_messages integer := 0;
  v_deleted_conversations integer := 0;
begin
  v_uid := (select auth.uid());
  if v_uid is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  delete from public.dictations where user_id = v_uid;
  get diagnostics v_deleted_dictations = row_count;

  delete from public.messages where user_id = v_uid;
  get diagnostics v_deleted_messages = row_count;

  delete from public.conversations where user_id = v_uid;
  get diagnostics v_deleted_conversations = row_count;

  update public.profiles
  set cloud_sync_enabled = false
  where id = v_uid;

  return jsonb_build_object(
    'deleted_at', now(),
    'user_id', v_uid,
    'deleted_dictations', v_deleted_dictations,
    'deleted_messages', v_deleted_messages,
    'deleted_conversations', v_deleted_conversations
  );
end;
$$;

revoke all on function public.delete_my_data() from public, anon;
grant execute on function public.delete_my_data() to authenticated;
