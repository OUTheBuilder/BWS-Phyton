-- Phase 41: prevent consumers from reading announcements outside their explicit audience.
-- Staff retain association-level visibility; consumers must have a recipient-status row.
drop policy if exists announcements_tenant_read on public.announcements;

create policy announcements_tenant_read on public.announcements
 for select to authenticated
 using (
  public.has_platform_role()
  or exists (
   select 1
   from public.user_profiles staff_profile
   where staff_profile.id=auth.uid()
    and staff_profile.is_active
    and staff_profile.account_type='staff'
    and public.is_association_member(announcements.association_id)
  )
  or exists (
   select 1
   from public.user_profiles consumer_profile
   join public.announcement_recipient_status recipient
    on recipient.recipient_user_id=consumer_profile.id
    and recipient.announcement_id=announcements.id
    and recipient.association_id=announcements.association_id
   where consumer_profile.id=auth.uid()
    and consumer_profile.is_active
    and consumer_profile.account_type='consumer'
  )
 );
