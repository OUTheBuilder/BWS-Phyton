-- Phase 44: automatically issue bills when the final valid reading is accepted.
-- The association's initial due-date policy is 14 days after automatic bill issuance.
alter table public.association_billing_settings
 add column if not exists bill_due_days_after_issue integer not null default 14
 check (bill_due_days_after_issue between 1 and 90);

create or replace function public.try_auto_generate_bills_for_period(
 p_association_id uuid,p_billing_period_id uuid
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_period public.billing_periods%rowtype;
 v_rate public.rate_plans%rowtype;
 v_expected integer;
 v_read integer;
 v_due_days integer:=14;
 v_created integer:=0;
 v_row record;
 v_usage numeric(14,3);
 v_water numeric(14,2);
 v_total numeric(14,2);
 v_bill_id uuid;
begin
 select * into v_period
 from public.billing_periods
 where id=p_billing_period_id and association_id=p_association_id
 for update;

 if not found or v_period.status not in ('open','reading','ready_for_billing') then
  return jsonb_build_object('status','not_eligible');
 end if;

 select count(*) into v_expected
 from public.consumers
 where association_id=p_association_id and status='active';

 if v_expected=0 then
  return jsonb_build_object('status','no_active_consumers');
 end if;

 select count(*) into v_read
 from public.meter_readings mr
 join public.consumers c
  on c.id=mr.consumer_id and c.association_id=mr.association_id
 where mr.association_id=p_association_id
  and mr.billing_period_id=p_billing_period_id
  and c.status='active'
  and mr.sync_status='synced'
  and not exists(
   select 1 from public.reading_corrections rc
   where rc.reading_id=mr.id and rc.status='PENDING'
  );

 if v_read<>v_expected then
  return jsonb_build_object('status','waiting_for_readings',
   'expected_consumers',v_expected,'completed_readings',v_read);
 end if;

 -- Do not issue any bills while any active consumer has a pending correction.
 if exists(
  select 1
  from public.meter_readings mr
  join public.consumers c
   on c.id=mr.consumer_id and c.association_id=mr.association_id
  join public.reading_corrections rc on rc.reading_id=mr.id
  where mr.association_id=p_association_id
   and mr.billing_period_id=p_billing_period_id
   and c.status='active' and rc.status='PENDING'
 ) then
  return jsonb_build_object('status','waiting_for_correction');
 end if;

 select * into v_rate
 from public.rate_plans
 where association_id=p_association_id and is_active
 order by version desc limit 1;

 if not found then
  return jsonb_build_object('status','missing_rate_plan');
 end if;

 select coalesce(s.bill_due_days_after_issue,14) into v_due_days
 from (select 1) seed
 left join public.association_billing_settings s
  on s.association_id=p_association_id;

 for v_row in
  select mr.*
  from public.meter_readings mr
  join public.consumers c
   on c.id=mr.consumer_id and c.association_id=mr.association_id
  where mr.association_id=p_association_id
   and mr.billing_period_id=p_billing_period_id
   and c.status='active' and mr.sync_status='synced'
   and not exists(
    select 1 from public.reading_corrections rc
    where rc.reading_id=mr.id and rc.status='PENDING'
   )
  order by c.account_number
 loop
  v_usage:=round(v_row.current_reading-v_row.previous_reading,3);
  v_water:=greatest(v_rate.minimum_charge,
   round(v_usage*v_rate.rate_per_cubic_meter,2));
  v_total:=v_water+v_rate.maintenance_fee;

  insert into public.bills(
   association_id,consumer_id,billing_period_id,meter_reading_id,
   rate_plan_id,rate_snapshot,total_amount,due_at,status
  ) values(
   p_association_id,v_row.consumer_id,p_billing_period_id,v_row.id,
   v_rate.id,
   jsonb_build_object(
    'rate_plan_id',v_rate.id,'name',v_rate.name,'version',v_rate.version,
    'rate_per_cubic_meter',v_rate.rate_per_cubic_meter,
    'minimum_charge',v_rate.minimum_charge,
    'maintenance_fee',v_rate.maintenance_fee
   ),
   v_total,now()+make_interval(days=>v_due_days),'issued'
  )
  on conflict(association_id,consumer_id,billing_period_id) do nothing
  returning id into v_bill_id;

  if v_bill_id is not null then
   insert into public.bill_items(
    association_id,bill_id,description,quantity,unit_price,amount
   ) values
    (p_association_id,v_bill_id,'Water consumption',v_usage,
     v_rate.rate_per_cubic_meter,v_water),
    (p_association_id,v_bill_id,'Maintenance fee',1,
     v_rate.maintenance_fee,v_rate.maintenance_fee);

   insert into public.user_notifications(
    association_id,recipient_user_id,title,body,notification_type,
    related_entity_type,related_entity_id
   )
   select p_association_id,p.id,'Your water bill is ready',
    'Your bill for billing period '||v_period.period_code||
    ' has been issued. Please open the app to view the amount and due date.',
    'bill_issued','bill',v_bill_id
   from public.user_profiles p
   where p.consumer_id=v_row.consumer_id
    and p.account_type='consumer' and p.is_active;

   v_created:=v_created+1;
  end if;
  v_bill_id:=null;
 end loop;

 insert into public.audit_logs(
  association_id,actor_user_id,action,entity_type,entity_id,change_summary
 ) values(
  p_association_id,null,'billing.period.auto_generated','billing_period',
  p_billing_period_id::text,
  format('Automatically issued %s bills after all %s active consumer readings were completed; due in %s days',
   v_created,v_expected,v_due_days)
 );

 return jsonb_build_object(
  'status','issued','association_id',p_association_id,
  'billing_period_id',p_billing_period_id,
  'expected_consumers',v_expected,'completed_readings',v_read,
  'bills_created',v_created,'due_days_after_issue',v_due_days
 );
end;
$$;

revoke all on function public.try_auto_generate_bills_for_period(uuid,uuid)
 from public,anon,authenticated;

create or replace function public.auto_generate_bills_after_reading()
returns trigger
language plpgsql security definer
set search_path=public,auth
as $$
begin
 if new.sync_status='synced' then
  perform public.try_auto_generate_bills_for_period(
   new.association_id,new.billing_period_id
  );
 end if;
 return new;
end;
$$;

revoke all on function public.auto_generate_bills_after_reading()
 from public,anon,authenticated;

drop trigger if exists meter_readings_auto_generate_bills on public.meter_readings;
create trigger meter_readings_auto_generate_bills
 after insert or update of current_reading,sync_status
 on public.meter_readings
 for each row execute function public.auto_generate_bills_after_reading();
