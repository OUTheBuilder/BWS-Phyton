-- Phase 42: a consumer may comment only on an active announcement assigned to them.
-- This complements Phase 41 read-policy restrictions; RPCs are SECURITY DEFINER and
-- therefore must enforce recipient authorization explicitly.
create or replace function public.post_announcement_comment(
 p_announcement_id uuid,p_comment text
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare
 v_actor uuid:=auth.uid();
 v_consumer uuid;
 v_association uuid;
 v_id uuid;
begin
 if v_actor is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;

 select consumer_id into v_consumer
 from public.user_profiles
 where id=v_actor and is_active and account_type='consumer';

 if v_consumer is null then
  raise exception 'Only an active consumer account can comment' using errcode='42501';
 end if;

 select a.association_id into v_association
 from public.announcements a
 where a.id=p_announcement_id
  and a.status='published'
  and (a.expires_at is null or a.expires_at>now())
  and exists(
   select 1 from public.announcement_recipient_status recipient
   where recipient.announcement_id=a.id
    and recipient.association_id=a.association_id
    and recipient.recipient_user_id=v_actor
  );

 if v_association is null then
  raise exception 'Announcement is unavailable for this consumer' using errcode='42501';
 end if;

 if not exists(
  select 1 from public.consumers
  where id=v_consumer and association_id=v_association and status='active'
 ) then
  raise exception 'Consumer account does not belong to this association' using errcode='42501';
 end if;

 if length(trim(coalesce(p_comment,''))) not between 1 and 3000 then
  raise exception 'Comment is required and must be at most 3000 characters' using errcode='22023';
 end if;

 insert into public.announcement_comments(association_id,announcement_id,consumer_id,comment_text)
 values(v_association,p_announcement_id,v_consumer,trim(p_comment))
 returning id into v_id;

 insert into public.announcement_comment_events(association_id,comment_id,actor_user_id,event_type,details)
 values(v_association,v_id,v_actor,'REPLIED','Consumer posted a comment');

 return v_id;
end $$;

revoke all on function public.post_announcement_comment(uuid,text) from public,anon;
grant execute on function public.post_announcement_comment(uuid,text) to authenticated;
