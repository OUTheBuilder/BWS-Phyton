-- Phase 33: restrict staff deactivation to actual staff accounts.
-- The Phase 21 RPC checked association membership but not account type.
create or replace function public.deactivate_association_staff(
 p_association_id uuid,p_staff_user_id uuid
) returns void language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid();
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'staff.manage') then
  raise exception 'Not authorized to deactivate association staff' using errcode='42501'; end if;
 if p_staff_user_id=v_actor then raise exception 'You cannot deactivate your own association membership' using errcode='42501'; end if;
 update public.association_memberships m
 set is_active=false
 from public.user_profiles p
 where m.association_id=p_association_id
   and m.user_id=p_staff_user_id
   and m.is_active
   and p.id=m.user_id
   and p.account_type='staff'
   and p.is_active;
 if not found then raise exception 'Active staff membership not found' using errcode='P0002'; end if;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'staff.membership.deactivated','user',p_staff_user_id::text,
  'Staff member deactivated for this association');
end $$;

revoke all on function public.deactivate_association_staff(uuid,uuid) from public;
grant execute on function public.deactivate_association_staff(uuid,uuid) to authenticated;
