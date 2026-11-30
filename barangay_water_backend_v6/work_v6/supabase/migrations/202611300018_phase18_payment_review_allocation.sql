-- Phase 18: treasurer approval and allocation to the bill selected in the review screen.
create or replace function public.review_electronic_payment_for_bill(
 p_payment_id uuid,p_bill_id uuid,p_approve boolean,p_note text,p_amount_to_apply numeric default null
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare v_payment public.payments%rowtype;
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_payment from public.payments where id=p_payment_id for update;
 if not found then raise exception 'Payment not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_payment.association_id,'payment.verify') then
  raise exception 'Only an authorized treasurer or verifier may review this payment' using errcode='42501'; end if;
 if v_payment.status<>'pending' then raise exception 'Payment is no longer pending' using errcode='22023'; end if;
 if p_approve then
  if p_bill_id is null or not exists(select 1 from public.bills b
    where b.id=p_bill_id and b.association_id=v_payment.association_id
      and b.consumer_id=v_payment.consumer_id) then
   raise exception 'Select a bill belonging to this payment consumer' using errcode='22023'; end if;
  update public.payments set target_bill_id=p_bill_id where id=p_payment_id;
 end if;
 return public.review_electronic_payment(p_payment_id,p_approve,p_note,p_amount_to_apply);
end $$;

revoke all on function public.review_electronic_payment_for_bill(uuid,uuid,boolean,text,numeric) from public;
grant execute on function public.review_electronic_payment_for_bill(uuid,uuid,boolean,text,numeric) to authenticated;
