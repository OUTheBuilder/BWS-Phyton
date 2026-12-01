-- Phase 49: require a genuine consumer profile for self-service electronic payments.
-- Staff/platform profiles must not inherit the consumer self-service path merely
-- because a consumer_id happens to be attached to their user_profiles row.

create or replace function public.submit_electronic_payment(
 p_association_id uuid,
 p_consumer_id uuid,
 p_bill_id uuid,
 p_amount numeric,
 p_method text,
 p_transaction_reference text,
 p_proof_storage_path text,
 p_client_transaction_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = public, auth
as $function$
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
 select consumer_id into v_profile_consumer
 from public.user_profiles
 where id=v_actor and is_active and account_type='consumer';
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
$function$;
