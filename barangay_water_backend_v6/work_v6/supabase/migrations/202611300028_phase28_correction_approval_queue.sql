-- Phase 28: pending meter-reading correction approval queue.
create or replace view public.association_pending_reading_corrections
with (security_invoker=true) as
select rc.id as correction_id,rc.association_id,rc.reading_id,
 mr.consumer_id,c.account_number,concat_ws(' ',c.first_name,c.last_name) as consumer_name,
 mr.billing_period_id,bp.period_code,rc.requested_by_user_id,
 concat_ws(' ',reader.first_name,reader.last_name) as requested_by_name,
 rc.old_value,rc.new_value,rc.reason,rc.edit_number,rc.device_captured_at,rc.requested_at
from public.reading_corrections rc
join public.meter_readings mr on mr.id=rc.reading_id and mr.association_id=rc.association_id
join public.consumers c on c.id=mr.consumer_id and c.association_id=mr.association_id
join public.billing_periods bp on bp.id=mr.billing_period_id and bp.association_id=mr.association_id
join public.user_profiles reader on reader.id=rc.requested_by_user_id
where rc.status='PENDING'
 and public.has_association_permission(rc.association_id,'meter.reading.correct.approve');

grant select on public.association_pending_reading_corrections to authenticated;
