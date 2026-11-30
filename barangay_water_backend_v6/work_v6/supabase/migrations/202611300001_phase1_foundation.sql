-- Barangay Water System: Supabase Phase 1 foundation
-- Apply in Supabase SQL Editor after reviewing this file.
-- Authentication identities live in auth.users; never store passwords in public tables.

create extension if not exists pgcrypto;

create table if not exists public.barangays (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  municipality text not null,
  province text not null,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.associations (
  id uuid primary key default gen_random_uuid(),
  barangay_id uuid not null references public.barangays(id) on delete restrict,
  name text not null,
  address text,
  contact_number text,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);
create index if not exists associations_barangay_id_idx on public.associations(barangay_id);

-- One profile per Supabase Auth identity. The profile is not a credential store.
create table if not exists public.user_profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text unique,
  first_name text not null,
  middle_name text,
  last_name text not null,
  account_type text not null default 'staff'
    check (account_type in ('staff','consumer','platform_admin')),
  consumer_id uuid,
  is_active boolean not null default true,
  must_change_password boolean not null default true,
  created_at timestamptz not null default now()
);

-- A user can be explicitly authorized in multiple associations.
create table if not exists public.association_memberships (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.user_profiles(id) on delete cascade,
  association_id uuid not null references public.associations(id) on delete restrict,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  unique(user_id, association_id)
);
create index if not exists association_memberships_association_idx
  on public.association_memberships(association_id);

create table if not exists public.roles (
  id uuid primary key default gen_random_uuid(),
  scope text not null check (scope in ('platform','barangay','association')),
  barangay_id uuid references public.barangays(id) on delete cascade,
  association_id uuid references public.associations(id) on delete cascade,
  name text not null,
  check (
    (scope = 'platform' and barangay_id is null and association_id is null) or
    (scope = 'barangay' and barangay_id is not null and association_id is null) or
    (scope = 'association' and barangay_id is not null and association_id is not null)
  )
);
create unique index if not exists roles_association_name_uq
  on public.roles(association_id, name) where scope = 'association';
create unique index if not exists roles_barangay_name_uq
  on public.roles(barangay_id, name) where scope = 'barangay';
create unique index if not exists roles_platform_name_uq
  on public.roles(name) where scope = 'platform';

create table if not exists public.permissions (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  description text not null
);
create table if not exists public.user_role_assignments (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.user_profiles(id) on delete cascade,
  role_id uuid not null references public.roles(id) on delete cascade,
  unique(user_id, role_id)
);
create table if not exists public.role_permissions (
  id uuid primary key default gen_random_uuid(),
  role_id uuid not null references public.roles(id) on delete cascade,
  permission_id uuid not null references public.permissions(id) on delete cascade,
  unique(role_id, permission_id)
);

-- Security-definer helpers avoid recursive RLS policy evaluation.
create or replace function public.is_association_member(target_association uuid)
returns boolean
language sql stable security definer
set search_path = public, auth
as $$
  select exists (
    select 1 from public.association_memberships m
    join public.user_profiles p on p.id = m.user_id
    where m.user_id = auth.uid()
      and m.association_id = target_association
      and m.is_active and p.is_active
  );
$$;

create or replace function public.has_platform_role()
returns boolean
language sql stable security definer
set search_path = public, auth
as $$
  select exists (
    select 1
    from public.user_role_assignments ura
    join public.roles r on r.id = ura.role_id
    join public.user_profiles p on p.id = ura.user_id
    where ura.user_id = auth.uid()
      and r.scope = 'platform' and p.is_active
  );
$$;

create or replace function public.has_association_permission(
  target_association uuid, required_permission text
)
returns boolean
language sql stable security definer
set search_path = public, auth
as $$
  select public.has_platform_role() or exists (
    select 1
    from public.association_memberships m
    join public.user_role_assignments ura on ura.user_id = m.user_id
    join public.roles r on r.id = ura.role_id
    join public.role_permissions rp on rp.role_id = r.id
    join public.permissions perm on perm.id = rp.permission_id
    join public.user_profiles p on p.id = m.user_id
    where m.user_id = auth.uid()
      and m.association_id = target_association
      and m.is_active and p.is_active
      and r.scope = 'association'
      and r.association_id = target_association
      and perm.code = required_permission
  );
$$;

alter table public.barangays enable row level security;
alter table public.associations enable row level security;
alter table public.user_profiles enable row level security;
alter table public.association_memberships enable row level security;
alter table public.roles enable row level security;
alter table public.permissions enable row level security;
alter table public.user_role_assignments enable row level security;
alter table public.role_permissions enable row level security;

-- Authenticated users may read only organization records relevant to their active membership.
create policy barangays_read_member on public.barangays
for select to authenticated
using (
  public.has_platform_role() or exists (
    select 1 from public.associations a
    where a.barangay_id = barangays.id
      and public.is_association_member(a.id)
  )
);

create policy associations_read_member on public.associations
for select to authenticated
using (public.has_platform_role() or public.is_association_member(id));

-- Users can read their own profile; platform administrators may read all profiles.
create policy profiles_read_self on public.user_profiles
for select to authenticated
using (id = auth.uid() or public.has_platform_role());

create policy memberships_read_self on public.association_memberships
for select to authenticated
using (user_id = auth.uid() or public.has_platform_role());

create policy roles_read_scope on public.roles
for select to authenticated
using (
  public.has_platform_role()
  or (scope = 'association' and public.is_association_member(association_id))
  or (scope = 'barangay' and exists (
    select 1 from public.associations a
    where a.barangay_id = roles.barangay_id
      and public.is_association_member(a.id)
  ))
);

create policy permissions_read_authenticated on public.permissions
for select to authenticated using (true);

create policy user_roles_read_self on public.user_role_assignments
for select to authenticated
using (user_id = auth.uid() or public.has_platform_role());

create policy role_permissions_read_authenticated on public.role_permissions
for select to authenticated using (true);

-- No client-side INSERT/UPDATE/DELETE policies are intentionally created in Phase 1.
-- Provisioning and privilege changes must be performed by trusted admin workflows
-- (Edge Functions using service role or reviewed SQL admin operations).
-- Never expose the Supabase service-role key in the Android application.

grant usage on schema public to authenticated;
grant select on public.barangays, public.associations, public.user_profiles,
  public.association_memberships, public.roles, public.permissions,
  public.user_role_assignments, public.role_permissions to authenticated;
grant execute on function public.is_association_member(uuid) to authenticated;
grant execute on function public.has_platform_role() to authenticated;
grant execute on function public.has_association_permission(uuid, text) to authenticated;
