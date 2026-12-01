-- Phase 36: allow authorized staff to publish to an explicit set of active consumers.
-- Existing publish_association_announcement remains available for all-consumer announcements.
create or replace function public.seed_announcement_recipient_status()
returns trigger language plpgsql security definer set search_path=public,auth as $$
begin
 if new.status='published' and not exists(
  select 1 from public.announcement_recipient_status r where r.announcement_id=new.id
 ) then
  insert into public.announcement_recipient_status(announcement_id,association_id,recipient_user_id)
  select new.id,new.association_id,p.id
  from public.consumers c
  join public.user_profiles p on p.consumer_id=c.id and p.is_active
  where c.association_id=new.association_id and c.status='active'
  on conflict do nothing;
 end if;
 return new;
end $$;

create or replace function public.publish_targeted_association_announcement(
 p_association_id uuid,p_title text,p_body text,p_recipient_user_ids uuid[],
 p_expires_at timestamptz default null
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_id uuid; v_requested integer; v_valid integer;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'announcement.manage') then
  raise exception 'Not authorized to publish announcements' using errcode='42501'; end if;
 if length(trim(coalesce(p_title,''))) not between 1 and 180 or
    length(trim(coalesce(p_body,''))) not between 1 and 10000 then
  raise exception 'Title or announcement body is invalid' using errcode='22023'; end if;
 if p_expires_at is not null and p_expires_at<=now() then
  raise exception 'Expiry must be in the future' using errcode='22023'; end if;
 if coalesce(cardinality(p_recipient_user_ids),0)=0 then
  raise exception 'Select at least one consumer recipient' using errcode='22023'; end if;
 select count(distinct recipient_id) into v_requested
 from unnest(p_recipient_user_ids) recipient_id;
 if v_requested<>cardinality(p_recipient_user_ids) then
  raise exception 'Recipient list contains duplicates' using errcode='22023'; end if;
 select count(*) into v_valid
 from (
  select distinct p.id
  from unnest(p_recipient_user_ids) requested(user_id)
  join public.user_profiles p on p.id=requested.user_id and p.is_active
  join public.consumers c on c.id=p.consumer_id and c.association_id=p_association_id and c.status='active'
 ) valid_recipients;
 if v_valid<>v_requested then
  raise exception 'Every recipient must be an active consumer in this association' using errcode='22023'; end if;

 -- Insert as draft so the recipient-seeding trigger does not broaden the chosen audience.
 insert into public.announcements(association_id,title,body,created_by_user_id,published_at,expires_at,status)
 values(p_association_id,trim(p_title),trim(p_body),v_actor,null,p_expires_at,'draft')
 returning id into v_id;
 insert into public.announcement_recipient_status(announcement_id,association_id,recipient_user_id)
 select v_id,p_association_id,recipient_id
 from unnest(p_recipient_user_ids) requested(recipient_id);
 update public.announcements set status='published',published_at=now() where id=v_id;

 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
  related_entity_type,related_entity_id,created_by_user_id)
 select p_association_id,recipient_id,trim(p_title),left(trim(p_body),3000),
  'announcement','announcement',v_id,v_actor
 from unnest(p_recipient_user_ids) requested(recipient_id);

 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'announcement.published.targeted','announcement',v_id::text,
  trim(p_title)||'; recipients='||v_requested::text);
 return v_id;
end $$;

revoke all on function public.publish_targeted_association_announcement(uuid,text,text,uuid[],timestamptz) from public,anon;
grant execute on function public.publish_targeted_association_announcement(uuid,text,text,uuid[],timestamptz) to authenticated;

-- Narrow the backward-compatible all-consumer RPC to actual active consumer accounts,
-- rather than every active association membership (which may include staff).
create or replace function public.publish_association_announcement(
 p_association_id uuid,p_title text,p_body text,p_expires_at timestamptz default null
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_id uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'announcement.manage') then
  raise exception 'Not authorized to publish announcements' using errcode='42501'; end if;
 if length(trim(coalesce(p_title,''))) not between 1 and 180 or
    length(trim(coalesce(p_body,''))) not between 1 and 10000 then
  raise exception 'Title or announcement body is invalid' using errcode='22023'; end if;
 if p_expires_at is not null and p_expires_at<=now() then
  raise exception 'Expiry must be in the future' using errcode='22023'; end if;
 insert into public.announcements(association_id,title,body,created_by_user_id,published_at,expires_at,status)
 values(p_association_id,trim(p_title),trim(p_body),v_actor,now(),p_expires_at,'published')
 returning id into v_id;
 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
   related_entity_type,related_entity_id,created_by_user_id)
 select p_association_id,p.id,trim(p_title),left(trim(p_body),3000),'announcement','announcement',v_id,v_actor
 from public.consumers c
 join public.user_profiles p on p.consumer_id=c.id and p.is_active
 where c.association_id=p_association_id and c.status='active';
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'announcement.published','announcement',v_id::text,trim(p_title));
 return v_id;
end $$;
