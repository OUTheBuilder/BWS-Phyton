-- Phase 37: deliver pending announcement reminders into each recipient's in-app inbox.
-- Supabase pg_cron uses UTC; 00:00 and 12:00 UTC are 08:00 and 20:00 in the Philippines.
create or replace function public.deliver_announcement_reminders()
returns integer
language plpgsql
security definer
set search_path=public,auth,pg_catalog
as $$
declare
 v_item record;
 v_delivered integer:=0;
begin
 if current_user not in ('postgres','supabase_admin') then
  raise exception 'Database scheduler context required' using errcode='42501';
 end if;

 for v_item in
  select * from public.prepare_announcement_reminders()
 loop
  insert into public.user_notifications(
   association_id,recipient_user_id,title,body,notification_type,
   related_entity_type,related_entity_id
  ) values(
   v_item.association_id,v_item.recipient_user_id,
   v_item.title,left(v_item.body,3000),'announcement_reminder',
   'announcement',v_item.announcement_id
  );
  v_delivered:=v_delivered+1;
 end loop;
 return v_delivered;
end $$;

revoke all on function public.deliver_announcement_reminders() from public,anon,authenticated;
grant execute on function public.deliver_announcement_reminders() to postgres;

do $$
begin
 if exists(select 1 from cron.job where jobname='bws-announcement-reminders-twice-daily') then
  perform cron.unschedule('bws-announcement-reminders-twice-daily');
 end if;
 perform cron.schedule(
  'bws-announcement-reminders-twice-daily',
  '0 0,12 * * *',
  'select public.deliver_announcement_reminders();'
 );
end $$;
