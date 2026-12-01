-- Phase 38: provide a permission-checked consumer directory for announcement targeting.
-- Only announcement managers can see the minimum recipient fields needed by the picker.
create or replace function public.list_announcement_recipients(p_association_id uuid)
returns table(user_id uuid, account_number text, full_name text)
language plpgsql stable security definer set search_path=public,auth as $$
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not public.has_association_permission(p_association_id,'announcement.manage') then
  raise exception 'Not authorized to list announcement recipients' using errcode='42501';
 end if;
 return query
 select p.id,c.account_number,
  trim(concat_ws(' ',c.first_name,c.middle_name,c.last_name))::text
 from public.consumers c
 join public.user_profiles p on p.consumer_id=c.id and p.is_active
 where c.association_id=p_association_id and c.status='active'
 order by c.last_name,c.first_name,c.account_number;
end $$;

revoke all on function public.list_announcement_recipients(uuid) from public,anon;
grant execute on function public.list_announcement_recipients(uuid) to authenticated;
