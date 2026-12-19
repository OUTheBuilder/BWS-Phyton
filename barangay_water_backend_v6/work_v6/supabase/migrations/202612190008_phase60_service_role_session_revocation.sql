-- Phase 60: privileged session revocation for the admin-assisted password reset flow.
create or replace function public.revoke_user_sessions(p_user_id uuid)
returns integer
language plpgsql
security definer
set search_path = auth, public
as $function$
declare
 v_role text := coalesce(auth.jwt()->>'role','');
 v_deleted integer := 0;
begin
 if v_role <> 'service_role' then
   raise exception 'Service role required' using errcode='42501';
 end if;
 delete from auth.sessions where user_id=p_user_id;
 get diagnostics v_deleted = row_count;
 return v_deleted;
end;
$function$;

revoke all on function public.revoke_user_sessions(uuid) from public, anon, authenticated;
grant execute on function public.revoke_user_sessions(uuid) to service_role;
