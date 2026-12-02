-- Return the signed-in user's effective permission codes for one association.
-- The function only exposes permissions derived from the caller's own active assignments.
create or replace function public.get_my_effective_permissions(p_association_id uuid)
returns table(permission_code text)
language sql
stable
security definer
set search_path = public, auth
as $$
  select distinct perm.code
  from public.user_profiles profile
  join public.user_role_assignments ura on ura.user_id = profile.id
  join public.roles role_row on role_row.id = ura.role_id
  join public.role_permissions rp on rp.role_id = role_row.id
  join public.permissions perm on perm.id = rp.permission_id
  left join public.association_memberships membership
    on membership.user_id = profile.id
   and membership.association_id = p_association_id
   and membership.is_active
  left join public.associations association_row
    on association_row.id = p_association_id
  where profile.id = auth.uid()
    and profile.is_active
    and (
      role_row.scope = 'platform'
      or (
        role_row.scope = 'association'
        and role_row.association_id = p_association_id
        and membership.id is not null
      )
      or (
        role_row.scope = 'barangay'
        and role_row.barangay_id = association_row.barangay_id
        and membership.id is not null
      )
    );
$$;

revoke all on function public.get_my_effective_permissions(uuid) from public;
grant execute on function public.get_my_effective_permissions(uuid) to authenticated;
