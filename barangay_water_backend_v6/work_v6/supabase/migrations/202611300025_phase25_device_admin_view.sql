-- Phase 25: safe administrator view of enrolled meter-reader devices.
create or replace view public.association_reading_devices
with (security_invoker=true) as
select d.id,d.association_id,d.user_id,
 concat_ws(' ',p.first_name,p.last_name) as reader_name,
 d.device_name,d.status,d.created_at,d.authorized_at,d.authorized_by_user_id
from public.reading_devices d
join public.user_profiles p on p.id=d.user_id
where public.has_association_permission(d.association_id,'reading.device.approve');

grant select on public.association_reading_devices to authenticated;
