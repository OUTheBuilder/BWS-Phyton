-- Phase 58: explicitly remove anonymous execution from newly restored privileged RPCs.
-- Authenticated RPCs retain their caller/association permission checks.
revoke all on function public.assign_reader_consumer_route(uuid,uuid,uuid[]) from public, anon;
revoke all on function public.complete_meter_reading_request(uuid,text) from public, anon;
revoke all on function public.create_association_role(uuid,text) from public, anon;
revoke all on function public.create_meter_reading_request(uuid,uuid,text) from public, anon;
revoke all on function public.deactivate_association_staff(uuid,uuid) from public, anon;
revoke all on function public.get_my_effective_permissions(uuid) from public, anon;
revoke all on function public.replace_association_role_permissions(uuid,uuid,text[]) from public, anon;
revoke all on function public.review_electronic_payment_for_bill(uuid,uuid,boolean,text,numeric) from public, anon;
revoke all on function public.save_association_billing_settings(uuid,integer,text,numeric) from public, anon;
revoke all on function public.save_association_payment_settings(uuid,text,text) from public, anon;
revoke all on function public.save_association_rate_plan(uuid,text,numeric,numeric,numeric) from public, anon;
revoke all on function public.save_association_reading_schedule(uuid,text,integer,integer,date) from public, anon;

-- This function is invoked only by the payments trigger, never by a client RPC.
revoke all on function public.issue_verified_payment_receipt() from public, anon, authenticated, service_role;

-- The staff directory uses explicit caller permission checks and should also obey
-- the querying user's base-table RLS policies.
alter view public.association_staff_directory set (security_invoker = true);

grant execute on function public.assign_reader_consumer_route(uuid,uuid,uuid[]) to authenticated;
grant execute on function public.complete_meter_reading_request(uuid,text) to authenticated;
grant execute on function public.create_association_role(uuid,text) to authenticated;
grant execute on function public.create_meter_reading_request(uuid,uuid,text) to authenticated;
grant execute on function public.deactivate_association_staff(uuid,uuid) to authenticated;
grant execute on function public.get_my_effective_permissions(uuid) to authenticated;
grant execute on function public.replace_association_role_permissions(uuid,uuid,text[]) to authenticated;
grant execute on function public.review_electronic_payment_for_bill(uuid,uuid,boolean,text,numeric) to authenticated;
grant execute on function public.save_association_billing_settings(uuid,integer,text,numeric) to authenticated;
grant execute on function public.save_association_payment_settings(uuid,text,text) to authenticated;
grant execute on function public.save_association_rate_plan(uuid,text,numeric,numeric,numeric) to authenticated;
grant execute on function public.save_association_reading_schedule(uuid,text,integer,integer,date) to authenticated;
