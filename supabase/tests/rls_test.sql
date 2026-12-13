-- WhisperFlow AI — RLS & Security Verification Tests (pgTAP)
-- Run with: `supabase test db` (or `psql` against a local database with pgTAP installed).
-- Everything runs inside a rolled-back transaction so no test data persists.

begin;

create extension if not exists pgtap with schema extensions;
set local search_path = public, extensions;

select plan(31);

-- ============================================================================
-- TEST FIXTURES (as superuser/postgres before switching roles)
-- ============================================================================
insert into auth.users (
  instance_id, id, aud, role, email, encrypted_password, email_confirmed_at,
  raw_app_meta_data, raw_user_meta_data, created_at, updated_at,
  confirmation_token, email_change, email_change_token_new, recovery_token
)
values
  (
    '00000000-0000-0000-0000-000000000000',
    '10000000-0000-4000-8000-000000000001',
    'authenticated', 'authenticated', 'rls-user-a@test.local',
    extensions.crypt('Pass123!', extensions.gen_salt('bf')), now(),
    '{"provider":"email","providers":["email"]}'::jsonb, '{"full_name":"User A"}'::jsonb,
    now(), now(), '', '', '', ''
  ),
  (
    '00000000-0000-0000-0000-000000000000',
    '20000000-0000-4000-8000-000000000002',
    'authenticated', 'authenticated', 'rls-user-b@test.local',
    extensions.crypt('Pass123!', extensions.gen_salt('bf')), now(),
    '{"provider":"email","providers":["email"]}'::jsonb, '{"full_name":"User B"}'::jsonb,
    now(), now(), '', '', '', ''
  );

-- 1. Verify on_auth_user_created trigger auto-created profiles for both users
select is(
  (select count(*)::int from public.profiles where id in (
    '10000000-0000-4000-8000-000000000001',
    '20000000-0000-4000-8000-000000000002'
  )),
  2,
  'on_auth_user_created trigger created profiles for both test users'
);

insert into public.conversations (id, user_id, title) values
  ('c1000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001', 'User A Chat'),
  ('c2000000-0000-4000-8000-000000000002', '20000000-0000-4000-8000-000000000002', 'User B Chat');

insert into public.messages (id, conversation_id, user_id, role, content) values
  ('m1000000-0000-4000-8000-000000000001', 'c1000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001', 'user', 'Secret A'),
  ('m2000000-0000-4000-8000-000000000002', 'c2000000-0000-4000-8000-000000000002', '20000000-0000-4000-8000-000000000002', 'user', 'Secret B');

insert into public.dictations (id, user_id, original_text, final_text, speech_language) values
  ('d1000000-0000-4000-8000-000000000001', '10000000-0000-4000-8000-000000000001', 'dict a', 'Dict A.', 'en-IN'),
  ('d2000000-0000-4000-8000-000000000002', '20000000-0000-4000-8000-000000000002', 'dict b', 'Dict B.', 'en-IN');

insert into public.usage_daily (user_id, day, requests, tokens_in, tokens_out) values
  ('10000000-0000-4000-8000-000000000001', current_date, 1, 100, 50),
  ('20000000-0000-4000-8000-000000000002', current_date, 5, 500, 250);

insert into public.support_messages (id, name, email, subject, message) values
  ('e1000000-0000-4000-8000-000000000001', 'Tester', 'tester@example.com', 'Help', 'Private support ticket');

-- ============================================================================
-- IMPERSONATE USER A (authenticated)
-- ============================================================================
set local role authenticated;
select set_config(
  'request.jwt.claims',
  '{"sub":"10000000-0000-4000-8000-000000000001","role":"authenticated"}',
  true
);
select set_config('request.jwt.claim.sub', '10000000-0000-4000-8000-000000000001', true);
select set_config('request.jwt.claim.role', 'authenticated', true);

-- profiles (Tests 2-6)
select is(
  (select count(*)::int from public.profiles),
  1,
  'User A sees only 1 profile (own)'
);
select is(
  (select count(*)::int from public.profiles where id = '20000000-0000-4000-8000-000000000002'),
  0,
  'User A cannot read User B profile'
);
select lives_ok(
  $$update public.profiles set display_name = 'User A Updated' where id = '10000000-0000-4000-8000-000000000001'$$,
  'User A can update own profile'
);
select is(
  (with updated as (
    update public.profiles set display_name = 'Hacked'
    where id = '20000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from updated),
  0,
  'User A cannot update User B profile'
);
select is(
  (with deleted as (
    delete from public.profiles
    where id = '20000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from deleted),
  0,
  'User A cannot delete User B profile'
);

-- conversations (Tests 7-11)
select is(
  (select count(*)::int from public.conversations),
  1,
  'User A sees only own conversation'
);
select throws_ok(
  $$insert into public.conversations (user_id, title) values ('20000000-0000-4000-8000-000000000002', 'Spoofed')$$,
  '42501',
  null,
  'User A cannot insert conversation owned by User B'
);
select is(
  (with updated as (
    update public.conversations set title = 'Hijacked'
    where id = 'c2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from updated),
  0,
  'User A cannot update User B conversation'
);
select throws_ok(
  $$update public.conversations set user_id = '20000000-0000-4000-8000-000000000002' where id = 'c1000000-0000-4000-8000-000000000001'$$,
  '42501',
  null,
  'User A cannot reassign own conversation to User B'
);
select is(
  (with deleted as (
    delete from public.conversations
    where id = 'c2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from deleted),
  0,
  'User A cannot delete User B conversation'
);

-- messages (Tests 12-16)
select is(
  (select count(*)::int from public.messages),
  1,
  'User A sees only own messages'
);
select throws_ok(
  $$insert into public.messages (conversation_id, user_id, role, content) values ('c2000000-0000-4000-8000-000000000002', '10000000-0000-4000-8000-000000000001', 'user', 'Injected')$$,
  '42501',
  null,
  'User A cannot insert message into User B conversation'
);
select throws_ok(
  $$insert into public.messages (conversation_id, user_id, role, content) values ('c1000000-0000-4000-8000-000000000001', '20000000-0000-4000-8000-000000000002', 'user', 'Spoofed user')$$,
  '42501',
  null,
  'User A cannot insert message with User B user_id'
);
select is(
  (with updated as (
    update public.messages set content = 'Tampered'
    where id = 'm2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from updated),
  0,
  'User A cannot update User B message'
);
select is(
  (with deleted as (
    delete from public.messages
    where id = 'm2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from deleted),
  0,
  'User A cannot delete User B message'
);

-- dictations (Tests 17-20)
select is(
  (select count(*)::int from public.dictations),
  1,
  'User A sees only own dictations'
);
select throws_ok(
  $$insert into public.dictations (user_id, original_text, final_text, speech_language) values ('20000000-0000-4000-8000-000000000002', 'x', 'x', 'en-IN')$$,
  '42501',
  null,
  'User A cannot insert dictation for User B'
);
select is(
  (with updated as (
    update public.dictations set final_text = 'Tampered'
    where id = 'd2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from updated),
  0,
  'User A cannot update User B dictation'
);
select is(
  (with deleted as (
    delete from public.dictations
    where id = 'd2000000-0000-4000-8000-000000000002'
    returning 1
  ) select count(*)::int from deleted),
  0,
  'User A cannot delete User B dictation'
);

-- usage_daily & increment_usage_daily (Tests 21-25)
select is(
  (select count(*)::int from public.usage_daily),
  1,
  'User A sees only own usage_daily row'
);
select throws_ok(
  $$insert into public.usage_daily (user_id, day, requests, tokens_in, tokens_out) values ('10000000-0000-4000-8000-000000000001', current_date + 1, 99, 0, 0)$$,
  '42501',
  null,
  'authenticated user cannot insert usage_daily directly'
);
select throws_ok(
  $$update public.usage_daily set requests = 0 where user_id = '10000000-0000-4000-8000-000000000001'$$,
  '42501',
  null,
  'authenticated user cannot update usage_daily directly'
);
select throws_ok(
  $$delete from public.usage_daily where user_id = '10000000-0000-4000-8000-000000000001'$$,
  '42501',
  null,
  'authenticated user cannot delete usage_daily directly'
);
select throws_ok(
  $$select public.increment_usage_daily('10000000-0000-4000-8000-000000000001'::uuid, current_date, 1, 10, 10)$$,
  '42501',
  null,
  'authenticated user cannot invoke increment_usage_daily RPC'
);

-- support_messages & export_my_data (Tests 26-27)
select throws_ok(
  $$insert into public.support_messages (name, email, subject, message) values ('User A', 'a@test.local', 'S', 'M')$$,
  '42501',
  null,
  'authenticated user cannot insert support_messages directly'
);
select is(
  jsonb_array_length((select public.export_my_data() -> 'conversations')),
  1,
  'export_my_data returns only User A conversations'
);

-- ============================================================================
-- IMPERSONATE ANON (Tests 28-29)
-- ============================================================================
reset role;
set local role anon;
select set_config('request.jwt.claims', '', true);
select set_config('request.jwt.claim.sub', '', true);
select set_config('request.jwt.claim.role', 'anon', true);

select throws_ok(
  $$insert into public.usage_daily (user_id, day, requests, tokens_in, tokens_out) values ('10000000-0000-4000-8000-000000000001', current_date + 2, 1, 1, 1)$$,
  '42501',
  null,
  'anon cannot insert usage_daily'
);
select throws_ok(
  $$select public.export_my_data()$$,
  '42501',
  null,
  'anon cannot execute export_my_data'
);

-- ============================================================================
-- IMPERSONATE SERVICE_ROLE (Tests 30-31)
-- ============================================================================
reset role;
set local role service_role;

select is(
  (select requests from public.increment_usage_daily(
    '10000000-0000-4000-8000-000000000001'::uuid,
    current_date,
    2,
    50,
    25
  )),
  3,
  'service_role atomically increments usage_daily via increment_usage_daily'
);

select lives_ok(
  $$insert into public.support_messages (name, email, subject, message) values ('Support User', 'support@example.com', 'Bug', 'Inserted via service_role')$$,
  'service_role can insert into support_messages'
);

select * from finish();

rollback;
