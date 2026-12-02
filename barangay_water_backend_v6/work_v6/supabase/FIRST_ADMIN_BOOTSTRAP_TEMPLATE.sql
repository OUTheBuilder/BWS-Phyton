-- FIRST ADMIN BOOTSTRAP TEMPLATE
-- Run in Supabase SQL Editor ONLY after migrations 001-022 have succeeded.
-- First create/confirm the administrator Auth user in Supabase Dashboard > Authentication > Users.
-- Replace every value below with the real barangay, municipality, province,
-- association, and the exact email of that Auth user before running.
-- Repeat with the same Auth email for each association the administrator manages.

do $$
declare
  v_barangay_name text := 'REPLACE_WITH_BARANGAY_NAME';
  v_municipality text := 'REPLACE_WITH_MUNICIPALITY';
  v_province text := 'REPLACE_WITH_PROVINCE';
  v_association_name text := 'REPLACE_WITH_ASSOCIATION_NAME';
  v_admin_email text := 'REPLACE_WITH_CONFIRMED_AUTH_EMAIL';
  v_first_name text := 'REPLACE_WITH_ADMIN_FIRST_NAME';
  v_last_name text := 'REPLACE_WITH_ADMIN_LAST_NAME';
  v_admin_id uuid;
  v_barangay_id uuid;
  v_association_id uuid;
  v_admin_role_id uuid;
begin
  if v_barangay_name like 'REPLACE_%' or v_municipality like 'REPLACE_%'
     or v_province like 'REPLACE_%' or v_association_name like 'REPLACE_%'
     or v_admin_email like 'REPLACE_%' or v_first_name like 'REPLACE_%'
     or v_last_name like 'REPLACE_%' then
    raise exception 'Replace all template values before running this script';
  end if;

  select id into v_admin_id from auth.users where lower(email)=lower(v_admin_email);
  if v_admin_id is null then
    raise exception 'Auth user % does not exist. Create/confirm it in Supabase Auth first.',v_admin_email;
  end if;

  select id into v_barangay_id from public.barangays
   where lower(name)=lower(v_barangay_name)
     and lower(municipality)=lower(v_municipality)
     and lower(province)=lower(v_province)
   limit 1;
  if v_barangay_id is null then
    insert into public.barangays(name,municipality,province)
    values(v_barangay_name,v_municipality,v_province)
    returning id into v_barangay_id;
  end if;

  select id into v_association_id from public.associations
   where barangay_id=v_barangay_id and lower(name)=lower(v_association_name)
   limit 1;
  if v_association_id is null then
    insert into public.associations(barangay_id,name)
    values(v_barangay_id,v_association_name)
    returning id into v_association_id;
  end if;

  insert into public.user_profiles(
    id,username,first_name,last_name,account_type,is_active,must_change_password
  ) values (
    v_admin_id,v_admin_email,v_first_name,v_last_name,'staff',true,false
  ) on conflict(id) do nothing;

  if not exists(
    select 1 from public.user_profiles
    where id=v_admin_id and account_type='staff' and consumer_id is null and is_active
  ) then
    raise exception 'Existing profile is not an active staff profile; resolve it manually before bootstrap';
  end if;

  insert into public.association_memberships(user_id,association_id,is_active)
  values(v_admin_id,v_association_id,true)
  on conflict(user_id,association_id) do update set is_active=true;

  -- Ensure the standard Association Admin permission catalog exists even when
  -- this is the first association created after migrations have been applied.
  insert into public.permissions(code,description) values
   ('roles.manage','Create association-scoped staff roles'),
   ('roles.permissions.manage','Assign permission codes to association roles'),
   ('staff.account.create','Create staff accounts'),
   ('staff.manage','Deactivate staff membership in an association'),
   ('consumer.manage','Manage association consumers'),
   ('consumer.read','Read association consumer records'),
   ('consumer.selfie.upload','Upload consumer selfie'),
   ('reading.schedule.manage','Manage meter reading schedules'),
   ('reading.assignment.manage','Manage meter reading assignments'),
   ('reading.request','Request meter readings'),
   ('reading.device.approve','Approve reader devices'),
   ('announcement.manage','Manage association announcements'),
   ('announcement.reply','Reply to announcements'),
   ('announcement.comment.moderate','Moderate announcement comments'),
   ('announcement.comment.delete.approve','Approve announcement comment deletion'),
   ('billing.manage','Manage billing operations'),
   ('payment.read','Read association payment records'),
   ('payment.cash.record','Record cash payments'),
   ('payment.verify','Verify electronic payments'),
   ('payment.settings.manage','Manage association payment settings'),
   ('penalty.manage','Manage bill penalties'),
   ('disconnection.request','Request consumer disconnection'),
   ('disconnection.approve','Approve disconnection requests'),
   ('disconnection.execute','Record disconnection execution'),
   ('meter.reading.correct.approve','Approve meter reading corrections'),
   ('audit.read','Read association audit history')
  on conflict(code) do nothing;

  -- Phase 21 seeds roles for associations that exist at migration time.
  -- This bootstrap may create a new association later, so ensure its admin role
  -- and the standard admin permission set exist here as well.
  insert into public.roles(scope,barangay_id,association_id,name)
  values('association',v_barangay_id,v_association_id,'Association Admin')
  on conflict do nothing;

  select id into v_admin_role_id from public.roles
   where scope='association' and association_id=v_association_id and name='Association Admin';
  if v_admin_role_id is null then
    raise exception 'Could not create or find Association Admin role.';
  end if;

  insert into public.role_permissions(role_id,permission_id)
  select v_admin_role_id,p.id
  from public.permissions p
  where p.code=any(array[
   'roles.manage','roles.permissions.manage','staff.account.create','staff.manage',
   'consumer.manage','consumer.read','consumer.selfie.upload',
   'reading.schedule.manage','reading.assignment.manage','reading.request','reading.device.approve',
   'announcement.manage','announcement.reply','announcement.comment.moderate','announcement.comment.delete.approve',
   'billing.manage','payment.read','payment.cash.record','payment.verify','payment.settings.manage',
   'penalty.manage','disconnection.request','disconnection.approve','disconnection.execute',
   'meter.reading.correct.approve','audit.read'
  ])
  on conflict do nothing;

  insert into public.user_role_assignments(user_id,role_id)
  values(v_admin_id,v_admin_role_id)
  on conflict(user_id,role_id) do nothing;

  insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
  values(v_association_id,v_admin_id,'bootstrap.association_admin','user',v_admin_id::text,
    'Initial Association Admin membership and role assigned through project-owner SQL bootstrap');

  raise notice 'Bootstrap complete. Barangay ID: %, Association ID: %, Admin user ID: %',
    v_barangay_id,v_association_id,v_admin_id;
end $$;
