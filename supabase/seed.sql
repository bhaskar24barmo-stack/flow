-- WhisperFlow AI — Local Development Seed Data
-- Executed automatically by `supabase db reset` (local development only).
-- Idempotent: safe to re-run without creating duplicate rows.

do $$
declare
  v_user_a uuid := '11111111-1111-4111-8111-111111111111';
  v_user_b uuid := '22222222-2222-4222-8222-222222222222';
  v_conv_a uuid := 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  v_conv_b uuid := 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
  v_msg_a1 uuid := 'aaaa0001-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  v_msg_a2 uuid := 'aaaa0002-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  v_msg_b1 uuid := 'bbbb0001-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
  v_dict_a uuid := 'dddd0001-dddd-4ddd-8ddd-dddddddddddd';
begin
  -- 1. Seed sample auth.users (on_auth_user_created trigger auto-creates public.profiles)
  insert into auth.users (
    instance_id,
    id,
    aud,
    role,
    email,
    encrypted_password,
    email_confirmed_at,
    raw_app_meta_data,
    raw_user_meta_data,
    created_at,
    updated_at,
    confirmation_token,
    email_change,
    email_change_token_new,
    recovery_token
  )
  values
    (
      '00000000-0000-0000-0000-000000000000',
      v_user_a,
      'authenticated',
      'authenticated',
      'alice.dev@whisperflow.local',
      extensions.crypt('DevPassword123!', extensions.gen_salt('bf')),
      now(),
      '{"provider":"email","providers":["email"]}'::jsonb,
      '{"full_name":"Alice Demo"}'::jsonb,
      now(),
      now(),
      '',
      '',
      '',
      ''
    ),
    (
      '00000000-0000-0000-0000-000000000000',
      v_user_b,
      'authenticated',
      'authenticated',
      'bob.dev@whisperflow.local',
      extensions.crypt('DevPassword123!', extensions.gen_salt('bf')),
      now(),
      '{"provider":"email","providers":["email"]}'::jsonb,
      '{"full_name":"Bob Demo"}'::jsonb,
      now(),
      now(),
      '',
      '',
      '',
      ''
    )
  on conflict (id) do nothing;

  -- Matching auth.identities so local auth flows work cleanly
  insert into auth.identities (
    id,
    user_id,
    provider_id,
    identity_data,
    provider,
    last_sign_in_at,
    created_at,
    updated_at
  )
  values
    (
      v_user_a,
      v_user_a,
      v_user_a::text,
      jsonb_build_object('sub', v_user_a::text, 'email', 'alice.dev@whisperflow.local'),
      'email',
      now(),
      now(),
      now()
    ),
    (
      v_user_b,
      v_user_b,
      v_user_b::text,
      jsonb_build_object('sub', v_user_b::text, 'email', 'bob.dev@whisperflow.local'),
      'email',
      now(),
      now(),
      now()
    )
  on conflict do nothing;

  -- 2. Customize seeded profiles (created by on_auth_user_created trigger)
  insert into public.profiles (id, display_name, speech_language, target_language, cloud_sync_enabled)
  values
    (v_user_a, 'Alice Demo', 'en-IN', 'en', true),
    (v_user_b, 'Bob Demo', 'hi-IN', 'en', false)
  on conflict (id) do update
  set
    display_name = excluded.display_name,
    speech_language = excluded.speech_language,
    target_language = excluded.target_language,
    cloud_sync_enabled = excluded.cloud_sync_enabled;

  -- 3. Seed sample conversations
  insert into public.conversations (id, user_id, title)
  values
    (v_conv_a, v_user_a, 'Email polish draft'),
    (v_conv_b, v_user_b, 'Hindi translation helper')
  on conflict (id) do nothing;

  -- 4. Seed sample messages
  insert into public.messages (id, conversation_id, user_id, role, content)
  values
    (v_msg_a1, v_conv_a, v_user_a, 'user', 'Rewrite this note politely: send the report by 5pm today.'),
    (v_msg_a2, v_conv_a, v_user_a, 'assistant', 'Hi team, could you please share the report by 5:00 PM today? Thank you!'),
    (v_msg_b1, v_conv_b, v_user_b, 'user', 'Translate to English: मैं शाम को मीटिंग में शामिल होऊँगा।')
  on conflict (id) do nothing;

  -- 5. Seed sample opt-in dictation for Alice (cloud_sync_enabled = true)
  insert into public.dictations (id, user_id, original_text, final_text, speech_language, translated_to)
  values
    (
      v_dict_a,
      v_user_a,
      'please send me the updated deck before our call',
      'Please send me the updated deck before our call.',
      'en-IN',
      null
    )
  on conflict (id) do nothing;

  -- 6. Seed sample usage_daily row
  insert into public.usage_daily (user_id, day, requests, tokens_in, tokens_out)
  values
    (v_user_a, current_date, 2, 180, 95),
    (v_user_b, current_date, 1, 90, 42)
  on conflict (user_id, day) do nothing;
end
$$;
