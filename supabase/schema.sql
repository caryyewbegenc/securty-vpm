-- =============================================================================
-- SecureVPN - Supabase PostgreSQL Schema, RLS Policies & RPC Function
-- Compatible with Supabase Free Tier
-- Run this script in: Supabase Dashboard -> SQL Editor -> New Query
-- =============================================================================

-- Enable pgcrypto for gen_random_uuid() (usually enabled by default on Supabase)
create extension if not exists pgcrypto;

-- -----------------------------------------------------------------------------
-- 1. Table: public.activation_codes
-- -----------------------------------------------------------------------------
create table if not exists public.activation_codes (
    id          uuid primary key default gen_random_uuid(),
    code        text unique not null,
    vpn_link    text not null,                -- PasarGuard subscription/config URL or raw links
    device_id   text nullable,                -- Binds 1 code to 1 app_device_id
    expires_at  timestamptz not null,
    is_active   boolean not null default true,
    created_at  timestamptz not null default now()
);

-- Fast lookup index on code (unique constraint already creates one, explicit comment for clarity)
create index if not exists idx_activation_codes_device_id
    on public.activation_codes (device_id);

-- -----------------------------------------------------------------------------
-- 2. Row Level Security (RLS)
-- Block ALL direct access from anonymous clients (APK uses activate_code RPC).
-- Allow ONLY authenticated Admin users (Supabase Auth) to manage the table.
-- Remember: disable public signups in Supabase Auth Settings so only your
-- manually created Admin account can authenticate.
-- -----------------------------------------------------------------------------
alter table public.activation_codes enable row level security;
alter table public.activation_codes force row level security;

-- Drop any old policies
drop policy if exists "deny_all_direct_access" on public.activation_codes;
drop policy if exists "deny_anon_direct_access" on public.activation_codes;
drop policy if exists "admin_full_access" on public.activation_codes;

-- Revoke direct privileges from anon; grant CRUD to authenticated (enforced by RLS)
revoke all on table public.activation_codes from anon;
grant select, insert, update, delete on table public.activation_codes to authenticated;

-- Block anonymous direct table access
create policy "deny_anon_direct_access"
    on public.activation_codes
    for all
    to anon
    using (false)
    with check (false);

-- Allow authenticated admin full CRUD access
create policy "admin_full_access"
    on public.activation_codes
    for all
    to authenticated
    using (auth.role() = 'authenticated')
    with check (auth.role() = 'authenticated');

-- -----------------------------------------------------------------------------
-- 3. Secure RPC Function: public.activate_code(p_code text, p_device_id text)
--
-- Behavior:
--   - Trims input and validates non-empty values.
--   - Uses row-level lock (FOR UPDATE) to prevent race conditions when two
--     devices try to claim the same unbound code simultaneously.
--   - Validates code exists, is_active = true, and expires_at > now().
--   - If device_id is NULL -> binds p_device_id to this code.
--   - If device_id is already set to a DIFFERENT device -> rejects.
--   - If device_id matches -> allows (also used for app-start re-verification).
--   - Returns JSON:
--       Success: { "valid": true, "vpn_link": "...", "expires_at": "..." }
--       Failure: { "valid": false, "error": "..." }
-- -----------------------------------------------------------------------------
create or replace function public.activate_code(
    p_code text,
    p_device_id text
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_code      text := btrim(coalesce(p_code, ''));
    v_device_id text := btrim(coalesce(p_device_id, ''));
    v_row       public.activation_codes%rowtype;
begin
    if v_code = '' then
        return jsonb_build_object(
            'valid', false,
            'error', 'Activation code cannot be empty.'
        );
    end if;

    if v_device_id = '' or length(v_device_id) < 8 or length(v_device_id) > 128 then
        return jsonb_build_object(
            'valid', false,
            'error', 'Invalid device identifier.'
        );
    end if;

    -- Lock matching row to safely bind device_id without race conditions
    select *
      into v_row
      from public.activation_codes
     where code = v_code
       for update;

    if not found then
        return jsonb_build_object(
            'valid', false,
            'error', 'Invalid activation code.'
        );
    end if;

    if not v_row.is_active then
        return jsonb_build_object(
            'valid', false,
            'error', 'This activation code has been disabled or revoked.'
        );
    end if;

    if v_row.expires_at <= now() then
        return jsonb_build_object(
            'valid', false,
            'error', 'This activation code has expired.'
        );
    end if;

    -- Device binding logic (1 code = 1 device)
    if v_row.device_id is null or v_row.device_id = '' then
        update public.activation_codes
           set device_id = v_device_id
         where id = v_row.id;
    elsif v_row.device_id <> v_device_id then
        return jsonb_build_object(
            'valid', false,
            'error', 'This activation code is already bound to another device.'
        );
    end if;

    return jsonb_build_object(
        'valid', true,
        'vpn_link', v_row.vpn_link,
        'expires_at', v_row.expires_at
    );
end;
$$;

-- Restrict execute permissions strictly to required roles
revoke all on function public.activate_code(text, text) from public;
grant execute on function public.activate_code(text, text) to anon, authenticated;

-- -----------------------------------------------------------------------------
-- 4. Example Insert (Admin / SQL Editor only - NEVER put inside the Android APK!)
-- -----------------------------------------------------------------------------
-- insert into public.activation_codes (code, vpn_link, expires_at, is_active)
-- values (
--     'DEMO-2026-ABCD',
--     'https://panel.example.com/sub/your-pasarguard-token',
--     now() + interval '30 days',
--     true
-- );

-- -----------------------------------------------------------------------------
-- 5. Admin Helper Queries (optional, run manually in SQL Editor)
-- -----------------------------------------------------------------------------
-- Reset a device binding if a user gets a new phone:
-- update public.activation_codes set device_id = null where code = 'DEMO-2026-ABCD';
--
-- Revoke a code immediately (app disconnects on next launch/re-verify):
-- update public.activation_codes set is_active = false where code = 'DEMO-2026-ABCD';
