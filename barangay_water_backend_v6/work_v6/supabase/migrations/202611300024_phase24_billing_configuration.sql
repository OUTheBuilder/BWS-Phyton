-- Phase 24: permission-checked rate-plan and billing-policy configuration.
insert into public.permissions(code,description) values
 ('billing.rate.manage','Create and update association water rate plans'),
 ('billing.settings.manage','Manage association billing grace period and penalty settings')
on conflict(code) do nothing;

create or replace function public.save_association_rate_plan(
 p_association_id uuid,p_name text,p_rate_per_cubic_meter numeric,
 p_minimum_charge numeric,p_maintenance_fee numeric
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_id uuid; v_version integer;
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'billing.rate.manage') then
  raise exception 'Not authorized to manage rate plans' using errcode='42501'; end if;
 if length(trim(coalesce(p_name,''))) not between 1 and 100 or
    p_rate_per_cubic_meter<0 or p_minimum_charge<0 or p_maintenance_fee<0 then
  raise exception 'Rate plan values are invalid' using errcode='22023'; end if;
 select coalesce(max(version),0)+1 into v_version from public.rate_plans
 where association_id=p_association_id;
 update public.rate_plans set is_active=false
 where association_id=p_association_id and is_active;
 insert into public.rate_plans(association_id,name,version,rate_per_cubic_meter,minimum_charge,maintenance_fee,is_active)
 values(p_association_id,trim(p_name),v_version,p_rate_per_cubic_meter,p_minimum_charge,p_maintenance_fee,true)
 returning id into v_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,auth.uid(),'billing.rate_plan.updated','rate_plan',v_id::text,
  format('Created rate plan version %s',v_version));
 return v_id;
end $$;

create or replace function public.save_association_billing_settings(
 p_association_id uuid,p_grace_period_days integer,p_penalty_type text,p_penalty_value numeric
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'billing.settings.manage') then
  raise exception 'Not authorized to manage billing settings' using errcode='42501'; end if;
 if p_grace_period_days<0 or p_penalty_type not in ('flat','percentage') or p_penalty_value<0 then
  raise exception 'Billing settings are invalid' using errcode='22023'; end if;
 insert into public.association_billing_settings(association_id,grace_period_days,penalty_type,penalty_value,updated_by_user_id,updated_at)
 values(p_association_id,p_grace_period_days,p_penalty_type,p_penalty_value,auth.uid(),now())
 on conflict(association_id) do update set grace_period_days=excluded.grace_period_days,
 penalty_type=excluded.penalty_type,penalty_value=excluded.penalty_value,
 updated_by_user_id=auth.uid(),updated_at=now();
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,auth.uid(),'billing.settings.updated','association_billing_settings',
 p_association_id::text,'Updated grace period and overdue penalty rules');
 return jsonb_build_object('association_id',p_association_id,'updated_at',now());
end $$;

revoke all on function public.save_association_rate_plan(uuid,text,numeric,numeric,numeric) from public;
revoke all on function public.save_association_billing_settings(uuid,integer,text,numeric) from public;
grant execute on function public.save_association_rate_plan(uuid,text,numeric,numeric,numeric) to authenticated;
grant execute on function public.save_association_billing_settings(uuid,integer,text,numeric) to authenticated;
