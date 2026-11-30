-- Phase 11: association announcements, consumer comments, notification inbox and audit trail.
insert into public.permissions(code,description) values
 ('announcement.manage','Create and manage association announcements'),
 ('announcement.reply','Reply to consumer announcement comments'),
 ('announcement.comment.moderate','Request deletion of consumer comments'),
 ('announcement.comment.delete.approve','Approve or reject consumer comment deletion requests'),
 ('notification.send','Send association notifications')
on conflict(code) do nothing;

create table if not exists public.announcements (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null references public.associations(id) on delete restrict,
 title text not null check(length(trim(title)) between 1 and 180),
 body text not null check(length(trim(body)) between 1 and 10000),
 created_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
 created_at timestamptz not null default now(),
 published_at timestamptz,
 expires_at timestamptz,
 status text not null default 'published' check(status in ('draft','published','archived')),
 unique(association_id,id),
 check(expires_at is null or published_at is null or expires_at>published_at)
);

create table if not exists public.announcement_comments (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 announcement_id uuid not null,
 consumer_id uuid not null,
 comment_text text not null check(length(trim(comment_text)) between 1 and 3000),
 created_at timestamptz not null default now(),
 status text not null default 'visible' check(status in ('visible','deletion_pending','deleted')),
 first_viewed_by_user_id uuid references public.user_profiles(id) on delete restrict,
 first_viewed_at timestamptz,
 first_replied_by_user_id uuid references public.user_profiles(id) on delete restrict,
 first_replied_at timestamptz,
 foreign key(association_id,announcement_id) references public.announcements(association_id,id) on delete restrict,
 foreign key(association_id,consumer_id) references public.consumers(association_id,id) on delete restrict,
 unique(association_id,id)
);

create table if not exists public.announcement_comment_replies (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 comment_id uuid not null,
 replied_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
 reply_text text not null check(length(trim(reply_text)) between 1 and 3000),
 created_at timestamptz not null default now(),
 foreign key(association_id,comment_id) references public.announcement_comments(association_id,id) on delete restrict
);

create table if not exists public.announcement_comment_events (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 comment_id uuid not null,
 actor_user_id uuid not null references public.user_profiles(id) on delete restrict,
 event_type text not null check(event_type in ('VIEWED','REPLIED','DELETE_REQUESTED','DELETE_APPROVED','DELETE_REJECTED')),
 details text,
 occurred_at timestamptz not null default now(),
 foreign key(association_id,comment_id) references public.announcement_comments(association_id,id) on delete restrict
);

create table if not exists public.announcement_comment_delete_requests (
 id uuid primary key default gen_random_uuid(),
 association_id uuid not null,
 comment_id uuid not null,
 requested_by_user_id uuid not null references public.user_profiles(id) on delete restrict,
 reason text not null,
 status text not null default 'pending' check(status in ('pending','approved','rejected')),
 requested_at timestamptz not null default now(),
 reviewed_by_user_id uuid references public.user_profiles(id) on delete restrict,
 reviewed_at timestamptz,
 review_note text,
 foreign key(association_id,comment_id) references public.announcement_comments(association_id,id) on delete restrict
);

create table if not exists public.user_notifications (
 id uuid primary key default gen_random_uuid(),
 association_id uuid references public.associations(id) on delete restrict,
 recipient_user_id uuid not null references public.user_profiles(id) on delete cascade,
 title text not null check(length(trim(title)) between 1 and 180),
 body text not null check(length(trim(body)) between 1 and 3000),
 notification_type text not null,
 related_entity_type text,
 related_entity_id uuid,
 created_by_user_id uuid references public.user_profiles(id) on delete restrict,
 created_at timestamptz not null default now(),
 read_at timestamptz
);

create index if not exists announcements_feed_idx on public.announcements(association_id,status,published_at desc);
create index if not exists announcement_comments_queue_idx on public.announcement_comments(association_id,status,created_at);
create index if not exists user_notifications_inbox_idx on public.user_notifications(recipient_user_id,read_at,created_at desc);

alter table public.announcements enable row level security;
alter table public.announcement_comments enable row level security;
alter table public.announcement_comment_replies enable row level security;
alter table public.announcement_comment_events enable row level security;
alter table public.announcement_comment_delete_requests enable row level security;
alter table public.user_notifications enable row level security;

create policy announcements_tenant_read on public.announcements for select to authenticated
 using(public.is_association_member(association_id) or public.has_platform_role());
create policy announcement_comments_tenant_read on public.announcement_comments for select to authenticated
 using(
  public.has_platform_role()
  or public.has_association_permission(association_id,'announcement.reply')
  or exists(select 1 from public.user_profiles p
    where p.id=auth.uid() and p.consumer_id=announcement_comments.consumer_id and p.is_active)
 );
create policy announcement_replies_tenant_read on public.announcement_comment_replies for select to authenticated
 using(
  public.has_platform_role()
  or public.has_association_permission(association_id,'announcement.reply')
  or exists(select 1 from public.announcement_comments c
    join public.user_profiles p on p.consumer_id=c.consumer_id
    where c.association_id=announcement_comment_replies.association_id
      and c.id=announcement_comment_replies.comment_id and p.id=auth.uid() and p.is_active)
 );
create policy announcement_events_tenant_read on public.announcement_comment_events for select to authenticated
 using(public.has_platform_role() or public.has_association_permission(association_id,'announcement.reply'));
create policy announcement_delete_requests_tenant_read on public.announcement_comment_delete_requests for select to authenticated
 using(public.has_platform_role() or public.has_association_permission(association_id,'announcement.comment.delete.approve'));
create policy notifications_recipient_read on public.user_notifications for select to authenticated
 using(recipient_user_id=auth.uid() or public.has_platform_role());

grant select on public.announcements,public.announcement_comments,public.announcement_comment_replies,
 public.announcement_comment_events,public.announcement_comment_delete_requests,public.user_notifications
 to authenticated;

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
 select p_association_id,m.user_id,trim(p_title),left(trim(p_body),3000),'announcement','announcement',v_id,v_actor
 from public.association_memberships m join public.user_profiles p on p.id=m.user_id
 where m.association_id=p_association_id and m.is_active and p.is_active;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'announcement.published','announcement',v_id::text,trim(p_title));
 return v_id;
end $$;

create or replace function public.post_announcement_comment(
 p_announcement_id uuid,p_comment text
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_consumer uuid; v_association uuid; v_id uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select consumer_id into v_consumer from public.user_profiles where id=v_actor and is_active;
 if v_consumer is null then raise exception 'Only an active consumer account can comment' using errcode='42501'; end if;
 select association_id into v_association from public.announcements
 where id=p_announcement_id and status='published' and (expires_at is null or expires_at>now());
 if v_association is null or not public.is_association_member(v_association) then
  raise exception 'Announcement is unavailable for this consumer' using errcode='42501'; end if;
 if not exists(select 1 from public.consumers where id=v_consumer and association_id=v_association and status='active') then
  raise exception 'Consumer account does not belong to this association' using errcode='42501'; end if;
 if length(trim(coalesce(p_comment,''))) not between 1 and 3000 then
  raise exception 'Comment is required and must be at most 3000 characters' using errcode='22023'; end if;
 insert into public.announcement_comments(association_id,announcement_id,consumer_id,comment_text)
 values(v_association,p_announcement_id,v_consumer,trim(p_comment)) returning id into v_id;
 insert into public.announcement_comment_events(association_id,comment_id,actor_user_id,event_type,details)
 values(v_association,v_id,v_actor,'REPLIED','Consumer posted a comment');
 return v_id;
end $$;

create or replace function public.record_announcement_comment_view(p_comment_id uuid)
returns void language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_comment public.announcement_comments%rowtype;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_comment from public.announcement_comments where id=p_comment_id for update;
 if not found or not public.has_association_permission(v_comment.association_id,'announcement.reply') then
  raise exception 'Not authorized to view staff comment details' using errcode='42501'; end if;
 if v_comment.first_viewed_at is null then
  update public.announcement_comments set first_viewed_by_user_id=v_actor,first_viewed_at=now() where id=p_comment_id;
 end if;
 insert into public.announcement_comment_events(association_id,comment_id,actor_user_id,event_type)
 values(v_comment.association_id,p_comment_id,v_actor,'VIEWED');
end $$;

create or replace function public.reply_to_announcement_comment(p_comment_id uuid,p_reply text)
returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_comment public.announcement_comments%rowtype; v_reply uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_comment from public.announcement_comments where id=p_comment_id for update;
 if not found or v_comment.status<>'visible' or
   not public.has_association_permission(v_comment.association_id,'announcement.reply') then
  raise exception 'Not authorized to reply to this comment' using errcode='42501'; end if;
 if length(trim(coalesce(p_reply,''))) not between 1 and 3000 then
  raise exception 'Reply is required' using errcode='22023'; end if;
 insert into public.announcement_comment_replies(association_id,comment_id,replied_by_user_id,reply_text)
 values(v_comment.association_id,p_comment_id,v_actor,trim(p_reply)) returning id into v_reply;
 update public.announcement_comments set
  first_replied_by_user_id=coalesce(first_replied_by_user_id,v_actor),
  first_replied_at=coalesce(first_replied_at,now()) where id=p_comment_id;
 insert into public.announcement_comment_events(association_id,comment_id,actor_user_id,event_type,details)
 values(v_comment.association_id,p_comment_id,v_actor,'REPLIED','Association staff replied');
 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
  related_entity_type,related_entity_id,created_by_user_id)
 select v_comment.association_id,p.id,'Reply to your announcement comment',left(trim(p_reply),3000),
  'announcement_reply','announcement_comment',p_comment_id,v_actor
 from public.user_profiles p where p.consumer_id=v_comment.consumer_id and p.is_active;
 return v_reply;
end $$;

create or replace function public.request_announcement_comment_deletion(p_comment_id uuid,p_reason text)
returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_comment public.announcement_comments%rowtype; v_id uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_comment from public.announcement_comments where id=p_comment_id for update;
 if not found or not public.has_association_permission(v_comment.association_id,'announcement.comment.moderate') then
  raise exception 'Only authorized moderators may request comment deletion' using errcode='42501'; end if;
 if v_comment.status<>'visible' or length(trim(coalesce(p_reason,'')))<3 then
  raise exception 'Comment is not eligible or a reason is missing' using errcode='22023'; end if;
 insert into public.announcement_comment_delete_requests(association_id,comment_id,requested_by_user_id,reason)
 values(v_comment.association_id,p_comment_id,v_actor,trim(p_reason)) returning id into v_id;
 update public.announcement_comments set status='deletion_pending' where id=p_comment_id;
 return v_id;
end $$;

create or replace function public.review_announcement_comment_deletion(
 p_request_id uuid,p_approve boolean,p_note text
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_req public.announcement_comment_delete_requests%rowtype; v_status text;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_req from public.announcement_comment_delete_requests where id=p_request_id for update;
 if not found or not public.has_association_permission(v_req.association_id,'announcement.comment.delete.approve') then
  raise exception 'Not authorized to review this deletion request' using errcode='42501'; end if;
 if v_req.status<>'pending' then raise exception 'Deletion request is no longer pending' using errcode='22023'; end if;
 if v_req.requested_by_user_id=v_actor then raise exception 'Requester cannot approve own deletion request' using errcode='42501'; end if;
 v_status:=case when p_approve then 'approved' else 'rejected' end;
 update public.announcement_comment_delete_requests set status=v_status,reviewed_by_user_id=v_actor,
  reviewed_at=now(),review_note=p_note where id=p_request_id;
 update public.announcement_comments set status=case when p_approve then 'deleted' else 'visible' end
  where id=v_req.comment_id;
 insert into public.announcement_comment_events(association_id,comment_id,actor_user_id,event_type,details)
 values(v_req.association_id,v_req.comment_id,v_actor,
  case when p_approve then 'DELETE_APPROVED' else 'DELETE_REJECTED' end,coalesce(p_note,''));
 return jsonb_build_object('request_id',p_request_id,'status',v_status,'reviewed_by',v_actor);
end $$;

create or replace function public.mark_notification_read(p_notification_id uuid)
returns void language plpgsql security definer set search_path=public,auth as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 update public.user_notifications set read_at=coalesce(read_at,now())
 where id=p_notification_id and recipient_user_id=auth.uid();
 if not found then raise exception 'Notification not found for this user' using errcode='P0002'; end if;
end $$;

revoke all on function public.publish_association_announcement(uuid,text,text,timestamptz) from public;
revoke all on function public.post_announcement_comment(uuid,text) from public;
revoke all on function public.record_announcement_comment_view(uuid) from public;
revoke all on function public.reply_to_announcement_comment(uuid,text) from public;
revoke all on function public.request_announcement_comment_deletion(uuid,text) from public;
revoke all on function public.review_announcement_comment_deletion(uuid,boolean,text) from public;
revoke all on function public.mark_notification_read(uuid) from public;
grant execute on function public.publish_association_announcement(uuid,text,text,timestamptz) to authenticated;
grant execute on function public.post_announcement_comment(uuid,text) to authenticated;
grant execute on function public.record_announcement_comment_view(uuid) to authenticated;
grant execute on function public.reply_to_announcement_comment(uuid,text) to authenticated;
grant execute on function public.request_announcement_comment_deletion(uuid,text) to authenticated;
grant execute on function public.review_announcement_comment_deletion(uuid,boolean,text) to authenticated;
grant execute on function public.mark_notification_read(uuid) to authenticated;
