-- Phase 12: configurable reading schedules, reader routes and treasurer reading requests.
insert into public.permissions(code,description) values
 ('reading.schedule.manage','Configure association meter-reading schedules'),
 ('reading.request','Request meter readings for an association'),
 ('reading.assignment.manage','Assign consumers and arrange meter-reader routes')
on conflict(code) do nothing;

create table if not exists public.association_reading_schedules (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null references public.associations(id) on delete restrict,
 schedule_name text not null,
 day_of_month integer check(day_of_month between 1 and 31),
 interval_days integer check(interval_days is null or interval_days between 1 and 366),
 starts_on date not null,
 is_active boolean not null default true,
 created_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
 updated_at timestamptz not null default now(),
 check((day_of_month is not null) <> (interval_days is not null)),
 unique(association_id,id)
);

alter table public.reader_consumer_assignments
 add column if not exists route_order integer not null default 0;

create index if not exists reader_route_order_idx
 on public.reader_consumer_assignments(association_id,reader_user_id,route_order,created_at);
create index if not exists reading_requests_open_idx
 on public.reading_requests(association_id,status,requested_at desc);

alter table public.association_reading_schedules enable row level security;
create policy reading_schedules_tenant_read on public.association_reading_schedules
 for select to authenticated using(public.is_association_member(association_id) or public.has_platform_role());
grant select on public.association_reading_schedules to authenticated;

create or replace function public.save_association_reading_schedule(
 p_association_id uuid,p_schedule_name text,p_day_of_month integer,p_interval_days integer,p_starts_on date
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_id uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'reading.schedule.manage') then
  raise exception 'Not authorized to manage reading schedules' using errcode='42501'; end if;
 if length(trim(coalesce(p_schedule_name,''))) not between 1 and 100 or p_starts_on is null or
   ((p_day_of_month is null)=(p_interval_days is null)) or
   (p_day_of_month is not null and p_day_of_month not between 1 and 31) or
   (p_interval_days is not null and p_interval_days not between 1 and 366) then
  raise exception 'Provide a valid monthly day or interval schedule' using errcode='22023'; end if;
 update public.association_reading_schedules set is_active=false,updated_at=now()
 where association_id=p_association_id and is_active;
 insert into public.association_reading_schedules(association_id,schedule_name,day_of_month,
  interval_days,starts_on,created_by_user_id)
 values(p_association_id,trim(p_schedule_name),p_day_of_month,p_interval_days,p_starts_on,v_actor)
 returning id into v_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'reading.schedule.updated','reading_schedule',v_id::text,trim(p_schedule_name));
 return v_id;
end $$;

create or replace function public.assign_reader_consumer_route(
 p_association_id uuid,p_reader_user_id uuid,p_consumer_ids uuid[]
) returns integer language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_consumer uuid; v_order integer:=0; v_count integer:=0;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'reading.assignment.manage') then
  raise exception 'Not authorized to assign reading routes' using errcode='42501'; end if;
 if not exists(select 1 from public.association_memberships m join public.user_profiles p on p.id=m.user_id
  where m.association_id=p_association_id and m.user_id=p_reader_user_id and m.is_active and p.is_active) then
  raise exception 'Reader is not an active member of this association' using errcode='22023'; end if;
 if coalesce(array_length(p_consumer_ids,1),0)>5000 then raise exception 'Route is too large' using errcode='22023'; end if;
 delete from public.reader_consumer_assignments where association_id=p_association_id and reader_user_id=p_reader_user_id;
 foreach v_consumer in array coalesce(p_consumer_ids,'{}'::uuid[]) loop
  v_order:=v_order+1;
  if not exists(select 1 from public.consumers where id=v_consumer and association_id=p_association_id and status='active') then
   raise exception 'Consumer % is not active in this association',v_consumer using errcode='22023'; end if;
  insert into public.reader_consumer_assignments(association_id,reader_user_id,consumer_id,assigned_by_user_id,route_order)
  values(p_association_id,p_reader_user_id,v_consumer,v_actor,v_order);
  v_count:=v_count+1;
 end loop;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'reading.route.assigned','user',p_reader_user_id::text,
  format('Assigned %s consumers in route order',v_count));
 return v_count;
end $$;

create or replace function public.create_meter_reading_request(
 p_association_id uuid,p_consumer_id uuid,p_task_description text
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_request uuid; v_consumer_name text;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'reading.request') then
  raise exception 'Not authorized to request meter readings' using errcode='42501'; end if;
 if length(trim(coalesce(p_task_description,''))) not between 1 and 500 then
  raise exception 'Task description is required' using errcode='22023'; end if;
 if p_consumer_id is not null and not exists(select 1 from public.consumers
  where id=p_consumer_id and association_id=p_association_id and status='active') then
  raise exception 'Consumer does not belong to this association' using errcode='22023'; end if;
 insert into public.reading_requests(association_id,consumer_id,requested_by_user_id,task_description)
 values(p_association_id,p_consumer_id,v_actor,trim(p_task_description)) returning id into v_request;
 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
  related_entity_type,related_entity_id,created_by_user_id)
 select p_association_id,m.user_id,'Meter reading requested',trim(p_task_description),
  'meter_reading_request','reading_request',v_request,v_actor
 from public.association_memberships m
 join public.user_profiles p on p.id=m.user_id
 join public.user_role_assignments ura on ura.user_id=m.user_id
 join public.roles r on r.id=ura.role_id and r.scope='association' and r.association_id=p_association_id
 join public.role_permissions rp on rp.role_id=r.id
 join public.permissions perm on perm.id=rp.permission_id and perm.code='meter.reading.submit'
 where m.association_id=p_association_id and m.is_active and p.is_active;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'reading.request.created','reading_request',v_request::text,trim(p_task_description));
 return v_request;
end $$;

create or replace function public.complete_meter_reading_request(p_request_id uuid,p_note text default null)
returns void language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_req public.reading_requests%rowtype;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_req from public.reading_requests where id=p_request_id for update;
 if not found or not public.has_association_permission(v_req.association_id,'meter.reading.submit') then
  raise exception 'Not authorized to complete this reading request' using errcode='42501'; end if;
 if v_req.status<>'OPEN' then raise exception 'Reading request is not open' using errcode='22023'; end if;
 update public.reading_requests set status='COMPLETED',completed_at=now() where id=p_request_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_req.association_id,v_actor,'reading.request.completed','reading_request',p_request_id::text,coalesce(p_note,''));
end $$;

revoke all on function public.save_association_reading_schedule(uuid,text,integer,integer,date) from public;
revoke all on function public.assign_reader_consumer_route(uuid,uuid,uuid[]) from public;
revoke all on function public.create_meter_reading_request(uuid,uuid,text) from public;
revoke all on function public.complete_meter_reading_request(uuid,text) from public;
grant execute on function public.save_association_reading_schedule(uuid,text,integer,integer,date) to authenticated;
grant execute on function public.assign_reader_consumer_route(uuid,uuid,uuid[]) to authenticated;
grant execute on function public.create_meter_reading_request(uuid,uuid,text) to authenticated;
grant execute on function public.complete_meter_reading_request(uuid,text) to authenticated;
