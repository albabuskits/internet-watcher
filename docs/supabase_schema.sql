-- NetScope Opt-In Telemetry & Feedback Schema for Supabase (Postgres)
-- Run this entire script once in: Supabase Dashboard -> SQL Editor -> New Query
--
-- Privacy design:
--   * No GPS coordinates, no IP storage, no Wi-Fi SSIDs, no installed/used app lists,
--     no browsing/usage timestamps, and no hardware IDs (IMEI/Android ID/MAC).
--   * Automatic telemetry (only when the user explicitly opts in) stores a random
--     app-generated UUID, app version, device manufacturer/model, Android OS version,
--     country code (Locale), timezone ID, and first/last-seen timestamps.
--   * `anon` clients can NEVER read any rows from any table. Only authenticated
--     accounts explicitly listed in `public.admin_users` can read analytics or feedback.

-- 1. Tables -------------------------------------------------------------------

create table if not exists public.app_installs (
    install_id uuid primary key,
    app_version text not null check (char_length(app_version) <= 40),
    version_code integer not null default 0,
    manufacturer text not null default '' check (char_length(manufacturer) <= 80),
    model text not null default '' check (char_length(model) <= 100),
    android_release text not null default '' check (char_length(android_release) <= 32),
    android_sdk integer not null default 0,
    country_code text not null default '' check (char_length(country_code) <= 12),
    timezone text not null default '' check (char_length(timezone) <= 80),
    first_seen_at timestamptz not null default now(),
    last_seen_at timestamptz not null default now(),
    ping_count integer not null default 1
);

create index if not exists idx_app_installs_last_seen on public.app_installs (last_seen_at desc);
create index if not exists idx_app_installs_country on public.app_installs (country_code);
create index if not exists idx_app_installs_version on public.app_installs (app_version);

create table if not exists public.user_feedback (
    id bigserial primary key,
    install_id uuid null,
    category text not null default 'GENERAL' check (category in ('BUG', 'FEATURE', 'GENERAL')),
    rating integer null check (rating is null or (rating >= 1 and rating <= 5)),
    message text not null check (char_length(trim(message)) between 1 and 2000),
    app_version text null check (app_version is null or char_length(app_version) <= 40),
    device_model text null check (device_model is null or char_length(device_model) <= 120),
    android_release text null check (android_release is null or char_length(android_release) <= 32),
    country_code text null check (country_code is null or char_length(country_code) <= 12),
    timezone text null check (timezone is null or char_length(timezone) <= 80),
    status text not null default 'OPEN' check (status in ('OPEN', 'REVIEWED', 'RESOLVED')),
    created_at timestamptz not null default now()
);

create index if not exists idx_user_feedback_created_at on public.user_feedback (created_at desc);
create index if not exists idx_user_feedback_status on public.user_feedback (status);

create table if not exists public.admin_users (
    user_id uuid primary key references auth.users(id) on delete cascade,
    created_at timestamptz not null default now()
);

-- 2. Admin check helper -------------------------------------------------------

create or replace function public.is_netscope_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.admin_users
        where user_id = auth.uid()
    );
$$;

revoke all on function public.is_netscope_admin() from public;
grant execute on function public.is_netscope_admin() to authenticated;

-- 3. Row Level Security -------------------------------------------------------

alter table public.app_installs enable row level security;
alter table public.user_feedback enable row level security;
alter table public.admin_users enable row level security;

-- app_installs: only admins can read or delete; anon writes ONLY via RPC below.
drop policy if exists "Admins can read app_installs" on public.app_installs;
create policy "Admins can read app_installs"
    on public.app_installs for select
    to authenticated
    using (public.is_netscope_admin());

drop policy if exists "Admins can delete app_installs" on public.app_installs;
create policy "Admins can delete app_installs"
    on public.app_installs for delete
    to authenticated
    using (public.is_netscope_admin());

-- user_feedback: anyone can submit feedback (insert-only); only admins can read/update/delete.
drop policy if exists "Anyone can submit feedback" on public.user_feedback;
create policy "Anyone can submit feedback"
    on public.user_feedback for insert
    to anon, authenticated
    with check (
        char_length(trim(message)) between 1 and 2000
        and category in ('BUG', 'FEATURE', 'GENERAL')
        and (rating is null or (rating >= 1 and rating <= 5))
        and status = 'OPEN'
    );

drop policy if exists "Admins can read user_feedback" on public.user_feedback;
create policy "Admins can read user_feedback"
    on public.user_feedback for select
    to authenticated
    using (public.is_netscope_admin());

drop policy if exists "Admins can update user_feedback" on public.user_feedback;
create policy "Admins can update user_feedback"
    on public.user_feedback for update
    to authenticated
    using (public.is_netscope_admin())
    with check (public.is_netscope_admin());

drop policy if exists "Admins can delete user_feedback" on public.user_feedback;
create policy "Admins can delete user_feedback"
    on public.user_feedback for delete
    to authenticated
    using (public.is_netscope_admin());

-- admin_users: users can only inspect their own membership row.
drop policy if exists "Users can read own admin status" on public.admin_users;
create policy "Users can read own admin status"
    on public.admin_users for select
    to authenticated
    using (user_id = auth.uid());

-- 4. Public write-only RPC for anonymous opted-in install pings ---------------

create or replace function public.record_install_ping(
    p_install_id uuid,
    p_app_version text,
    p_version_code integer,
    p_manufacturer text default '',
    p_model text default '',
    p_android_release text default '',
    p_android_sdk integer default 0,
    p_country_code text default '',
    p_timezone text default ''
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if p_install_id is null or char_length(trim(coalesce(p_app_version, ''))) = 0 then
        raise exception 'Invalid install ping payload';
    end if;

    insert into public.app_installs (
        install_id,
        app_version,
        version_code,
        manufacturer,
        model,
        android_release,
        android_sdk,
        country_code,
        timezone,
        first_seen_at,
        last_seen_at,
        ping_count
    )
    values (
        p_install_id,
        left(trim(p_app_version), 40),
        coalesce(p_version_code, 0),
        left(trim(coalesce(p_manufacturer, '')), 80),
        left(trim(coalesce(p_model, '')), 100),
        left(trim(coalesce(p_android_release, '')), 32),
        coalesce(p_android_sdk, 0),
        upper(left(trim(coalesce(p_country_code, '')), 12)),
        left(trim(coalesce(p_timezone, '')), 80),
        now(),
        now(),
        1
    )
    on conflict (install_id) do update set
        app_version = excluded.app_version,
        version_code = excluded.version_code,
        manufacturer = excluded.manufacturer,
        model = excluded.model,
        android_release = excluded.android_release,
        android_sdk = excluded.android_sdk,
        country_code = excluded.country_code,
        timezone = excluded.timezone,
        last_seen_at = now(),
        ping_count = public.app_installs.ping_count + 1;
end;
$$;

revoke all on function public.record_install_ping(uuid, text, integer, text, text, text, integer, text, text) from public;
grant execute on function public.record_install_ping(uuid, text, integer, text, text, text, integer, text, text) to anon, authenticated;

-- 5. Admin-only summary RPC for the NetScope Admin app ------------------------

create or replace function public.get_admin_summary()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    result jsonb;
begin
    if not public.is_netscope_admin() then
        raise exception 'Not authorized as NetScope admin';
    end if;

    select jsonb_build_object(
        'total_installs', (select count(*) from public.app_installs),
        'active_24h', (select count(*) from public.app_installs where last_seen_at >= now() - interval '24 hours'),
        'active_7d', (select count(*) from public.app_installs where last_seen_at >= now() - interval '7 days'),
        'active_30d', (select count(*) from public.app_installs where last_seen_at >= now() - interval '30 days'),
        'total_feedback', (select count(*) from public.user_feedback),
        'open_feedback', (select count(*) from public.user_feedback where status = 'OPEN'),
        'by_version', coalesce((
            select jsonb_agg(jsonb_build_object('label', label, 'count', cnt) order by cnt desc)
            from (
                select coalesce(nullif(app_version, ''), 'Unknown') as label, count(*) as cnt
                from public.app_installs
                group by label
                order by cnt desc
                limit 12
            ) t
        ), '[]'::jsonb),
        'by_android', coalesce((
            select jsonb_agg(jsonb_build_object('label', label, 'count', cnt) order by cnt desc)
            from (
                select coalesce(nullif('Android ' || android_release, 'Android '), 'Unknown') as label, count(*) as cnt
                from public.app_installs
                group by label
                order by cnt desc
                limit 12
            ) t
        ), '[]'::jsonb),
        'by_country', coalesce((
            select jsonb_agg(jsonb_build_object('label', label, 'count', cnt) order by cnt desc)
            from (
                select coalesce(nullif(country_code, ''), 'Unknown') as label, count(*) as cnt
                from public.app_installs
                group by label
                order by cnt desc
                limit 12
            ) t
        ), '[]'::jsonb),
        'by_timezone', coalesce((
            select jsonb_agg(jsonb_build_object('label', label, 'count', cnt) order by cnt desc)
            from (
                select coalesce(nullif(timezone, ''), 'Unknown') as label, count(*) as cnt
                from public.app_installs
                group by label
                order by cnt desc
                limit 12
            ) t
        ), '[]'::jsonb),
        'by_device', coalesce((
            select jsonb_agg(jsonb_build_object('label', label, 'count', cnt) order by cnt desc)
            from (
                select trim(coalesce(nullif(manufacturer, ''), '') || ' ' || coalesce(nullif(model, ''), 'Unknown')) as label, count(*) as cnt
                from public.app_installs
                group by label
                order by cnt desc
                limit 12
            ) t
        ), '[]'::jsonb)
    ) into result;

    return result;
end;
$$;

revoke all on function public.get_admin_summary() from public;
grant execute on function public.get_admin_summary() to authenticated;
