-- Phase 47: cache auth.uid() once per statement in tenant RLS policies.
-- This preserves each policy's existing authorization expression while avoiding
-- per-row auth function evaluation on larger result sets.

drop policy if exists announcement_replies_tenant_read on public.announcement_comment_replies;
create policy announcement_replies_tenant_read on public.announcement_comment_replies
 for select to authenticated using(
  public.has_platform_role()
  or public.has_association_permission(association_id,'announcement.reply')
  or exists(
   select 1
   from public.announcement_comments c
   join public.user_profiles p on p.consumer_id=c.consumer_id
   join public.announcement_recipient_status recipient
    on recipient.announcement_id=c.announcement_id
    and recipient.association_id=c.association_id
    and recipient.recipient_user_id=p.id
   join public.announcements a
    on a.id=recipient.announcement_id
    and a.association_id=recipient.association_id
   where c.association_id=announcement_comment_replies.association_id
    and c.id=announcement_comment_replies.comment_id
    and p.id=(select auth.uid())
    and p.account_type='consumer'
    and p.is_active
    and a.status='published'
    and (a.expires_at is null or a.expires_at>now())
  )
 );

drop policy if exists announcement_comments_tenant_read on public.announcement_comments;
create policy announcement_comments_tenant_read on public.announcement_comments
 for select to authenticated using(
  public.has_platform_role()
  or public.has_association_permission(association_id,'announcement.reply')
  or exists(
   select 1
   from public.user_profiles p
   join public.announcement_recipient_status recipient
    on recipient.recipient_user_id=p.id
   join public.announcements a
    on a.id=recipient.announcement_id
    and a.association_id=recipient.association_id
   where p.id=(select auth.uid())
    and p.consumer_id=announcement_comments.consumer_id
    and p.account_type='consumer'
    and p.is_active
    and recipient.announcement_id=announcement_comments.announcement_id
    and recipient.association_id=announcement_comments.association_id
    and a.status='published'
    and (a.expires_at is null or a.expires_at>now())
  )
 );

drop policy if exists announcement_recipient_own_read on public.announcement_recipient_status;
create policy announcement_recipient_own_read on public.announcement_recipient_status
 for select to authenticated using(
  recipient_user_id=(select auth.uid())
  or public.has_association_permission(association_id,'announcement.manage')
 );

drop policy if exists announcements_tenant_read on public.announcements;
create policy announcements_tenant_read on public.announcements
 for select to authenticated using(
  public.has_platform_role()
  or exists(
   select 1
   from public.user_profiles staff_profile
   where staff_profile.id=(select auth.uid())
    and staff_profile.is_active
    and staff_profile.account_type='staff'
    and public.is_association_member(announcements.association_id)
  )
  or exists(
   select 1
   from public.user_profiles consumer_profile
   join public.announcement_recipient_status recipient
    on recipient.recipient_user_id=consumer_profile.id
    and recipient.announcement_id=announcements.id
    and recipient.association_id=announcements.association_id
   where consumer_profile.id=(select auth.uid())
    and consumer_profile.is_active
    and consumer_profile.account_type='consumer'
  )
 );

drop policy if exists memberships_read_self on public.association_memberships;
create policy memberships_read_self on public.association_memberships
 for select to authenticated using(
  user_id=(select auth.uid()) or public.has_platform_role()
 );

drop policy if exists consumers_consumer_self_read on public.consumers;
create policy consumers_consumer_self_read on public.consumers
 for select to authenticated using(
  exists(
   select 1 from public.user_profiles p
   where p.id=(select auth.uid())
    and p.consumer_id=consumers.id
    and p.is_active
  )
 );

drop policy if exists notifications_recipient_read on public.user_notifications;
create policy notifications_recipient_read on public.user_notifications
 for select to authenticated using(
  recipient_user_id=(select auth.uid()) or public.has_platform_role()
 );

drop policy if exists profiles_read_self on public.user_profiles;
create policy profiles_read_self on public.user_profiles
 for select to authenticated using(
  id=(select auth.uid()) or public.has_platform_role()
 );

drop policy if exists user_roles_read_self on public.user_role_assignments;
create policy user_roles_read_self on public.user_role_assignments
 for select to authenticated using(
  user_id=(select auth.uid()) or public.has_platform_role()
 );
