-- Live PostgreSQL security integration test for Phase 49.
-- Run only with a trusted database owner connection on a disposable/dev project.
-- Verifies a staff profile cannot use the consumer self-service payment path
-- even if a consumer_id is attached to that staff profile. All fixtures roll back.

begin;

do $test$
declare
 v_barangay uuid:=gen_random_uuid();
 v_association uuid:=gen_random_uuid();
 v_staff uuid:=gen_random_uuid();
 v_consumer uuid:=gen_random_uuid();
 v_client_id uuid:=gen_random_uuid();
 v_result jsonb;
 v_payment_count integer;
begin
 insert into auth.users(id,aud,role,email,encrypted_password,created_at,updated_at,is_sso_user,is_anonymous)
 values(v_staff,'authenticated','authenticated',v_staff::text||'@phase49.invalid','',now(),now(),false,false);
 insert into public.user_profiles(id,first_name,last_name,account_type,is_active)
 values(v_staff,'Phase49','Staff','staff',true);
 insert into public.barangays(id,name,municipality,province)
 values(v_barangay,'Phase49 Test','Test Municipality','Test Province');
 insert into public.associations(id,barangay_id,name)
 values(v_association,v_barangay,'Phase49 Association');
 insert into public.consumers(id,association_id,account_number,first_name,last_name,address,status)
 values(v_consumer,v_association,'P49-0001','Phase49','Consumer','Test Address','active');
 update public.user_profiles set consumer_id=v_consumer where id=v_staff;

 perform set_config('request.jwt.claim.sub',v_staff::text,true);
 begin
  v_result:=public.submit_electronic_payment(
   v_association,v_consumer,null,1,'gcash','PHASE49-TEST',null,v_client_id
  );
  raise exception 'Security test failed: staff profile bypassed consumer-only self-service gate';
 exception when insufficient_privilege then
  if sqlerrm<>'Consumers may submit only their own payment proof' then raise; end if;
 end;

 select count(*) into v_payment_count from public.payments where client_transaction_id=v_client_id;
 if v_payment_count<>0 then raise exception 'Unauthorized payment row was created'; end if;
end
$test$;

rollback;
