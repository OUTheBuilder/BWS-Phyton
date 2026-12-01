-- Phase 43: keep consumer comment threads behind announcement recipient authorization.
-- Staff with announcement.reply and platform administrators retain their existing access.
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
   where p.id=auth.uid()
    and p.consumer_id=announcement_comments.consumer_id
    and p.account_type='consumer'
    and p.is_active
    and recipient.announcement_id=announcement_comments.announcement_id
    and recipient.association_id=announcement_comments.association_id
    and a.status='published'
    and (a.expires_at is null or a.expires_at>now())
  )
 );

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
    and p.id=auth.uid()
    and p.account_type='consumer'
    and p.is_active
    and a.status='published'
    and (a.expires_at is null or a.expires_at>now())
  )
 );
