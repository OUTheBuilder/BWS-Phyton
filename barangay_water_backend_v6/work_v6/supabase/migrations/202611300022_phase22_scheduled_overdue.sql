-- Phase 22: scheduled overdue processing support and overdue account flags.
create or replace function public.apply_overdue_penalties(p_association_id uuid)
returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare
 v_actor uuid:=auth.uid();
 v_service_role boolean:=coalesce(auth.role(),'')='service_role';
 v_settings public.association_billing_settings%rowtype;
 v_bill record;
 v_amount numeric(14,2);
 v_count integer:=0;
begin
 if not v_service_role then
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not public.has_association_permission(p_association_id,'penalty.manage') then
   raise exception 'Not authorized to apply penalties' using errcode='42501';
  end if;
 end if;
 select * into v_settings from public.association_billing_settings where association_id=p_association_id;
 if not found then raise exception 'Billing settings are not configured' using errcode='22023'; end if;
 for v_bill in
  select b.* from public.bills b
  where b.association_id=p_association_id and b.status in ('issued','partially_paid')
   and now()>b.due_at+make_interval(days=>v_settings.grace_period_days)
   and not exists(select 1 from public.bill_penalties p where p.bill_id=b.id and p.penalty_type='automatic')
  order by b.due_at for update
 loop
  if v_settings.penalty_type='flat' then v_amount:=v_settings.penalty_value;
  else v_amount:=round(v_bill.total_amount*v_settings.penalty_value/100,2); end if;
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
  format('Applied %s automatic overdue penalties%s',v_count,case when v_service_role then ' by scheduled service' else '' end));
 return jsonb_build_object('association_id',p_association_id,'penalties_created',v_count,'scheduled',v_service_role);
end $$;

create or replace view public.association_overdue_bills
with (security_invoker=true) as
select b.association_id,b.id as bill_id,b.consumer_id,c.account_number,
 concat_ws(' ',c.first_name,c.middle_name,c.last_name) as consumer_name,
 b.billing_period_id,b.total_amount,b.due_at,
 greatest(0,current_date-b.due_at::date) as calendar_days_overdue,
 coalesce(s.grace_period_days,0) as grace_period_days,
 coalesce(p.amount,0)::numeric(14,2) as penalty_total
from public.bills b
join public.consumers c on c.association_id=b.association_id and c.id=b.consumer_id
left join public.association_billing_settings s on s.association_id=b.association_id
left join lateral (
 select sum(x.amount) as amount from public.bill_penalties x
 where x.association_id=b.association_id and x.bill_id=b.id
) p on true
where b.status in ('issued','partially_paid')
 and now()>b.due_at+make_interval(days=>coalesce(s.grace_period_days,0))
 and (public.has_association_permission(b.association_id,'billing.manage')
      or public.has_association_permission(b.association_id,'payment.read'));
grant select on public.association_overdue_bills to authenticated;

create or replace view public.consumer_bill_portal
with (security_invoker=true) as
select b.id as bill_id,bp.period_code,b.total_amount as base_amount,
 coalesce(pen.penalty_amount,0)::numeric(14,2) as penalty_amount,
 (b.total_amount+coalesce(pen.penalty_amount,0))::numeric(14,2) as total_amount,
 coalesce(paid.amount_paid,0)::numeric(14,2) as amount_paid,
 greatest(b.total_amount+coalesce(pen.penalty_amount,0)-coalesce(paid.amount_paid,0),0)::numeric(14,2) as balance,
 b.due_at,
 case
  when b.total_amount+coalesce(pen.penalty_amount,0)-coalesce(paid.amount_paid,0)<=0 then 'paid'
  when coalesce(paid.amount_paid,0)>0 then 'partially_paid'
  when now()>b.due_at+make_interval(days=>coalesce(s.grace_period_days,0)) then 'overdue'
  else b.status
 end as status
from public.bills b
join public.billing_periods bp on bp.association_id=b.association_id and bp.id=b.billing_period_id
join public.user_profiles up on up.consumer_id=b.consumer_id and up.id=auth.uid() and up.is_active
left join public.association_billing_settings s on s.association_id=b.association_id
left join lateral (
 select sum(x.amount) as penalty_amount from public.bill_penalties x
 where x.association_id=b.association_id and x.bill_id=b.id
) pen on true
left join lateral (
 select sum(a.amount_applied) as amount_paid from public.payment_allocations a
 where a.association_id=b.association_id and a.bill_id=b.id
) paid on true;
