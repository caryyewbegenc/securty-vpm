-- =============================================================================
-- SecureVPN - Safe Telemetry, Admin Messages & App Update Config
-- Run in: Supabase Dashboard -> SQL Editor -> New Query
-- =============================================================================

-- 1. Extend public.activation_codes with safe non-personal device status columns
alter table public.activation_codes
    add column if not exists device_model    text nullable,
    add column if not exists android_version text nullable,
    add column if not exists app_version     text nullable,
    add column if not exists is_connected    boolean not null default false,
    add column if not exists last_seen_at    timestamptz nullable;

-- 2. Table: public.admin_messages (In-app reminders/announcements from Admin Panel)
create table if not exists public.admin_messages (
    id          uuid primary key default gen_random_uuid(),
    target_code text nullable,          -- NULL = broadcast to ALL users; otherwise specific activation code
    title       text not null,
    body        text not null,
    created_at  timestamptz not null default now()
);

alter table public.admin_messages enable row level security;
alter table public.admin_messages force row level security;

drop policy if exists "admin_messages_auth_all" on public.admin_messages;
create policy "admin_messages_auth_all"
    on public.admin_messages
    for all
    to authenticated
    using (auth.role() = 'authenticated')
    with check (auth.role() = 'authenticated');

drop policy if exists "admin_messages_anon_deny" on public.admin_messages;
create policy "admin_messages_anon_deny"
    on public.admin_messages
    for all
    to anon
    using (false)
    with check (false);

revoke all on table public.admin_messages from anon;
grant select, insert, update, delete on table public.admin_messages to authenticated;

-- 3. Table: public.app_config (Single-row latest APK download link & version)
create table if not exists public.app_config (
    id             int primary key default 1 check (id = 1),
    latest_version text not null default '1.0.0',
    download_url   text not null default '',
    release_notes  text not null default 'Latest stable build',
    updated_at     timestamptz not null default now()
);

insert into public.app_config (id, latest_version, download_url, release_notes)
values (1, '1.0.0', 'https://github.com/caryyewbegenc/securevpn/actions', 'Initial release')
on conflict (id) do nothing;

alter table public.app_config enable row level security;
alter table public.app_config force row level security;

drop policy if exists "app_config_public_read" on public.app_config;
create policy "app_config_public_read"
    on public.app_config
    for select
    to anon, authenticated
    using (true);

drop policy if exists "app_config_admin_write" on public.app_config;
create policy "app_config_admin_write"
    on public.app_config
    for all
    to authenticated
    using (auth.role() = 'authenticated')
    with check (auth.role() = 'authenticated');

grant select on table public.app_config to anon, authenticated;
grant insert, update, delete on table public.app_config to authenticated;

-- 4. RPC: update_device_status (non-sensitive heartbeat: model, OS, app version, online flag)
create or replace function public.update_device_status(
    p_code            text,
    p_device_id       text,
    p_device_model    text,
    p_android_version text,
    p_app_version     text,
    p_is_connected    boolean
)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.activation_codes
       set device_model    = left(coalesce(p_device_model, ''), 80),
           android_version = left(coalesce(p_android_version, ''), 32),
           app_version     = left(coalesce(p_app_version, ''), 32),
           is_connected    = coalesce(p_is_connected, false),
           last_seen_at    = now()
     where code = btrim(coalesce(p_code, ''))
       and device_id = btrim(coalesce(p_device_id, ''))
       and is_active = true;
    return found;
end;
$$;

revoke all on function public.update_device_status(text, text, text, text, text, boolean) from public;
grant execute on function public.update_device_status(text, text, text, text, text, boolean) to anon, authenticated;

-- 5. RPC: get_my_messages (fetches broadcast messages + messages targeted to caller's code)
create or replace function public.get_my_messages(
    p_code      text,
    p_device_id text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_valid boolean;
begin
    select exists(
        select 1
          from public.activation_codes
         where code = btrim(coalesce(p_code, ''))
           and device_id = btrim(coalesce(p_device_id, ''))
           and is_active = true
    ) into v_valid;

    if not v_valid then
        return '[]'::jsonb;
    end if;

    return coalesce((
        select jsonb_agg(row_to_json(m) order by m.created_at desc)
          from (
              select id, title, body, created_at
                from public.admin_messages
               where target_code is null
                  or target_code = ''
                  or target_code = btrim(coalesce(p_code, ''))
               order by created_at desc
               limit 20
          ) m
    ), '[]'::jsonb);
end;
$$;

revoke all on function public.get_my_messages(text, text) from public;
grant execute on function public.get_my_messages(text, text) to anon, authenticated;
