-- Private custom streams and account/site links. Never store credentials here.
create table if not exists public.custom_stream_sources (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 name text not null,
 stream_url text not null,
 notes text not null default '',
 is_deleted boolean not null default false,
 client_updated_at_ms bigint not null default 0,
 updated_at timestamptz not null default now(),
 constraint custom_stream_sources_http_url check (stream_url ~* '^https?://')
);
create table if not exists public.custom_account_links (
 id uuid primary key default gen_random_uuid(),
 user_id uuid not null references auth.users(id) on delete cascade,
 service_name text not null,
 links_json jsonb not null default '[]'::jsonb,
 comments text not null default '',
 is_deleted boolean not null default false,
 client_updated_at_ms bigint not null default 0,
 updated_at timestamptz not null default now(),
 constraint custom_account_links_links_array check (jsonb_typeof(links_json) = 'array')
);
create index if not exists custom_stream_sources_user_updated_idx on public.custom_stream_sources(user_id,updated_at);
create index if not exists custom_account_links_user_updated_idx on public.custom_account_links(user_id,updated_at);
drop trigger if exists custom_stream_sources_set_updated_at on public.custom_stream_sources;
create trigger custom_stream_sources_set_updated_at before update on public.custom_stream_sources for each row execute function public.set_cloud_sync_updated_at();
drop trigger if exists custom_account_links_set_updated_at on public.custom_account_links;
create trigger custom_account_links_set_updated_at before update on public.custom_account_links for each row execute function public.set_cloud_sync_updated_at();
alter table public.custom_stream_sources enable row level security;
alter table public.custom_account_links enable row level security;
drop policy if exists custom_stream_sources_owner_access on public.custom_stream_sources;
create policy custom_stream_sources_owner_access on public.custom_stream_sources for all to authenticated using(user_id=auth.uid()) with check(user_id=auth.uid());
drop policy if exists custom_account_links_owner_access on public.custom_account_links;
create policy custom_account_links_owner_access on public.custom_account_links for all to authenticated using(user_id=auth.uid()) with check(user_id=auth.uid());
grant select,insert,update,delete on public.custom_stream_sources to authenticated;
grant select,insert,update,delete on public.custom_account_links to authenticated;
