-- Phase 8: cash collection, electronic payment submission, treasurer verification and partial allocation.
insert into public.permissions(code,description) values
 ('payment.cash.record','Record cash payments collected by authorized staff'),
 ('payment.electronic.submit','Submit GCash/Maya payment proof'),
 ('payment.verify','Verify or reject GCash/Maya payments'),
 ('payment.read','View payment records and balances')
on conflict(code) do nothing;

create or replace function public.apply_payment_to_bill(
  p_association_id uuid,p_payment_id uuid,p_bill_id uuid,p_amount numeric
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_bill public.bills%rowtype;
  v_payment public.payments%rowtype;
  v_penalties numeric(14,2);
  v_paid numeric(14,2);
  v_due numeric(14,2);
  v_total_paid numeric(14,2);
  v_status text;
begin
  select * into v_bill from public.bills
    where id=p_bill_id and association_id=p_association_id for update;
  if not found then raise exception 'Bill not found in this association' using errcode='P0002'; end if;
  select * into v_payment from public.payments
    where id=p_payment_id and association_id=p_association_id for update;
  if not found then raise exception 'Payment not found in this association' using errcode='P0002'; end if;
  if v_payment.status <> 'verified' or v_payment.consumer_id <> v_bill.consumer_id then
    raise exception 'Only verified payments for the bill consumer can be allocated' using errcode='22023';
  end if;
  if p_amount <= 0 then raise exception 'Allocation amount must be positive' using errcode='22023'; end if;

  select coalesce(sum(amount),0) into v_penalties from public.bill_penalties
    where association_id=p_association_id and bill_id=p_bill_id;
  select coalesce(sum(amount_applied),0) into v_paid from public.payment_allocations
    where association_id=p_association_id and bill_id=p_bill_id;
  v_due := v_bill.total_amount+v_penalties-v_paid;
  if p_amount > v_payment.amount - coalesce((select sum(amount_applied)
      from public.payment_allocations where association_id=p_association_id and payment_id=p_payment_id),0) then
    raise exception 'Allocation exceeds unallocated payment amount' using errcode='22023';
  end if;
  if p_amount > v_due then raise exception 'Allocation exceeds outstanding bill balance' using errcode='22023'; end if;

  insert into public.payment_allocations(association_id,payment_id,bill_id,amount_applied)
  values(p_association_id,p_payment_id,p_bill_id,p_amount);

  v_total_paid := v_paid+p_amount;
  v_status := case when v_total_paid >= v_bill.total_amount+v_penalties then 'paid' else 'partially_paid' end;
  update public.bills set status=v_status where id=p_bill_id;

  return jsonb_build_object('bill_id',p_bill_id,'amount_applied',p_amount,
    'total_paid',v_total_paid,'outstanding_balance',v_bill.total_amount+v_penalties-v_total_paid,
    'bill_status',v_status);
end;
$$;

create or replace function public.record_cash_payment(
  p_association_id uuid,p_consumer_id uuid,p_bill_id uuid,p_amount numeric,
  p_client_transaction_id uuid,p_note text default null
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid := auth.uid();
  v_payment_id uuid;
  v_existing public.payments%rowtype;
  v_allocation jsonb;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if not public.has_association_permission(p_association_id,'payment.cash.record') then
    raise exception 'Not authorized to record cash payments' using errcode='42501';
  end if;
  if p_amount is null or p_amount<=0 or p_client_transaction_id is null then
    raise exception 'Valid amount and client transaction ID are required' using errcode='22023';
  end if;
  if not exists(select 1 from public.consumers where id=p_consumer_id
    and association_id=p_association_id and status='active') then
    raise exception 'Consumer not found in this association' using errcode='22023';
  end if;

  select * into v_existing from public.payments where client_transaction_id=p_client_transaction_id for update;
  if found then
    if v_existing.association_id<>p_association_id or v_existing.consumer_id<>p_consumer_id or
       v_existing.recorded_by_user_id<>v_actor or v_existing.method<>'cash' then
      raise exception 'Client transaction ID already used for another payment' using errcode='23505';
    end if;
    return jsonb_build_object('payment_id',v_existing.id,'status',v_existing.status,'duplicate_request',true);
  end if;

  insert into public.payments(client_transaction_id,association_id,consumer_id,recorded_by_user_id,
    amount,method,status,verification_note,device_captured_at)
  values(p_client_transaction_id,p_association_id,p_consumer_id,v_actor,p_amount,
    'cash','verified',p_note,now())
  returning id into v_payment_id;

  if p_bill_id is not null then
    v_allocation:=public.apply_payment_to_bill(p_association_id,v_payment_id,p_bill_id,p_amount);
  end if;
  insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
  values(p_association_id,v_actor,'payment.cash.recorded','payment',v_payment_id::text,
    format('Cash payment recorded: %s',p_amount));
  return jsonb_build_object('payment_id',v_payment_id,'status','verified',
    'allocation',v_allocation,'duplicate_request',false);
end;
$$;

create or replace function public.submit_electronic_payment(
  p_association_id uuid,p_consumer_id uuid,p_bill_id uuid,p_amount numeric,
  p_method text,p_transaction_reference text,p_proof_storage_path text,
  p_client_transaction_id uuid
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid:=auth.uid();
  v_payment_id uuid;
  v_existing public.payments%rowtype;
  v_profile_consumer uuid;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if p_method not in ('gcash','maya') or p_amount is null or p_amount<=0 or
     p_client_transaction_id is null then
    raise exception 'Use GCash or Maya and provide a valid amount and transaction ID' using errcode='22023';
  end if;
  select consumer_id into v_profile_consumer from public.user_profiles where id=v_actor and is_active;
  if v_profile_consumer is distinct from p_consumer_id and
     not public.has_association_permission(p_association_id,'payment.electronic.submit') then
    raise exception 'Consumers may submit only their own payment proof' using errcode='42501';
  end if;
  if not exists(select 1 from public.consumers where id=p_consumer_id
    and association_id=p_association_id and status='active') then
    raise exception 'Consumer not found in this association' using errcode='22023';
  end if;
  if p_bill_id is not null and not exists(select 1 from public.bills where id=p_bill_id
    and association_id=p_association_id and consumer_id=p_consumer_id) then
    raise exception 'Bill does not belong to this consumer and association' using errcode='22023';
  end if;
  if p_proof_storage_path is not null and (split_part(p_proof_storage_path,'/',1)<>p_association_id::text or
     split_part(p_proof_storage_path,'/',2)<>p_consumer_id::text) then
    raise exception 'Payment proof must be stored under the matching association and consumer folders' using errcode='22023';
  end if;

  select * into v_existing from public.payments where client_transaction_id=p_client_transaction_id for update;
  if found then
    if v_existing.association_id<>p_association_id or v_existing.consumer_id<>p_consumer_id or
       v_existing.recorded_by_user_id<>v_actor or v_existing.method<>p_method then
      raise exception 'Client transaction ID already used for another payment' using errcode='23505';
    end if;
    return jsonb_build_object('payment_id',v_existing.id,'status',v_existing.status,'duplicate_request',true);
  end if;

  insert into public.payments(client_transaction_id,association_id,consumer_id,recorded_by_user_id,
    amount,method,status,transaction_reference,proof_storage_path,target_bill_id,device_captured_at)
  values(p_client_transaction_id,p_association_id,p_consumer_id,v_actor,p_amount,p_method,'pending',
    nullif(trim(p_transaction_reference),''),p_proof_storage_path,p_bill_id,now())
  returning id into v_payment_id;

  insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
  values(p_association_id,v_actor,'payment.electronic.submitted','payment',v_payment_id::text,
    'Consumer submitted electronic payment for treasurer verification');
  return jsonb_build_object('payment_id',v_payment_id,'status','pending','duplicate_request',false);
end;
$$;

create or replace function public.review_electronic_payment(
  p_payment_id uuid,p_approve boolean,p_note text,p_amount_to_apply numeric default null
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid:=auth.uid();
  v_payment public.payments%rowtype;
  v_status text;
  v_allocation jsonb;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  select * into v_payment from public.payments where id=p_payment_id for update;
  if not found then raise exception 'Payment not found' using errcode='P0002'; end if;
  if v_payment.method not in ('gcash','maya') then
    raise exception 'Only electronic payments can be verified here' using errcode='22023';
  end if;
  if not public.has_association_permission(v_payment.association_id,'payment.verify') then
    raise exception 'Only an authorized treasurer or verifier may review this payment' using errcode='42501';
  end if;
  if v_payment.status<>'pending' then raise exception 'Payment is no longer pending' using errcode='22023'; end if;

  v_status:=case when p_approve then 'verified' else 'rejected' end;
  update public.payments set status=v_status,verified_by_user_id=v_actor,
    verified_at=now(),verification_note=p_note where id=p_payment_id;

  if p_approve and v_payment.target_bill_id is not null then
    v_allocation:=public.apply_payment_to_bill(v_payment.association_id,p_payment_id,
      v_payment.target_bill_id,coalesce(p_amount_to_apply,v_payment.amount));
  end if;

  insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
  values(v_payment.association_id,v_actor,'payment.electronic.'||v_status,'payment',p_payment_id::text,
    coalesce(p_note,'Payment reviewed'));
  return jsonb_build_object('payment_id',p_payment_id,'status',v_status,
    'verified_by',v_actor,'allocation',v_allocation);
end;
$$;

revoke all on function public.apply_payment_to_bill(uuid,uuid,uuid,numeric) from public;
revoke all on function public.record_cash_payment(uuid,uuid,uuid,numeric,uuid,text) from public;
revoke all on function public.submit_electronic_payment(uuid,uuid,uuid,numeric,text,text,text,uuid) from public;
revoke all on function public.review_electronic_payment(uuid,boolean,text,numeric) from public;
grant execute on function public.record_cash_payment(uuid,uuid,uuid,numeric,uuid,text) to authenticated;
grant execute on function public.submit_electronic_payment(uuid,uuid,uuid,numeric,text,text,text,uuid) to authenticated;
grant execute on function public.review_electronic_payment(uuid,boolean,text,numeric) to authenticated;
