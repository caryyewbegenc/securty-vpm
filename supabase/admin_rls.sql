-- =============================================================================
-- SecureVPN - Admin RLS Policies Update (Run in Supabase SQL Editor)
-- Allows ONLY authenticated Admin users (Supabase Auth Email/Password) to
-- SELECT / INSERT / UPDATE / DELETE on public.activation_codes.
-- Anonymous APK users remain blocked from direct table access and can ONLY
-- execute public.activate_code(p_code, p_device_id).
--
-- IMPORTANT SECURITY TIP:
-- In Supabase Dashboard -> Authentication -> Sign In / Providers -> Email,
-- disable "Allow new users to sign up" (or disable public signups under Auth
-- Settings) and manually create your Admin user in Authentication -> Users.
-- =============================================================================

alter table public.activation_codes enable row level security;
alter table public.activation_codes force row level security;

-- Remove old deny-all policy if it exists
drop policy if exists "deny_all_direct_access" on public.activation_codes;
drop policy if exists "deny_anon_direct_access" on public.activation_codes;
drop policy if exists "admin_full_access" on public.activation_codes;

-- Revoke everything from anon first (APK uses SECURITY DEFINER RPC only)
revoke all on table public.activation_codes from anon;

-- Grant table privileges to authenticated role (governed by RLS below)
grant select, insert, update, delete on table public.activation_codes to authenticated;

-- Explicitly block anonymous direct table access
create policy "deny_anon_direct_access"
    on public.activation_codes
    for all
    to anon
    using (false)
    with check (false);

-- Allow authenticated admin user full CRUD access
create policy "admin_full_access"
    on public.activation_codes
    for all
    to authenticated
    using (auth.role() = 'authenticated')
    with check (auth.role() = 'authenticated');

-- Ensure anonymous APK clients can still execute the RPC function
grant execute on function public.activate_code(text, text) to anon, authenticated;
