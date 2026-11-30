-- Phase 17: tenant-safe payment operation read models for treasurer and consumer panels.
create or replace view public.association_outstanding_bills
with (security_invoker=true) as
select
 b.association_id,
 b.id as bill_id,
 b.consumer_id,
 c.account_number,
 concat_ws(' ',c.first_name,c.middle_name,c.last_name) as consumer_name,
 b.billing_period_id,
 b.total_amount,
 coalesce(pa.amount_paid,0)::numeric(14,2) as amount_paid,
 greatest(b.total_amount+coalesce(pe.penalty_total,0)-coalesce(pa.amount_paid,0),0)::numeric(14,2) as balance,
 b.due_at,
 b.status
from public.bills b
join public.consumers c on c.association_id=b.association_id and c.id=b.consumer_id
left join lateral (
 select sum(a.amount_applied) as amount_paid
 from public.payment_allocations a
 where a.association_id=b.association_id and a.bill_id=b.id
) pa on true
left join lateral (
 select sum(p.amount) as penalty_total
 from public.bill_penalties p
 where p.association_id=b.association_id and p.bill_id=b.id
) pe on true
where b.status in ('issued','partially_paid')
 and (
   public.has_association_permission(b.association_id,'payment.read')
   or exists(select 1 from public.user_profiles p
     where p.id=auth.uid() and p.consumer_id=b.consumer_id and p.is_active)
 );

create or replace view public.association_pending_electronic_payments
with (security_invoker=true) as
select
 p.association_id,
 p.id as payment_id,
 p.consumer_id,
 c.account_number,
 concat_ws(' ',c.first_name,c.middle_name,c.last_name) as consumer_name,
 p.amount,
 p.method,
 p.transaction_reference,
 p.proof_storage_path as proof_reference,
 (p.proof_storage_path is not null) as has_proof_image,
 p.received_at,
 p.recorded_by_user_id
from public.payments p
join public.consumers c on c.association_id=p.association_id and c.id=p.consumer_id
where p.status='pending' and p.method in ('gcash','maya')
 and public.has_association_permission(p.association_id,'payment.verify');

grant select on public.association_outstanding_bills,public.association_pending_electronic_payments to authenticated;
