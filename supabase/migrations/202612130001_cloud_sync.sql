-- 2%TV Supabase cloud-sync schema.
-- Apply this migration to the Supabase project before enabling Cloud Sync.
-- All client-accessible rows are isolated by the authenticated Supabase user ID.

create table if not exists public.user_accounts (
    user_id uuid primary key references auth.users(id) on delete cascade,
    email text,
    display_name text,
    avatar_url text,
    active_profile_id text not null default 'default_user',
    client_updated_at_ms bigint not null default 0
);

create table if not exists public.profiles (
    user_id uuid not null references auth.users(id) on delete cascade,
    profile_id text not null,
    name text not null,
    profile_type text not null default 'STANDARD',
    avatar_id text not null default 'avatar_1',
    custom_avatar_url text,
    pin_hash text,
    pin_salt text,
    is_deleted boolean not null default false,
    client_updated_at_ms bigint not null default 0,
    updated_at timestamptz not null default now(),
    primary key (user_id, profile_id)
);

create table if not exists public.user_settings (
    user_id uuid primary key references auth.users(id) on delete cascade,
    settings_json jsonb not null default '{}'::jsonb,
    schema_version integer not null default 1,
    updated_at timestamptz not null default now()
);

create table if not exists public.playback_history (
    user_id uuid not null references auth.users(id) on delete cascade,
    profile_id text not null default 'default_user',
    provider text not null default 'default',
    media_id text not null,
    title text not null,
    episode_title text,
    season_number integer,
    episode_number integer,
    poster_url text,
    backdrop_url text,
    current_position_ms bigint not null default 0,
    duration_ms bigint not null default 0,
    is_completed boolean not null default false,
    is_dismissed boolean not null default false,
    is_deleted boolean not null default false,
    media_type text not null default 'MOVIE',
    episode_data text,
    last_watched_timestamp bigint not null default 0,
    updated_at timestamptz not null default now(),
    primary key (user_id, profile_id, provider, media_id)
);

create table if not exists public.watchlist (
    user_id uuid not null references auth.users(id) on delete cascade,
    profile_id text not null default 'default_user',
    media_id text not null,
    title text not null,
    poster_url text,
    backdrop_url text,
    media_type text not null default 'MOVIE',
    rating double precision,
    release_year integer,
    status text not null default 'TO_BE_WATCHED',
    is_deleted boolean not null default false,
    added_timestamp bigint not null default 0,
    client_updated_at_ms bigint not null default 0,
    updated_at timestamptz not null default now(),
    primary key (user_id, profile_id, media_id)
);

create table if not exists public.user_playlists (
    user_id uuid not null references auth.users(id) on delete cascade,
    profile_id text not null default 'default_user',
    playlist_id text not null,
    title text not null,
    is_system boolean not null default false,
    items_json jsonb not null default '[]'::jsonb,
    created_at_ms bigint not null default 0,
    last_played_at_ms bigint not null default 0,
    is_deleted boolean not null default false,
    client_updated_at_ms bigint not null default 0,
    updated_at timestamptz not null default now(),
    primary key (user_id, profile_id, playlist_id)
);

create table if not exists public.user_addons (
    user_id uuid not null references auth.users(id) on delete cascade,
    manifest_url text not null,
    addon_type text not null default 'stremio',
    name text,
    is_deleted boolean not null default false,
    client_updated_at_ms bigint not null default 0,
    updated_at timestamptz not null default now(),
    primary key (user_id, manifest_url)
);

create index if not exists playback_history_user_updated_idx
    on public.playback_history (user_id, updated_at);
create index if not exists watchlist_user_updated_idx
    on public.watchlist (user_id, updated_at);
create index if not exists user_playlists_user_updated_idx
    on public.user_playlists (user_id, updated_at);
create index if not exists user_addons_user_updated_idx
    on public.user_addons (user_id, updated_at);

create or replace function public.set_cloud_sync_updated_at()
returns trigger
language plpgsql
set search_path = public
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists profiles_set_updated_at on public.profiles;
create trigger profiles_set_updated_at before update on public.profiles
for each row execute function public.set_cloud_sync_updated_at();

drop trigger if exists user_settings_set_updated_at on public.user_settings;
create trigger user_settings_set_updated_at before update on public.user_settings
for each row execute function public.set_cloud_sync_updated_at();

drop trigger if exists playback_history_set_updated_at on public.playback_history;
create trigger playback_history_set_updated_at before update on public.playback_history
for each row execute function public.set_cloud_sync_updated_at();

drop trigger if exists watchlist_set_updated_at on public.watchlist;
create trigger watchlist_set_updated_at before update on public.watchlist
for each row execute function public.set_cloud_sync_updated_at();

drop trigger if exists user_playlists_set_updated_at on public.user_playlists;
create trigger user_playlists_set_updated_at before update on public.user_playlists
for each row execute function public.set_cloud_sync_updated_at();

drop trigger if exists user_addons_set_updated_at on public.user_addons;
create trigger user_addons_set_updated_at before update on public.user_addons
for each row execute function public.set_cloud_sync_updated_at();

-- Merge each settings key independently, preferring the newest client timestamp.
create or replace function public.merge_user_settings(p_incoming_settings jsonb)
returns void
language plpgsql
set search_path = public
as $$
declare
    v_user_id uuid := auth.uid();
    v_existing jsonb;
    v_merged jsonb;
    v_entry record;
    v_incoming_ts bigint;
    v_existing_ts bigint;
begin
    if v_user_id is null then
        raise exception 'Authentication required';
    end if;

    insert into public.user_settings (user_id, settings_json)
    values (v_user_id, '{}'::jsonb)
    on conflict (user_id) do nothing;

    select settings_json into v_existing
    from public.user_settings
    where user_id = v_user_id
    for update;

    v_merged := coalesce(v_existing, '{}'::jsonb);

    for v_entry in
        select key, value from jsonb_each(coalesce(p_incoming_settings, '{}'::jsonb))
    loop
        if jsonb_typeof(v_entry.value) <> 'object' then
            continue;
        end if;

        v_incoming_ts := coalesce((v_entry.value ->> 'ts')::bigint, 0);
        v_existing_ts := coalesce((v_merged -> v_entry.key ->> 'ts')::bigint, -1);

        if v_incoming_ts >= v_existing_ts then
            v_merged := v_merged || jsonb_build_object(v_entry.key, v_entry.value);
        end if;
    end loop;

    update public.user_settings
    set settings_json = v_merged
    where user_id = v_user_id;
end;
$$;

-- Enforce per-account isolation for every table exposed to the mobile client.
do $$
declare
    v_table text;
begin
    foreach v_table in array array[
        'user_accounts',
        'profiles',
        'user_settings',
        'playback_history',
        'watchlist',
        'user_playlists',
        'user_addons'
    ]
    loop
        execute format('alter table public.%I enable row level security', v_table);
        execute format('drop policy if exists cloud_sync_owner_access on public.%I', v_table);
        execute format(
            'create policy cloud_sync_owner_access on public.%I for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid())',
            v_table
        );
        execute format('grant select, insert, update, delete on public.%I to authenticated', v_table);
    end loop;
end;
$$;

revoke all on function public.merge_user_settings(jsonb) from public;
grant execute on function public.merge_user_settings(jsonb) to authenticated;
