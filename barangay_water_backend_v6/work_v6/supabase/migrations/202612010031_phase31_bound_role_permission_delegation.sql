-- Phase 31: prevent association role managers from delegating permissions they do not hold.
-- Platform administrators remain able to assign any known permission.
create or replace function public.replace_association_role_permissions(
 p_association_id uuid,p_role_id uuid,p_permission_codes text[]
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_codes text[]; v_count integer;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'roles.permissions.manage') then
  raise exception 'Not authorized to edit role permissions' using errcode='42501'; end if;
 if not exists(select 1 from public.roles where id=p_role_id and scope='association' and association_id=p_association_id) then
  raise exception 'Role does not belong to this association' using errcode='22023'; end if;
 select coalesce(array_agg(distinct x),array[]::text[]) into v_codes
 from unnest(coalesce(p_permission_codes,'{}'::text[])) x
 where length(trim(x))>0;
 if exists(select 1 from unnest(v_codes) x left join public.permissions p on p.code=x where p.id is null) then
  raise exception 'One or more permission codes do not exist' using errcode='22023'; end if;

 -- Do not allow an association-scoped administrator to grant a permission
 -- that the acting user does not already hold in this association.
 if exists (
  select 1 from unnest(v_codes) x
  where not public.has_association_permission(p_association_id,x)
 ) then
  raise exception 'Cannot grant permissions beyond your own authority' using errcode='42501';
 end if;

 delete from public.role_permissions where role_id=p_role_id;
 insert into public.role_permissions(role_id,permission_id)
 select p_role_id,p.id from public.permissions p where p.code=any(v_codes);
 get diagnostics v_count=row_count;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'role.permissions.replaced','role',p_role_id::text,
  format('%s permissions assigned',v_count));
 return jsonb_build_object('role_id',p_role_id,'permission_codes',v_codes);
end $$;

revoke all on function public.replace_association_role_permissions(uuid,uuid,text[]) from public;
grant execute on function public.replace_association_role_permissions(uuid,uuid,text[]) to authenticated;
