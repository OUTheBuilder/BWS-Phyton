-- Phase 39: staff report showing which assigned consumers acknowledged an announcement.
create or replace function public.list_announcement_acknowledgements(p_announcement_id uuid)
returns table(recipient_user_id uuid,account_number text,consumer_name text,acknowledged_at timestamptz)
language plpgsql stable security definer set search_path=public,auth as $$
declare v_association uuid;
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 select association_id into v_association from public.announcements where id=p_announcement_id;
 if v_association is null then
  raise exception 'Announcement not found' using errcode='P0002';
 end if;
 if not public.has_association_permission(v_association,'announcement.manage') then
  raise exception 'Not authorized to view acknowledgement report' using errcode='42501';
 end if;
 return query
 select r.recipient_user_id,c.account_number,
  trim(concat_ws(' ',c.first_name,c.middle_name,c.last_name))::text,
  r.acknowledged_at
 from public.announcement_recipient_status r
 join public.user_profiles p on p.id=r.recipient_user_id
 join public.consumers c on c.id=p.consumer_id and c.association_id=r.association_id
 where r.announcement_id=p_announcement_id
 order by c.last_name,c.first_name,c.account_number;
end $$;

revoke all on function public.list_announcement_acknowledgements(uuid) from public,anon;
grant execute on function public.list_announcement_acknowledgements(uuid) to authenticated;
