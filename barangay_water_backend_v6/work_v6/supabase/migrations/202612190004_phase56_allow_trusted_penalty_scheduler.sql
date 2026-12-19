-- Phase 56: allow only trusted service-role and database scheduler contexts
-- to execute automatic overdue penalties without an interactive user identity.
create or replace function public.apply_overdue_penalties(p_association_id uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public', 'auth'
as $function$
declare
 v_actor uuid := auth.uid();
 v_trusted_scheduler boolean :=
   coalesce(auth.jwt()->>'role','') = 'service_role'
   or session_user in ('postgres','supabase_admin');
 v_settings public.association_billing_settings%rowtype;
 v_bill record;
 v_amount numeric(14,2);
 v_count integer:=0;
begin
 if v_actor is null and not v_trusted_scheduler then
   raise exception 'Authentication required' using errcode='28000';
 end if;
 if not v_trusted_scheduler
    and not public.has_association_permission(p_association_id,'penalty.manage') then
   raise exception 'Not authorized to apply penalties' using errcode='42501';
 end if;
 if not exists(select 1 from public.associations a where a.id=p_association_id and a.is_active) then
   raise exception 'Association is not active' using errcode='22023';
 end if;
 select * into v_settings from public.association_billing_settings where association_id=p_association_id;
 if not found then raise exception 'Billing settings are not configured' using errcode='22023'; end if;

 for v_bill in
   select b.* from public.bills b
   where b.association_id=p_association_id
    and b.status in ('issued','partially_paid')
    and now() > b.due_at + make_interval(days=>v_settings.grace_period_days)
    and not exists(select 1 from public.bill_penalties p where p.bill_id=b.id and p.penalty_type='automatic')
   order by b.due_at
   for update
 loop
   if v_settings.penalty_type='flat' then
     v_amount:=v_settings.penalty_value;
   else
     v_amount:=round(v_bill.total_amount*v_settings.penalty_value/100,2);
   end if;
   if v_amount>0 then
     insert into public.bill_penalties(association_id,bill_id,amount,penalty_type,description,days_overdue,created_by_user_id)
     values(p_association_id,v_bill.id,v_amount,'automatic','Automatic overdue penalty',
       greatest(0,current_date-v_bill.due_at::date),v_actor)
     on conflict do nothing;
     if found then v_count:=v_count+1; end if;
   end if;
 end loop;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(p_association_id,v_actor,
   case when v_trusted_scheduler then 'penalties.automatic.scheduler_applied' else 'penalties.automatic.applied' end,
   'association',p_association_id::text,
   format('Applied %s automatic overdue penalties',v_count));
 return jsonb_build_object('association_id',p_association_id,'penalties_created',v_count,
   'execution_context',case when v_trusted_scheduler then 'trusted_scheduler' else 'authorized_user' end);
end;
$function$;

revoke all on function public.apply_overdue_penalties(uuid) from public, anon;
grant execute on function public.apply_overdue_penalties(uuid) to authenticated, service_role;
