-- Phase 59: generate one reading task per due association schedule and calendar date.
create table if not exists public.association_reading_schedule_runs (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 schedule_id uuid not null,
 scheduled_for date not null,
 reading_request_id uuid not null references public.reading_requests(id) on delete restrict,
 created_at timestamptz not null default now(),
 foreign key (association_id,schedule_id)
   references public.association_reading_schedules(association_id,id) on delete restrict,
 unique(schedule_id,scheduled_for)
);
alter table public.association_reading_schedule_runs enable row level security;
revoke all on public.association_reading_schedule_runs from public, anon, authenticated;

create or replace function public.run_due_association_reading_schedules()
returns jsonb
language plpgsql
security definer
set search_path = public, auth, pg_catalog
as $function$
declare
 v_schedule public.association_reading_schedules%rowtype;
 v_request uuid;
 v_created integer := 0;
 v_last_day integer;
begin
 if session_user not in ('postgres','supabase_admin') then
   raise exception 'Database scheduler context required' using errcode='42501';
 end if;

 v_last_day := extract(day from (date_trunc('month',current_date) + interval '1 month - 1 day'))::integer;

 for v_schedule in
   select s.*
   from public.association_reading_schedules s
   where s.is_active
     and s.starts_on <= current_date
     and (
       (s.day_of_month is not null and extract(day from current_date)::integer = least(s.day_of_month,v_last_day))
       or
       (s.interval_days is not null
        and mod((current_date - s.starts_on),s.interval_days) = 0)
     )
   order by s.association_id,s.id
   for update
 loop
   if exists (
     select 1 from public.association_reading_schedule_runs r
     where r.schedule_id=v_schedule.id and r.scheduled_for=current_date
   ) then
     continue;
   end if;

   insert into public.reading_requests(
     association_id,consumer_id,requested_by_user_id,task_description,status
   ) values (
     v_schedule.association_id,null,v_schedule.created_by_user_id,
     'Scheduled meter reading: '||v_schedule.schedule_name,'OPEN'
   ) returning id into v_request;

   insert into public.association_reading_schedule_runs(
     association_id,schedule_id,scheduled_for,reading_request_id
   ) values(v_schedule.association_id,v_schedule.id,current_date,v_request)
   on conflict(schedule_id,scheduled_for) do nothing;

   if not found then
     delete from public.reading_requests where id=v_request;
     continue;
   end if;

   insert into public.user_notifications(
     association_id,recipient_user_id,title,body,notification_type,
     related_entity_type,related_entity_id,created_by_user_id
   )
   select distinct v_schedule.association_id,m.user_id,'Scheduled meter reading',
     'A reading task is due: '||v_schedule.schedule_name,
     'meter_reading_request','reading_request',v_request,v_schedule.created_by_user_id
   from public.association_memberships m
   join public.user_profiles p on p.id=m.user_id and p.is_active
   join public.user_role_assignments ura on ura.user_id=m.user_id
   join public.roles r on r.id=ura.role_id and r.scope='association'
     and r.association_id=v_schedule.association_id
   join public.role_permissions rp on rp.role_id=r.id
   join public.permissions perm on perm.id=rp.permission_id
     and perm.code='meter.reading.submit'
   where m.association_id=v_schedule.association_id and m.is_active;

   insert into public.audit_logs(
     association_id,actor_user_id,action,entity_type,entity_id,change_summary
   ) values(
     v_schedule.association_id,v_schedule.created_by_user_id,
     'reading.schedule.task.generated','reading_request',v_request::text,
     'Generated scheduled reading task for '||current_date::text
   );
   v_created := v_created + 1;
 end loop;

 return jsonb_build_object('tasks_created',v_created,'scheduled_for',current_date);
end;
$function$;

revoke all on function public.run_due_association_reading_schedules() from public, anon, authenticated;
grant execute on function public.run_due_association_reading_schedules() to postgres;

do $schedule$
declare v_job_id bigint;
begin
 select jobid into v_job_id from cron.job
 where jobname='bws-reading-schedule-task-generation';
 if v_job_id is not null then perform cron.unschedule(v_job_id); end if;
 perform cron.schedule(
   'bws-reading-schedule-task-generation',
   '5 16 * * *',
   'select public.run_due_association_reading_schedules();'
 );
end
$schedule$;
