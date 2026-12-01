-- Live PostgreSQL integration test for Phases 44-46.
-- Run only with a trusted database owner connection on a disposable/dev project.
-- All fixture rows are created inside one transaction and rolled back at the end.
-- This test deliberately exercises the real database triggers and functions.

begin;

do $test$
declare
 v_barangay uuid := gen_random_uuid();
 v_association uuid := gen_random_uuid();
 v_reader uuid := gen_random_uuid();
 v_consumer_user uuid := gen_random_uuid();
 v_consumer uuid := gen_random_uuid();
 v_period uuid := gen_random_uuid();
 v_rate uuid := gen_random_uuid();
 v_reading uuid := gen_random_uuid();
 v_correction uuid := gen_random_uuid();
 v_bill_count integer;
 v_result jsonb;
begin
 insert into auth.users(id,aud,role,email,encrypted_password,created_at,updated_at,is_sso_user,is_anonymous)
 values
 (v_reader,'authenticated','authenticated',v_reader::text||'@integration.invalid','',now(),now(),false,false),
 (v_consumer_user,'authenticated','authenticated',v_consumer_user::text||'@integration.invalid','',now(),now(),false,false);

 insert into public.user_profiles(id,first_name,last_name,account_type,is_active)
 values(v_reader,'Integration','Reader','staff',true),
 (v_consumer_user,'Integration','Consumer','consumer',true);

 insert into public.barangays(id,name,municipality,province)
 values(v_barangay,'Integration Test','Test Municipality','Test Province');
 insert into public.associations(id,barangay_id,name)
 values(v_association,v_barangay,'Integration Test Association');
 insert into public.consumers(id,association_id,account_number,first_name,last_name,address,status)
 values(v_consumer,v_association,'IT-0001','Test','Consumer','Test Address','active');
 update public.user_profiles set consumer_id=v_consumer where id=v_consumer_user;

 insert into public.billing_periods(id,association_id,period_code,starts_on,ends_on,status)
 values(v_period,v_association,'IT-2026-12','2026-12-01','2026-12-31','reading');
 insert into public.rate_plans(id,association_id,name,version,rate_per_cubic_meter,minimum_charge,maintenance_fee,is_active)
 values(v_rate,v_association,'Integration Rate',1,10,20,5,true);
 insert into public.association_billing_settings(association_id,grace_period_days,penalty_type,penalty_value,bill_due_days_after_issue)
 values(v_association,0,'flat',0,14);

 insert into public.meter_readings(id,association_id,consumer_id,billing_period_id,meter_reader_user_id,
 previous_reading,current_reading,device_captured_at,sync_status)
 values(v_reading,v_association,v_consumer,v_period,v_reader,10,12,now(),'pending');

 insert into public.reading_corrections(id,association_id,reading_id,requested_by_user_id,
 old_value,new_value,reason,edit_number,requires_approval,status,device_captured_at)
 values(v_correction,v_association,v_reading,v_reader,12,13,'Integration test correction',4,true,'PENDING',now());

 -- The reading must not issue a bill while its correction remains pending.
 update public.meter_readings set sync_status='synced' where id=v_reading;
 select count(*) into v_bill_count from public.bills where association_id=v_association;
 if v_bill_count<>0 then raise exception 'Bill issued while correction was pending'; end if;

 -- Applying the corrected value still must wait until the correction status changes.
 update public.meter_readings set current_reading=13 where id=v_reading;
 select count(*) into v_bill_count from public.bills where association_id=v_association;
 if v_bill_count<>0 then raise exception 'Bill issued before correction review'; end if;

 -- Phase 46 retries generation after the pending correction is approved.
 update public.reading_corrections set status='APPROVED' where id=v_correction;
 select count(*) into v_bill_count from public.bills where association_id=v_association;
 if v_bill_count<>1 then raise exception 'Expected exactly one bill after approval, got %',v_bill_count; end if;

 -- A repeat call must not create a duplicate bill.
 select public.try_auto_generate_bills_for_period(v_association,v_period) into v_result;
 if coalesce((v_result->>'bills_created')::integer,-1)<>0 then
  raise exception 'Idempotency failed on second generation call: %',v_result;
 end if;

 if not exists(select 1 from public.user_notifications where association_id=v_association
   and recipient_user_id=v_consumer_user and notification_type='bill_issued') then
  raise exception 'Consumer bill notification was not created';
 end if;
 if not exists(select 1 from public.audit_logs where association_id=v_association
   and action='billing.period.auto_generated') then
  raise exception 'Automatic billing audit event was not created';
 end if;
end
$test$;

rollback;
