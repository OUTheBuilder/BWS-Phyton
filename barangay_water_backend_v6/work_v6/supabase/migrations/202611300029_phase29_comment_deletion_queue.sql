-- Phase 29: Association Admin view of pending consumer-comment deletion requests.
create or replace view public.association_comment_deletion_queue
with (security_invoker=true) as
select r.id as request_id,r.association_id,r.comment_id,c.comment_text,
 r.requested_by_user_id,r.reason,r.requested_at,
 concat_ws(' ',requester.first_name,requester.last_name) as requested_by_name
from public.announcement_comment_delete_requests r
join public.announcement_comments c on c.id=r.comment_id and c.association_id=r.association_id
join public.user_profiles requester on requester.id=r.requested_by_user_id
where r.status='pending'
 and public.has_association_permission(r.association_id,'announcement.comment.delete.approve');

grant select on public.association_comment_deletion_queue to authenticated;
