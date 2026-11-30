-- Phase 19: consumer self-service read models for bills, readings, payments and payment destinations.
create or replace view public.consumer_bill_portal
with (security_invoker=true) as
select
 b.id as bill_id,
 bp.period_code,
 b.total_amount as base_amount,
 coalesce(pen.penalty_amount,0)::numeric(14,2) as penalty_amount,
 (b.total_amount+coalesce(pen.penalty_amount,0))::numeric(14,2) as total_amount,
 coalesce(paid.amount_paid,0)::numeric(14,2) as amount_paid,
 greatest(b.total_amount+coalesce(pen.penalty_amount,0)-coalesce(paid.amount_paid,0),0)::numeric(14,2) as balance,
 b.due_at,
 case when b.total_amount+coalesce(pen.penalty_amount,0)-coalesce(paid.amount_paid,0)<=0 then 'paid'
      when coalesce(paid.amount_paid,0)>0 then 'partially_paid' else b.status end as status
from public.bills b
join public.billing_periods bp on bp.association_id=b.association_id and bp.id=b.billing_period_id
join public.user_profiles up on up.consumer_id=b.consumer_id and up.id=auth.uid() and up.is_active
left join lateral (
 select sum(x.amount) as penalty_amount from public.bill_penalties x
 where x.association_id=b.association_id and x.bill_id=b.id
) pen on true
left join lateral (
 select sum(a.amount_applied) as amount_paid from public.payment_allocations a
 where a.association_id=b.association_id and a.bill_id=b.id
) paid on true;

create or replace view public.consumer_meter_reading_portal
with (security_invoker=true) as
select
 mr.id as reading_id,
 bp.period_code,
 mr.previous_reading,
 mr.current_reading,
 (mr.current_reading-mr.previous_reading)::numeric(14,3) as consumption,
 mr.device_captured_at as captured_at,
 case when c.show_meter_photo then mr.meter_photo_storage_path else null end as photo_reference,
 mr.comment,
 c.show_meter_photo as meter_photo_visible
from public.meter_readings mr
join public.billing_periods bp on bp.association_id=mr.association_id and bp.id=mr.billing_period_id
join public.consumers c on c.association_id=mr.association_id and c.id=mr.consumer_id
join public.user_profiles up on up.consumer_id=mr.consumer_id and up.id=auth.uid() and up.is_active;

create or replace view public.consumer_payment_portal
with (security_invoker=true) as
select
 p.id as payment_id,p.amount,p.method,p.status,p.transaction_reference,
 p.received_at,p.verified_at,p.verification_note,(p.proof_storage_path is not null) as has_proof_image
from public.payments p
join public.user_profiles up on up.consumer_id=p.consumer_id and up.id=auth.uid() and up.is_active;

create or replace view public.consumer_payment_accounts
with (security_invoker=true) as
select s.gcash_number,s.maya_number
from public.association_payment_settings s
join public.consumers c on c.association_id=s.association_id
join public.user_profiles up on up.consumer_id=c.id and up.id=auth.uid() and up.is_active;

grant select on public.consumer_bill_portal,public.consumer_meter_reading_portal,
 public.consumer_payment_portal,public.consumer_payment_accounts to authenticated;
