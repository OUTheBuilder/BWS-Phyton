-- Phase 2: consumer and meter-reading domain tables.
-- Requires Phase 1 foundation migration.
create table if not exists public.consumers (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  account_number text not null,
  first_name text not null,
  middle_name text,
  last_name text not null,
  address text not null,
  sitio_purok text,
  contact_number text,
  messenger_account text,
  status text not null default 'active',
  show_meter_photo boolean not null default false,
  selfie_storage_path text,
  selfie_uploaded_by uuid references public.user_profiles(id) on delete restrict,
  selfie_uploaded_at timestamptz,
  created_at timestamptz not null default now(),
  unique (association_id, account_number),
  unique (association_id, id)
);
create index if not exists consumers_association_name_idx
  on public.consumers(association_id, last_name, first_name);

-- Link consumer login profile to exactly one consumer after consumer row exists.
alter table public.user_profiles
  add constraint user_profiles_consumer_fk
  foreign key (consumer_id) references public.consumers(id) on delete restrict;

create table if not exists public.water_meters (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  installed_at timestamptz not null,
  removed_at timestamptz,
  initial_reading numeric(14,3) not null default 0 check (initial_reading >= 0),
  final_reading numeric(14,3),
  replacement_reason text,
  is_current boolean not null default true,
  constraint water_meters_consumer_same_association_fk
    foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict
);
create unique index if not exists water_meters_one_current_per_consumer
  on public.water_meters(association_id, consumer_id) where is_current;

create table if not exists public.billing_periods (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  period_code text not null,
  starts_on date not null,
  ends_on date not null,
  status text not null default 'open',
  check (ends_on >= starts_on),
  unique (association_id, period_code),
  unique (association_id, id)
);

create table if not exists public.reading_devices (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  user_id uuid not null references public.user_profiles(id) on delete restrict,
  device_key text not null,
  device_name text not null,
  status text not null default 'pending',
  created_at timestamptz not null default now(),
  authorized_at timestamptz,
  authorized_by_user_id uuid references public.user_profiles(id) on delete restrict,
  last_seen_at timestamptz,
  unique (association_id, device_key),
  unique (association_id, id)
);

create table if not exists public.meter_readings (
  id uuid primary key default gen_random_uuid(),
  client_transaction_id uuid not null unique default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  billing_period_id uuid not null,
  meter_reader_user_id uuid not null references public.user_profiles(id) on delete restrict,
  previous_reading numeric(14,3) not null check (previous_reading >= 0),
  current_reading numeric(14,3) not null check (current_reading >= 0),
  device_captured_at timestamptz not null,
  received_at timestamptz not null default now(),
  sync_status text not null default 'synced',
  meter_photo_storage_path text,
  comment text,
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict,
  foreign key (association_id, billing_period_id)
    references public.billing_periods(association_id, id) on delete restrict,
  unique (association_id, consumer_id, billing_period_id),
  unique (association_id, id)
);

create table if not exists public.reading_submissions (
  id uuid primary key default gen_random_uuid(),
  client_submission_id uuid not null unique,
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  billing_period_id uuid not null,
  meter_reader_user_id uuid not null references public.user_profiles(id) on delete restrict,
  device_id uuid,
  previous_reading numeric(14,3) not null check (previous_reading >= 0),
  current_reading numeric(14,3) not null check (current_reading >= 0),
  device_captured_at timestamptz not null,
  received_at timestamptz not null default now(),
  status text not null default 'PENDING',
  linked_reading_id uuid,
  initial_current_reading numeric(14,3),
  local_edit_history jsonb,
  photo_storage_path text,
  comment text,
  resolution_note text,
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict,
  foreign key (association_id, billing_period_id)
    references public.billing_periods(association_id, id) on delete restrict,
  foreign key (association_id, device_id)
    references public.reading_devices(association_id, id) on delete restrict,
  foreign key (association_id, linked_reading_id)
    references public.meter_readings(association_id, id) on delete restrict
);

create table if not exists public.reading_corrections (
  id uuid primary key default gen_random_uuid(),
  client_correction_id uuid unique,
  association_id uuid not null references public.associations(id) on delete restrict,
  reading_id uuid not null,
  requested_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
  reviewed_by_user_id uuid references public.user_profiles(id) on delete restrict,
  old_value numeric(14,3) not null,
  new_value numeric(14,3) not null,
  reason text not null,
  edit_number integer not null check (edit_number > 0),
  requires_approval boolean not null default false,
  status text not null default 'APPLIED',
  device_captured_at timestamptz,
  requested_at timestamptz not null default now(),
  reviewed_at timestamptz,
  applied_at timestamptz,
  foreign key (association_id, reading_id)
    references public.meter_readings(association_id, id) on delete restrict
);

create table if not exists public.reading_sync_events (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  submission_id uuid references public.reading_submissions(id) on delete restrict,
  actor_user_id uuid not null references public.user_profiles(id) on delete restrict,
  event_type text not null,
  details text,
  occurred_at timestamptz not null default now()
);

create table if not exists public.reading_requests (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid,
  requested_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
  task_description text not null,
  status text not null default 'OPEN',
  requested_at timestamptz not null default now(),
  completed_at timestamptz,
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict
);

create table if not exists public.reader_consumer_assignments (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  reader_user_id uuid not null references public.user_profiles(id) on delete restrict,
  consumer_id uuid not null,
  assigned_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
  created_at timestamptz not null default now(),
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict,
  unique (association_id, reader_user_id, consumer_id)
);

-- RLS: all operational rows are tenant-scoped. Phase 2 grants read access only;
-- write operations will be exposed through validated RPC/Edge Function workflows.
do $$
declare t text;
begin
  foreach t in array array[
    'consumers','water_meters','billing_periods','reading_devices',
    'meter_readings','reading_submissions','reading_corrections',
    'reading_sync_events','reading_requests','reader_consumer_assignments'
  ] loop
    execute format('alter table public.%I enable row level security', t);
    execute format(
      'create policy %I on public.%I for select to authenticated using (public.is_association_member(association_id) or public.has_platform_role())',
      t || '_tenant_read', t
    );
    execute format('grant select on public.%I to authenticated', t);
  end loop;
end $$;

-- Consumer accounts can only see their own consumer row. This additional policy
-- is intentionally narrow; staff access continues through association membership.
create policy consumers_consumer_self_read on public.consumers
for select to authenticated
using (
  exists (
    select 1 from public.user_profiles p
    where p.id = auth.uid() and p.consumer_id = consumers.id and p.is_active
  )
);
