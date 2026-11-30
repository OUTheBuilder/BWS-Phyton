-- Phase 9: overdue penalties and approval-controlled disconnection workflow.
insert into public.permissions(code,description) values
 ('penalty.manage','Apply and manage overdue penalties'),
 ('disconnection.request','Request consumer disconnection'),
 ('disconnection.approve','Approve or reject disconnection requests'),
 ('disconnection.execute','Record physical disconnection or reconnection')
on conflict(code) do nothing;

create table if not exists public.disconnection_requests (
  id uuid primary key default gen_random_uuid(),
  association_id uuid not null references public.associations(id) on delete restrict,
  consumer_id uuid not null,
  bill_id uuid,
  requested_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
  requested_at timestamptz not null default now(),
  reason text not null,
  status text not null default 'pending'
    check(status in ('pending','approved','rejected','completed','failed','cancelled')),
  reviewed_by_user_id uuid references public.user_profiles(id) on delete restrict,
  reviewed_at timestamptz,
  review_note text,
  executed_by_user_id uuid references public.user_profiles(id) on delete restrict,
  executed_at timestamptz,
  execution_result text,
  execution_note text,
  foreign key(association_id,consumer_id) references public.consumers(association_id,id) on delete restrict,
  foreign key(association_id,bill_id) references public.bills(association_id,id) on delete restrict,
  unique(association_id,id)
);
create index if not exists disconnection_requests_queue_idx
 on public.disconnection_requests(association_id,status,requested_at);

alter table public.disconnection_requests enable row level security;
create policy disconnection_requests_tenant_read on public.disconnection_requests
 for select to authenticated using(public.is_association_member(association_id) or public.has_platform_role());
grant select on public.disconnection_requests to authenticated;

create or replace function public.apply_overdue_penalties(p_association_id uuid)
returns jsonb language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_settings public.association_billing_settings%rowtype;
 v_bill record;
 v_amount numeric(14,2);
 v_count integer:=0;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'penalty.manage') then
   raise exception 'Not authorized to apply penalties' using errcode='42501';
 end if;
 select * into v_settings from public.association_billing_settings where association_id=p_association_id;
 if not found then raise exception 'Billing settings are not configured' using errcode='22023'; end if;

 for v_bill in
   select b.* from public.bills b
   where b.association_id=p_association_id
    and b.status in ('issued','partially_paid')
    and now() > b.due_at + make_interval(days=>v_settings.grace_period_days)
    and not exists(select 1 from public.bill_penalties p where p.bill_id=b.id and p.penalty_type='automatic')
   order by b.due_at
   for update
 loop
   if v_settings.penalty_type='flat' then
     v_amount:=v_settings.penalty_value;
   else
     v_amount:=round(v_bill.total_amount*v_settings.penalty_value/100,2);
   end if;
   if v_amount>0 then
     insert into public.bill_penalties(association_id,bill_id,amount,penalty_type,description,days_overdue,created_by_user_id)
     values(p_association_id,v_bill.id,v_amount,'automatic','Automatic overdue penalty',
       greatest(0,current_date-v_bill.due_at::date),v_actor)
     on conflict do nothing;
     if found then v_count:=v_count+1; end if;
   end if;
 end loop;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'penalties.automatic.applied','association',p_association_id::text,
   format('Applied %s automatic overdue penalties',v_count));
 return jsonb_build_object('association_id',p_association_id,'penalties_created',v_count);
end;
$$;

create or replace function public.add_manual_bill_penalty(
 p_bill_id uuid,p_amount numeric,p_description text
) returns uuid language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_bill public.bills%rowtype;
 v_penalty uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_amount is null or p_amount<=0 or length(trim(coalesce(p_description,'')))<3 then
   raise exception 'Positive amount and description are required' using errcode='22023';
 end if;
 select * into v_bill from public.bills where id=p_bill_id for update;
 if not found then raise exception 'Bill not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_bill.association_id,'penalty.manage') then
   raise exception 'Not authorized to add penalties' using errcode='42501';
 end if;
 insert into public.bill_penalties(association_id,bill_id,amount,penalty_type,description,created_by_user_id)
 values(v_bill.association_id,p_bill_id,p_amount,'manual',trim(p_description),v_actor)
 returning id into v_penalty;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_bill.association_id,v_actor,'penalty.manual.added','bill',p_bill_id::text,
   format('Manual penalty %s added: %s',p_amount,p_description));
 return v_penalty;
end;
$$;

create or replace function public.request_consumer_disconnection(
 p_association_id uuid,p_consumer_id uuid,p_bill_id uuid,p_reason text
) returns uuid language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_id uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'disconnection.request') then
   raise exception 'Not authorized to request disconnection' using errcode='42501';
 end if;
 if not exists(select 1 from public.consumers where id=p_consumer_id and association_id=p_association_id and status='active') then
   raise exception 'Active consumer not found in association' using errcode='22023';
 end if;
 if p_bill_id is not null and not exists(select 1 from public.bills where id=p_bill_id and association_id=p_association_id and consumer_id=p_consumer_id) then
   raise exception 'Bill does not belong to consumer and association' using errcode='22023';
 end if;
 if length(trim(coalesce(p_reason,'')))<3 then raise exception 'Reason is required' using errcode='22023'; end if;
 insert into public.disconnection_requests(association_id,consumer_id,bill_id,requested_by_user_id,reason)
 values(p_association_id,p_consumer_id,p_bill_id,v_actor,trim(p_reason)) returning id into v_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'disconnection.requested','consumer',p_consumer_id::text,trim(p_reason));
 return v_id;
end;
$$;

create or replace function public.review_disconnection_request(
 p_request_id uuid,p_approve boolean,p_note text
) returns jsonb language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_req public.disconnection_requests%rowtype;
 v_status text;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_req from public.disconnection_requests where id=p_request_id for update;
 if not found then raise exception 'Request not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_req.association_id,'disconnection.approve') then
   raise exception 'Not authorized to approve disconnections' using errcode='42501';
 end if;
 if v_req.status<>'pending' then raise exception 'Request is not pending' using errcode='22023'; end if;
 if v_req.requested_by_user_id=v_actor then raise exception 'Requester cannot approve own request' using errcode='42501'; end if;
 v_status:=case when p_approve then 'approved' else 'rejected' end;
 update public.disconnection_requests set status=v_status,reviewed_by_user_id=v_actor,
   reviewed_at=now(),review_note=p_note where id=p_request_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_req.association_id,v_actor,'disconnection.'||v_status,'disconnection_request',p_request_id::text,coalesce(p_note,''));
 return jsonb_build_object('request_id',p_request_id,'status',v_status,'reviewed_by',v_actor);
end;
$$;

create or replace function public.record_disconnection_execution(
 p_request_id uuid,p_result text,p_note text
) returns jsonb language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_req public.disconnection_requests%rowtype;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_req from public.disconnection_requests where id=p_request_id for update;
 if not found then raise exception 'Request not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_req.association_id,'disconnection.execute') then
   raise exception 'Not authorized to execute disconnection' using errcode='42501';
 end if;
 if v_req.status<>'approved' then raise exception 'Only approved requests can be executed' using errcode='22023'; end if;
 if p_result not in ('disconnected','unable_to_disconnect') then
   raise exception 'Invalid execution result' using errcode='22023';
 end if;
 update public.disconnection_requests set
   status=case when p_result='disconnected' then 'completed' else 'failed' end,
   executed_by_user_id=v_actor,executed_at=now(),execution_result=p_result,execution_note=p_note
 where id=p_request_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_req.association_id,v_actor,'disconnection.execution.recorded','disconnection_request',
   p_request_id::text,p_result||': '||coalesce(p_note,''));
 return jsonb_build_object('request_id',p_request_id,'result',p_result,'recorded_by',v_actor,'recorded_at',now());
end;
$$;

revoke all on function public.apply_overdue_penalties(uuid) from public;
revoke all on function public.add_manual_bill_penalty(uuid,numeric,text) from public;
revoke all on function public.request_consumer_disconnection(uuid,uuid,uuid,text) from public;
revoke all on function public.review_disconnection_request(uuid,boolean,text) from public;
revoke all on function public.record_disconnection_execution(uuid,text,text) from public;
grant execute on function public.apply_overdue_penalties(uuid) to authenticated;
grant execute on function public.add_manual_bill_penalty(uuid,numeric,text) to authenticated;
grant execute on function public.request_consumer_disconnection(uuid,uuid,uuid,text) to authenticated;
grant execute on function public.review_disconnection_request(uuid,boolean,text) to authenticated;
grant execute on function public.record_disconnection_execution(uuid,text,text) to authenticated;
