-- Phase 21: association role administration and staff directory.
insert into public.permissions(code,description) values
 ('roles.manage','Create association-scoped staff roles'),
 ('roles.permissions.manage','Assign permission codes to association roles'),
 ('staff.manage','Deactivate staff membership in an association')
on conflict(code) do nothing;

-- Ensure each association has a standard admin role with the management permissions.
insert into public.roles(scope,barangay_id,association_id,name)
select 'association',a.barangay_id,a.id,'Association Admin'
from public.associations a
on conflict do nothing;

insert into public.role_permissions(role_id,permission_id)
select r.id,p.id
from public.roles r
join public.permissions p on p.code=any(array[
 'roles.manage','roles.permissions.manage','staff.account.create','staff.manage',
 'consumer.manage','consumer.read','consumer.selfie.upload',
 'reading.schedule.manage','reading.assignment.manage','reading.request','reading.device.approve',
 'announcement.manage','announcement.reply','announcement.comment.moderate','announcement.comment.delete.approve',
 'billing.manage','payment.read','payment.cash.record','payment.verify','payment.settings.manage',
 'penalty.manage','disconnection.request','disconnection.approve','disconnection.execute',
 'meter.reading.correct.approve','audit.read'
])
where r.scope='association' and r.name='Association Admin'
on conflict do nothing;

create or replace function public.create_association_role(
 p_association_id uuid,p_role_name text
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_barangay uuid; v_role uuid;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'roles.manage') then
  raise exception 'Not authorized to create association roles' using errcode='42501'; end if;
 if length(trim(coalesce(p_role_name,''))) not between 2 and 80 then
  raise exception 'Role name must contain 2 to 80 characters' using errcode='22023'; end if;
 select barangay_id into v_barangay from public.associations where id=p_association_id;
 if v_barangay is null then raise exception 'Association not found' using errcode='P0002'; end if;
 insert into public.roles(scope,barangay_id,association_id,name)
 values('association',v_barangay,p_association_id,trim(p_role_name))
 returning id into v_role;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'role.created','role',v_role::text,trim(p_role_name));
 return v_role;
end $$;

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
 delete from public.role_permissions where role_id=p_role_id;
 insert into public.role_permissions(role_id,permission_id)
 select p_role_id,p.id from public.permissions p where p.code=any(v_codes);
 get diagnostics v_count=row_count;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'role.permissions.replaced','role',p_role_id::text,
  format('%s permissions assigned',v_count));
 return jsonb_build_object('role_id',p_role_id,'permission_codes',v_codes);
end $$;

create or replace function public.deactivate_association_staff(
 p_association_id uuid,p_staff_user_id uuid
) returns void language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid();
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'staff.manage') then
  raise exception 'Not authorized to deactivate association staff' using errcode='42501'; end if;
 if p_staff_user_id=v_actor then raise exception 'You cannot deactivate your own association membership' using errcode='42501'; end if;
 update public.association_memberships set is_active=false
 where association_id=p_association_id and user_id=p_staff_user_id and is_active;
 if not found then raise exception 'Active staff membership not found' using errcode='P0002'; end if;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'staff.membership.deactivated','user',p_staff_user_id::text,
  'Staff member deactivated for this association');
end $$;

create or replace view public.association_staff_directory as
select
 m.association_id,p.id as id,p.username,p.first_name,p.middle_name,p.last_name,p.is_active,
 p.must_change_password,r.id as role_id,r.name as role
from public.association_memberships m
join public.user_profiles p on p.id=m.user_id
left join public.user_role_assignments ura on ura.user_id=p.id
left join public.roles r on r.id=ura.role_id and r.scope='association' and r.association_id=m.association_id
where m.is_active and p.account_type='staff'
 and public.has_association_permission(m.association_id,'staff.account.create');

grant select on public.association_staff_directory to authenticated;
revoke all on function public.create_association_role(uuid,text) from public;
revoke all on function public.replace_association_role_permissions(uuid,uuid,text[]) from public;
revoke all on function public.deactivate_association_staff(uuid,uuid) from public;
grant execute on function public.create_association_role(uuid,text) to authenticated;
grant execute on function public.replace_association_role_permissions(uuid,uuid,text[]) to authenticated;
grant execute on function public.deactivate_association_staff(uuid,uuid) to authenticated;
