-- Phase 3: billing, payment records, association settings, penalties and audit.
-- Requires Phase 1 and Phase 2 migrations.
create table if not exists public.rate_plans (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  name text not null,
  version integer not null default 1 check (version > 0),
  rate_per_cubic_meter numeric(12,2) not null check (rate_per_cubic_meter >= 0),
  minimum_charge numeric(12,2) not null default 0 check (minimum_charge >= 0),
  maintenance_fee numeric(12,2) not null default 0 check (maintenance_fee >= 0),
  is_active boolean not null default true,
  unique (association_id, id)
);

create table if not exists public.bills (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  billing_period_id uuid not null,
  meter_reading_id uuid not null,
  rate_plan_id uuid not null,
  rate_snapshot jsonb not null,
  total_amount numeric(14,2) not null check (total_amount >= 0),
  issued_at timestamptz not null default now(),
  due_at timestamptz not null,
  status text not null default 'issued',
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict,
  foreign key (association_id, billing_period_id)
    references public.billing_periods(association_id, id) on delete restrict,
  foreign key (association_id, meter_reading_id)
    references public.meter_readings(association_id, id) on delete restrict,
  foreign key (association_id, rate_plan_id)
    references public.rate_plans(association_id, id) on delete restrict,
  unique (association_id, consumer_id, billing_period_id),
  unique (association_id, id)
);

create table if not exists public.bill_items (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null,
  bill_id uuid not null,
  description text not null,
  quantity numeric(14,3) not null default 1 check (quantity >= 0),
  unit_price numeric(14,2) not null check (unit_price >= 0),
  amount numeric(14,2) not null check (amount >= 0),
  foreign key (association_id, bill_id)
    references public.bills(association_id, id) on delete restrict
);

create table if not exists public.association_payment_settings (
  association_id uuid primary key references public.associations(id) on delete restrict,
  gcash_number text,
  maya_number text,
  updated_by_user_id uuid references public.user_profiles(id) on delete restrict,
  updated_at timestamptz not null default now(),
  check (gcash_number is null or length(trim(gcash_number)) >= 7),
  check (maya_number is null or length(trim(maya_number)) >= 7)
);

create table if not exists public.association_billing_settings (
  association_id uuid primary key references public.associations(id) on delete restrict,
  grace_period_days integer not null default 0 check (grace_period_days >= 0),
  penalty_type text not null default 'flat' check (penalty_type in ('flat','percentage')),
  penalty_value numeric(12,2) not null default 0 check (penalty_value >= 0),
  updated_by_user_id uuid references public.user_profiles(id) on delete restrict,
  updated_at timestamptz not null default now()
);

create table if not exists public.payments (
  id uuid primary key default gen_random_uuid(),
  client_transaction_id uuid not null unique default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  recorded_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
  amount numeric(14,2) not null check (amount > 0),
  method text not null check (method in ('cash','gcash','maya')),
  status text not null default 'pending'
    check (status in ('pending','verified','rejected','voided')),
  transaction_reference text,
  proof_storage_path text,
  verified_by_user_id uuid references public.user_profiles(id) on delete restrict,
  verified_at timestamptz,
  verification_note text,
  target_bill_id uuid,
  device_captured_at timestamptz,
  received_at timestamptz not null default now(),
  foreign key (association_id, consumer_id)
    references public.consumers(association_id, id) on delete restrict,
  foreign key (association_id, target_bill_id)
    references public.bills(association_id, id) on delete restrict,
  unique (association_id, id)
);

create table if not exists public.payment_allocations (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null,
  payment_id uuid not null,
  bill_id uuid not null,
  amount_applied numeric(14,2) not null check (amount_applied > 0),
  foreign key (association_id, payment_id)
    references public.payments(association_id, id) on delete restrict,
  foreign key (association_id, bill_id)
    references public.bills(association_id, id) on delete restrict
);

create table if not exists public.bill_penalties (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null,
  bill_id uuid not null,
  amount numeric(14,2) not null check (amount > 0),
  penalty_type text not null check (penalty_type in ('automatic','manual')),
  description text not null,
  days_overdue integer check (days_overdue is null or days_overdue >= 0),
  created_by_user_id uuid references public.user_profiles(id) on delete restrict,
  created_at timestamptz not null default now(),
  foreign key (association_id, bill_id)
    references public.bills(association_id, id) on delete restrict
);
create unique index if not exists bill_one_automatic_penalty_uq
  on public.bill_penalties(bill_id) where penalty_type = 'automatic';

create table if not exists public.audit_logs (
  id uuid primary key default gen_random_uuid(),
  association_id uuid references public.associations(id) on delete restrict,
  actor_user_id uuid references public.user_profiles(id) on delete restrict,
  action text not null,
  entity_type text not null,
  entity_id text not null,
  change_summary text,
  occurred_at timestamptz not null default now()
);

-- All billing/payment tables are tenant-scoped. Reads only until write workflows
-- enforce cash-vs-electronic payment permissions, verification, and allocations.
do $$
declare t text;
begin
  foreach t in array array[
    'rate_plans','bills','bill_items','association_payment_settings',
    'association_billing_settings','payments','payment_allocations',
    'bill_penalties','audit_logs'
  ] loop
    execute format('alter table public.%I enable row level security', t);
    execute format(
      'create policy %I on public.%I for select to authenticated using (public.is_association_member(association_id) or public.has_platform_role())',
      t || '_tenant_read', t
    );
    execute format('grant select on public.%I to authenticated', t);
  end loop;
end $$;
