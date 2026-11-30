-- Phase 26: permission-scoped disconnection queue for approval and field execution.
create or replace view public.association_disconnection_queue
with (security_invoker=true) as
select d.id,d.association_id,d.consumer_id,c.account_number,
 concat_ws(' ',c.first_name,c.middle_name,c.last_name) as consumer_name,
 d.bill_id,d.requested_by_user_id,d.requested_at,d.reason,d.status,
 d.reviewed_by_user_id,d.reviewed_at,d.review_note,
 d.executed_by_user_id,d.executed_at,d.execution_result,d.execution_note
from public.disconnection_requests d
join public.consumers c on c.association_id=d.association_id and c.id=d.consumer_id
where public.has_association_permission(d.association_id,'disconnection.request')
 or public.has_association_permission(d.association_id,'disconnection.approve')
 or public.has_association_permission(d.association_id,'disconnection.execute');

grant select on public.association_disconnection_queue to authenticated;
