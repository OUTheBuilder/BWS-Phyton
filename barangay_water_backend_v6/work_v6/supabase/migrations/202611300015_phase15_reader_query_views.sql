-- Phase 15: safe reader-facing billing period and outstanding consumer read model.
create or replace view public.association_outstanding_readings
with (security_invoker=true) as
select
 c.association_id,
 bp.id as billing_period_id,
 c.id as consumer_id,
 c.account_number,
 c.first_name,
 c.last_name,
 c.address,
 c.sitio_purok,
 a.route_order
from public.consumers c
join public.billing_periods bp
 on bp.association_id=c.association_id and bp.status in ('open','reading')
left join public.reader_consumer_assignments a
 on a.association_id=c.association_id and a.consumer_id=c.id and a.reader_user_id=auth.uid()
left join public.meter_readings mr
 on mr.association_id=c.association_id
 and mr.consumer_id=c.id
 and mr.billing_period_id=bp.id
where c.status='active'
 and mr.id is null
 and (
   public.has_association_permission(c.association_id,'meter.reading.read')
   or exists (
     select 1 from public.reader_consumer_assignments a
     where a.association_id=c.association_id
       and a.consumer_id=c.id and a.reader_user_id=auth.uid()
   )
 );

grant select on public.association_outstanding_readings to authenticated;
