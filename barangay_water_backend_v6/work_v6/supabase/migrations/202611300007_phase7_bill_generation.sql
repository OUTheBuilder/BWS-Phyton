-- Phase 7: atomic bill generation after all active consumers have valid readings.
insert into public.permissions(code,description) values
 ('billing.manage','Generate and manage association bills'),
 ('billing.read','View association bills and balances')
on conflict(code) do nothing;

create or replace function public.generate_bills_for_period(
  p_association_id uuid,
  p_billing_period_id uuid,
  p_due_at timestamptz
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid := auth.uid();
  v_period public.billing_periods%rowtype;
  v_rate public.rate_plans%rowtype;
  v_expected integer;
  v_read integer;
  v_created integer := 0;
  v_bill record;
  v_usage numeric(14,3);
  v_water numeric(14,2);
  v_total numeric(14,2);
  v_new_bill_id uuid;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if p_due_at is null or p_due_at <= now() then
    raise exception 'Due date must be in the future' using errcode='22023';
  end if;
  if not public.has_association_permission(p_association_id,'billing.manage') then
    raise exception 'Not authorized to generate bills for this association' using errcode='42501';
  end if;

  select * into v_period from public.billing_periods
    where id=p_billing_period_id and association_id=p_association_id for update;
  if not found then raise exception 'Billing period not found for this association' using errcode='P0002'; end if;
  if v_period.status not in ('open','reading','ready_for_billing') then
    raise exception 'Billing period is not eligible for bill generation' using errcode='22023';
  end if;

  select * into v_rate from public.rate_plans
    where association_id=p_association_id and is_active
    order by version desc limit 1;
  if not found then raise exception 'No active rate plan is configured' using errcode='22023'; end if;

  select count(*) into v_expected from public.consumers
    where association_id=p_association_id and status='active';
  select count(*) into v_read from public.meter_readings mr
    join public.consumers c on c.id=mr.consumer_id and c.association_id=mr.association_id
    where mr.association_id=p_association_id and mr.billing_period_id=p_billing_period_id
      and c.status='active' and mr.sync_status='synced'
      and not exists(select 1 from public.reading_corrections rc
        where rc.reading_id=mr.id and rc.status='PENDING');
  if v_read <> v_expected then
    raise exception 'Cannot generate bills: % of % active consumers have completed readings',v_read,v_expected
      using errcode='22023';
  end if;

  for v_bill in
    select mr.* from public.meter_readings mr
    join public.consumers c on c.id=mr.consumer_id and c.association_id=mr.association_id
    where mr.association_id=p_association_id and mr.billing_period_id=p_billing_period_id
      and c.status='active' and mr.sync_status='synced'
    order by c.account_number
  loop
    v_usage := round(v_bill.current_reading-v_bill.previous_reading,3);
    v_water := greatest(v_rate.minimum_charge,round(v_usage*v_rate.rate_per_cubic_meter,2));
    v_total := v_water+v_rate.maintenance_fee;

    insert into public.bills(association_id,consumer_id,billing_period_id,meter_reading_id,
      rate_plan_id,rate_snapshot,total_amount,due_at,status)
    values(p_association_id,v_bill.consumer_id,p_billing_period_id,v_bill.id,v_rate.id,
      jsonb_build_object('rate_plan_id',v_rate.id,'name',v_rate.name,'version',v_rate.version,
        'rate_per_cubic_meter',v_rate.rate_per_cubic_meter,'minimum_charge',v_rate.minimum_charge,
        'maintenance_fee',v_rate.maintenance_fee),
      v_total,p_due_at,'issued')
    on conflict(association_id,consumer_id,billing_period_id) do nothing
    returning id into v_new_bill_id;

    if v_new_bill_id is not null then
      insert into public.bill_items(association_id,bill_id,description,quantity,unit_price,amount)
      values
        (p_association_id,v_new_bill_id,'Water consumption',v_usage,v_rate.rate_per_cubic_meter,v_water),
        (p_association_id,v_new_bill_id,'Maintenance fee',1,v_rate.maintenance_fee,v_rate.maintenance_fee);
      v_created := v_created+1;
    end if;
    v_new_bill_id := null;
  end loop;

  insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
  values(p_association_id,v_actor,'billing.period.generated','billing_period',
    p_billing_period_id::text,
    format('Generated %s new bills for period %s; existing bills were left unchanged',v_created,v_period.period_code));

  return jsonb_build_object('association_id',p_association_id,'billing_period_id',p_billing_period_id,
    'expected_consumers',v_expected,'readings_completed',v_read,'bills_created',v_created,
    'rate_plan_id',v_rate.id,'due_at',p_due_at);
end;
$$;

revoke all on function public.generate_bills_for_period(uuid,uuid,timestamptz) from public;
grant execute on function public.generate_bills_for_period(uuid,uuid,timestamptz) to authenticated;
