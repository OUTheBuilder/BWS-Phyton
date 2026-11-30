-- Phase 16: treasurer-managed GCash/Maya association payment settings.
insert into public.permissions(code,description) values
 ('payment.settings.manage','Manage association GCash and Maya payment account numbers')
on conflict(code) do nothing;

create or replace function public.save_association_payment_settings(
 p_association_id uuid,p_gcash_number text,p_maya_number text
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid();
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'payment.settings.manage') then
  raise exception 'Not authorized to manage association payment accounts' using errcode='42501'; end if;
 if nullif(trim(coalesce(p_gcash_number,'')),'') is null and
    nullif(trim(coalesce(p_maya_number,'')),'') is null then
  raise exception 'At least one GCash or Maya account number is required' using errcode='22023'; end if;
 if (nullif(trim(coalesce(p_gcash_number,'')),'') is not null and length(trim(p_gcash_number))<7) or
    (nullif(trim(coalesce(p_maya_number,'')),'') is not null and length(trim(p_maya_number))<7) then
  raise exception 'Payment account numbers must contain at least 7 characters' using errcode='22023'; end if;
 insert into public.association_payment_settings(association_id,gcash_number,maya_number,updated_by_user_id,updated_at)
 values(p_association_id,nullif(trim(p_gcash_number),''),nullif(trim(p_maya_number),''),v_actor,now())
 on conflict(association_id) do update set
  gcash_number=excluded.gcash_number,maya_number=excluded.maya_number,
  updated_by_user_id=v_actor,updated_at=now();
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,'payment.settings.updated','association_payment_settings',
  p_association_id::text,'Association GCash/Maya payment account settings updated');
 return jsonb_build_object('association_id',p_association_id,'updated_by',v_actor,'updated_at',now());
end $$;

revoke all on function public.save_association_payment_settings(uuid,text,text) from public;
grant execute on function public.save_association_payment_settings(uuid,text,text) to authenticated;
