-- Phase 14: authenticated initial-password completion.
-- The password itself is changed through Supabase Auth; this RPC only clears
-- the profile's first-login flag for the currently authenticated user.
create or replace function public.mark_initial_password_changed()
returns void language plpgsql security definer set search_path=public,auth as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 -- Supabase Auth updates auth.users.updated_at when a password is changed.
 -- Do not allow a client to clear the first-login flag without changing its password.
 if not exists (
   select 1 from auth.users u
   join public.user_profiles p on p.id=u.id
   where u.id=auth.uid() and p.is_active and u.updated_at>p.created_at
 ) then
  raise exception 'Change your Supabase Auth password before completing first login' using errcode='42501';
 end if;
 update public.user_profiles set must_change_password=false where id=auth.uid() and is_active;
 if not found then raise exception 'Active user profile not found' using errcode='P0002'; end if;
end $$;

revoke all on function public.mark_initial_password_changed() from public;
grant execute on function public.mark_initial_password_changed() to authenticated;
