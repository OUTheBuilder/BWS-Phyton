-- Phase 50: combine the two permissive consumer SELECT policies.
-- PostgreSQL ORs permissive policies for the same role/action; expressing that
-- same OR in one policy preserves access while avoiding repeated policy evaluation.

drop policy if exists consumers_consumer_self_read on public.consumers;
drop policy if exists consumers_tenant_read on public.consumers;

create policy consumers_read_access
on public.consumers
for select
to authenticated
using (
 exists(
  select 1
  from public.user_profiles p
  where p.id=(select auth.uid())
   and p.consumer_id=consumers.id
   and p.is_active
 )
 or public.is_association_member(association_id)
 or public.has_platform_role()
);
