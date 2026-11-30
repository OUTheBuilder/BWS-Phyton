-- Phase 23: daily automatic overdue penalty processing using Supabase pg_cron.
-- Runs as the database scheduler, not from an Android client.
create extension if not exists pg_cron with schema pg_catalog;

create or replace function public.run_daily_overdue_processing()
returns jsonb
language plpgsql
security definer
set search_path=public,auth,pg_catalog
as $$
declare
 v_association record;
 v_result jsonb;
 v_total integer:=0;
 v_associations integer:=0;
begin
 -- This function is callable only by the database owner/scheduler.
 if current_user not in ('postgres','supabase_admin') then
  raise exception 'Database scheduler context required' using errcode='42501';
 end if;

 -- apply_overdue_penalties uses the service-role claim to distinguish the trusted
 -- scheduled invocation from authenticated users with penalty.manage.
 perform set_config('request.jwt.claim.role','service_role',true);
 perform set_config('request.jwt.claims','{"role":"service_role"}',true);

 for v_association in
  select id from public.associations where is_active order by id
 loop
  v_result:=public.apply_overdue_penalties(v_association.id);
  v_total:=v_total+coalesce((v_result->>'penalties_created')::integer,0);
  v_associations:=v_associations+1;
 end loop;

 return jsonb_build_object('associations_processed',v_associations,
  'penalties_created',v_total,'executed_at',now());
end $$;

revoke all on function public.run_daily_overdue_processing() from public,anon,authenticated;
grant execute on function public.run_daily_overdue_processing() to postgres;

do $$
begin
 if exists(select 1 from cron.job where jobname='bws-daily-overdue-processing') then
  perform cron.unschedule('bws-daily-overdue-processing');
 end if;
 perform cron.schedule(
  'bws-daily-overdue-processing',
  '15 1 * * *',
  'select public.run_daily_overdue_processing();'
 );
end $$;
