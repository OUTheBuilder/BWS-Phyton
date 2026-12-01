-- Phase 34: define the append-only audit log used by privileged workflows.
create table if not exists public.audit_logs (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  actor_user_id uuid not null references public.user_profiles(id) on delete restrict,
  action text not null,
  entity_type text not null,
  entity_id text not null,
  change_summary text not null,
  created_at timestamptz not null default now()
);

create index if not exists audit_logs_association_created_idx
  on public.audit_logs(association_id, created_at desc);
create index if not exists audit_logs_actor_created_idx
  on public.audit_logs(actor_user_id, created_at desc);

alter table public.audit_logs enable row level security;

drop policy if exists audit_logs_read_authorized on public.audit_logs;
create policy audit_logs_read_authorized on public.audit_logs
for select to authenticated
using (public.has_association_permission(association_id, 'audit.read'));

-- Client sessions may read authorized audit entries but cannot forge, alter, or erase them.
revoke all on public.audit_logs from anon, authenticated;
grant select on public.audit_logs to authenticated;
