-- Phase 45: let authorized association staff configure automatic bill due dates.
create or replace function public.save_bill_due_days_after_issue(
 p_association_id uuid,p_due_days integer
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not public.has_association_permission(p_association_id,'billing.settings.manage') then
  raise exception 'Not authorized to manage billing settings' using errcode='42501';
 end if;
 if p_due_days not between 1 and 90 then
  raise exception 'Bill due days must be between 1 and 90' using errcode='22023';
 end if;

 insert into public.association_billing_settings(
  association_id,bill_due_days_after_issue,updated_by_user_id,updated_at
 ) values(p_association_id,p_due_days,auth.uid(),now())
 on conflict(association_id) do update set
  bill_due_days_after_issue=excluded.bill_due_days_after_issue,
  updated_by_user_id=auth.uid(),updated_at=now();

 insert into public.audit_logs(
  association_id,actor_user_id,action,entity_type,entity_id,change_summary
 ) values(
  p_association_id,auth.uid(),'billing.due_days.updated',
  'association_billing_settings',p_association_id::text,
  format('Set automatic bill due date to %s days after issue',p_due_days)
 );

 return jsonb_build_object(
  'association_id',p_association_id,
  'bill_due_days_after_issue',p_due_days,
  'updated_at',now()
 );
end;
$$;

revoke all on function public.save_bill_due_days_after_issue(uuid,integer)
 from public,anon;
grant execute on function public.save_bill_due_days_after_issue(uuid,integer)
 to authenticated;
