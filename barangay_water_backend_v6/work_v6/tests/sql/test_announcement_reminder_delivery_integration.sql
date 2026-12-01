-- Live PostgreSQL integration test for Phases 35 and 37.
-- Run only with a trusted database owner connection on a disposable/dev project.
-- The fixture and generated in-app reminder notifications are rolled back.
-- This exercises the real announcement trigger and scheduler-only delivery functions.

begin;

do $test$
declare
 v_barangay uuid := gen_random_uuid();
 v_association uuid := gen_random_uuid();
 v_consumer_user uuid := gen_random_uuid();
 v_consumer uuid := gen_random_uuid();
 v_announcement uuid := gen_random_uuid();
 v_delivered integer;
 v_pending integer;
begin
 insert into auth.users(id,aud,role,email,encrypted_password,created_at,updated_at,is_sso_user,is_anonymous)
 values(v_consumer_user,'authenticated','authenticated',v_consumer_user::text||'@reminder-test.invalid','',now(),now(),false,false);

 insert into public.user_profiles(id,first_name,last_name,account_type,is_active)
 values(v_consumer_user,'Reminder','Consumer','consumer',true);

 insert into public.barangays(id,name,municipality,province)
 values(v_barangay,'Reminder Integration Test','Test Municipality','Test Province');
 insert into public.associations(id,barangay_id,name)
 values(v_association,v_barangay,'Reminder Integration Association');
 insert into public.consumers(id,association_id,account_number,first_name,last_name,address,status)
 values(v_consumer,v_association,'REM-0001','Reminder','Consumer','Test Address','active');
 update public.user_profiles set consumer_id=v_consumer where id=v_consumer_user;

 insert into public.announcements(id,association_id,title,body,created_by_user_id,published_at,status)
 values(v_announcement,v_association,'Reminder integration','Reminder test body',v_consumer_user,now(),'published');

 select count(*) into v_pending from public.announcement_recipient_status
 where announcement_id=v_announcement and recipient_user_id=v_consumer_user and acknowledged_at is null;
 if v_pending<>1 then raise exception 'Expected one seeded recipient, got %',v_pending; end if;

 select public.deliver_announcement_reminders() into v_delivered;
 if v_delivered<>1 then raise exception 'Expected one reminder delivery, got %',v_delivered; end if;
 if not exists(select 1 from public.user_notifications where association_id=v_association
   and recipient_user_id=v_consumer_user and notification_type='announcement_reminder') then
  raise exception 'Announcement reminder notification was not created';
 end if;
 if not exists(select 1 from public.announcement_recipient_status where announcement_id=v_announcement
   and recipient_user_id=v_consumer_user and reminder_count=1 and last_reminded_at is not null) then
  raise exception 'Reminder timestamp/count was not updated';
 end if;

 update public.announcement_recipient_status set acknowledged_at=now()
 where announcement_id=v_announcement and recipient_user_id=v_consumer_user;
 select public.deliver_announcement_reminders() into v_delivered;
 if v_delivered<>0 then raise exception 'Acknowledged recipient was reminded again'; end if;
end
$test$;

rollback;
