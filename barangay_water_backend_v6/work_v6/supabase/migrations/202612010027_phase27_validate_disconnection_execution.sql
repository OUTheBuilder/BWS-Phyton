-- Phase 27: reject missing disconnection execution outcomes at the database boundary.
-- Keep the approved-request and permission checks from phase 9, and make the
-- result validation NULL-safe (SQL three-valued logic otherwise skips NOT IN).
create or replace function public.record_disconnection_execution(
 p_request_id uuid,p_result text,p_note text
) returns jsonb language plpgsql security definer
set search_path=public,auth
as $$
declare
 v_actor uuid:=auth.uid();
 v_req public.disconnection_requests%rowtype;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_result is null or p_result not in ('disconnected','unable_to_disconnect') then
   raise exception 'Invalid execution result' using errcode='22023';
 end if;
 select * into v_req from public.disconnection_requests where id=p_request_id for update;
 if not found then raise exception 'Request not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_req.association_id,'disconnection.execute') then
   raise exception 'Not authorized to execute disconnection' using errcode='42501';
 end if;
 if v_req.status<>'approved' then raise exception 'Only approved requests can be executed' using errcode='22023'; end if;
 update public.disconnection_requests set
   status=case when p_result='disconnected' then 'completed' else 'failed' end,
   executed_by_user_id=v_actor,executed_at=now(),execution_result=p_result,execution_note=p_note
 where id=p_request_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_req.association_id,v_actor,'disconnection.execution.recorded','disconnection_request',
   p_request_id::text,p_result||': '||coalesce(p_note,''));
 return jsonb_build_object('request_id',p_request_id,'result',p_result,'recorded_by',v_actor,'recorded_at',now());
end;
$$;

revoke all on function public.record_disconnection_execution(uuid,text,text) from public;
grant execute on function public.record_disconnection_execution(uuid,text,text) to authenticated;
