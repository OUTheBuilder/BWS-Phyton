-- Phase 13: reader device enrollment and explicit administrator approval.
insert into public.permissions(code,description) values
 ('reading.device.enroll','Register a meter-reading device for the signed-in reader'),
 ('reading.device.approve','Approve or revoke meter-reading devices')
on conflict(code) do nothing;

create or replace function public.request_reading_device_enrollment(
 p_association_id uuid,p_device_key text,p_device_name text
) returns uuid language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_id uuid; v_owner uuid; v_status text;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not public.has_association_permission(p_association_id,'reading.device.enroll') or
    not public.has_association_permission(p_association_id,'meter.reading.submit') then
  raise exception 'Only an authorized meter reader can enroll a device' using errcode='42501'; end if;
 if length(trim(coalesce(p_device_key,''))) not between 16 and 128 or
    length(trim(coalesce(p_device_name,''))) not between 1 and 120 then
  raise exception 'Device key or name is invalid' using errcode='22023'; end if;

 select id,user_id,status into v_id,v_owner,v_status
 from public.reading_devices
 where association_id=p_association_id and device_key=trim(p_device_key)
 for update;
 if found then
  if v_owner<>v_actor then
   raise exception 'Device key is already registered to another user' using errcode='23505';
  end if;
  -- Repeated taps must never revoke an already approved device.
  if v_status in ('authorized','pending') then return v_id; end if;
  update public.reading_devices set device_name=trim(p_device_name),status='pending',
   authorized_at=null,authorized_by_user_id=null where id=v_id;
 else
  insert into public.reading_devices(association_id,user_id,device_key,device_name,status)
  values(p_association_id,v_actor,trim(p_device_key),trim(p_device_name),'pending')
  returning id into v_id;
 end if;

 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
  related_entity_type,related_entity_id,created_by_user_id)
 select p_association_id,m.user_id,'Meter-reader device approval needed',
  'A meter reader registered a device that needs approval.','device_approval',
  'reading_device',v_id,v_actor
 from public.association_memberships m
 join public.user_profiles p on p.id=m.user_id
 join public.user_role_assignments ura on ura.user_id=m.user_id
 join public.roles r on r.id=ura.role_id and r.scope='association' and r.association_id=p_association_id
 join public.role_permissions rp on rp.role_id=r.id
 join public.permissions perm on perm.id=rp.permission_id and perm.code='reading.device.approve'
 where m.association_id=p_association_id and m.is_active and p.is_active;
 return v_id;
end $$;

create or replace function public.review_reading_device(
 p_device_id uuid,p_approve boolean,p_note text default null
) returns jsonb language plpgsql security definer set search_path=public,auth as $$
declare v_actor uuid:=auth.uid(); v_device public.reading_devices%rowtype; v_status text;
begin
 if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select * into v_device from public.reading_devices where id=p_device_id for update;
 if not found then raise exception 'Device not found' using errcode='P0002'; end if;
 if not public.has_association_permission(v_device.association_id,'reading.device.approve') then
  raise exception 'Not authorized to approve reader devices' using errcode='42501'; end if;
 if v_device.status not in ('pending','authorized') then
  raise exception 'Device cannot be approved or revoked from its current state' using errcode='22023'; end if;
 if v_device.user_id=v_actor then raise exception 'A reader cannot approve their own device' using errcode='42501'; end if;
 v_status:=case when p_approve then 'authorized' else 'revoked' end;
 update public.reading_devices set status=v_status,
  authorized_at=case when p_approve then now() else null end,
  authorized_by_user_id=v_actor where id=p_device_id;
 insert into public.audit_logs(association_id,actor_user_id,action,entity_type,entity_id,change_summary)
 values(v_device.association_id,v_actor,'reading.device.'||v_status,'reading_device',p_device_id::text,coalesce(p_note,''));
 insert into public.user_notifications(association_id,recipient_user_id,title,body,notification_type,
  related_entity_type,related_entity_id,created_by_user_id)
 values(v_device.association_id,v_device.user_id,
  case when p_approve then 'Meter-reading device approved' else 'Meter-reading device revoked' end,
  coalesce(p_note,case when p_approve then 'Your device can now synchronize readings.' else 'Your device cannot synchronize readings.' end),
  'device_status','reading_device',p_device_id,v_actor);
 return jsonb_build_object('device_id',p_device_id,'status',v_status,'reviewed_by',v_actor);
end $$;

revoke all on function public.request_reading_device_enrollment(uuid,text,text) from public;
revoke all on function public.review_reading_device(uuid,boolean,text) from public;
grant execute on function public.request_reading_device_enrollment(uuid,text,text) to authenticated;
grant execute on function public.review_reading_device(uuid,boolean,text) to authenticated;
