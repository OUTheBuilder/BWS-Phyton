-- Phase 6: audited reading corrections and approval workflow.
insert into public.permissions(code, description) values
 ('meter.reading.correct','Request meter-reading corrections'),
 ('meter.reading.correct.approve','Approve or reject meter-reading corrections')
on conflict (code) do nothing;

create index if not exists reading_corrections_reader_history_idx
  on public.reading_corrections(association_id,reading_id,requested_by_user_id,requested_at);

create or replace function public.request_meter_reading_correction(
  p_reading_id uuid,
  p_new_value numeric,
  p_reason text,
  p_client_correction_id uuid
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid := auth.uid();
  v_reading public.meter_readings%rowtype;
  v_count integer;
  v_moved_on boolean;
  v_requires boolean;
  v_correction_id uuid;
  v_existing public.reading_corrections%rowtype;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if p_reading_id is null or p_client_correction_id is null or
     p_new_value is null or p_new_value < 0 or length(trim(coalesce(p_reason,''))) < 3 then
    raise exception 'Reading, correction ID, valid value, and reason are required' using errcode='22023';
  end if;

  select * into v_existing from public.reading_corrections
    where client_correction_id=p_client_correction_id for update;
  if found then
    if v_existing.requested_by_user_id <> v_actor or v_existing.reading_id <> p_reading_id then
      raise exception 'Correction ID already used by another request' using errcode='23505';
    end if;
    return jsonb_build_object('correction_id',v_existing.id,'status',v_existing.status,
      'requires_approval',v_existing.requires_approval,'duplicate_request',true);
  end if;

  select * into v_reading from public.meter_readings where id=p_reading_id for update;
  if not found then raise exception 'Reading not found' using errcode='P0002'; end if;
  if not public.has_association_permission(v_reading.association_id,'meter.reading.correct') then
    raise exception 'Not authorized to correct readings in this association' using errcode='42501';
  end if;
  if v_reading.meter_reader_user_id <> v_actor then
    raise exception 'Only the original meter reader may request this correction' using errcode='42501';
  end if;
  if p_new_value < v_reading.previous_reading then
    raise exception 'Corrected reading cannot be below the previous reading' using errcode='22023';
  end if;

  select count(*) into v_count from public.reading_corrections
    where reading_id=p_reading_id and requested_by_user_id=v_actor;
  select exists(select 1 from public.meter_readings later
    where later.association_id=v_reading.association_id
      and later.billing_period_id=v_reading.billing_period_id
      and later.meter_reader_user_id=v_actor
      and later.device_captured_at > v_reading.device_captured_at) into v_moved_on;

  v_requires := (v_count >= 3) or v_moved_on;
  insert into public.reading_corrections(
    client_correction_id,association_id,reading_id,requested_by_user_id,
    old_value,new_value,reason,edit_number,requires_approval,status,
    device_captured_at,requested_at,applied_at
  ) values (
    p_client_correction_id,v_reading.association_id,p_reading_id,v_actor,
    v_reading.current_reading,p_new_value,trim(p_reason),v_count+1,v_requires,
    case when v_requires then 'PENDING' else 'APPLIED' end,
    v_reading.device_captured_at,now(),case when v_requires then null else now() end
  ) returning id into v_correction_id;

  if not v_requires then
    update public.meter_readings set current_reading=p_new_value
      where id=p_reading_id;
  end if;

  insert into public.reading_sync_events(association_id,actor_user_id,event_type,details)
  values(v_reading.association_id,v_actor,
    case when v_requires then 'CORRECTION_PENDING_APPROVAL' else 'CORRECTION_APPLIED' end,
    format('Reading correction %s; edit number %s',v_correction_id,v_count+1));

  return jsonb_build_object('correction_id',v_correction_id,
    'status',case when v_requires then 'PENDING' else 'APPLIED' end,
    'requires_approval',v_requires,'edit_number',v_count+1,
    'moved_on',v_moved_on);
end;
$$;

create or replace function public.review_meter_reading_correction(
  p_correction_id uuid,
  p_approve boolean,
  p_review_note text
) returns jsonb
language plpgsql security definer
set search_path=public,auth
as $$
declare
  v_actor uuid := auth.uid();
  v_correction public.reading_corrections%rowtype;
  v_reading public.meter_readings%rowtype;
  v_status text;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  select * into v_correction from public.reading_corrections
    where id=p_correction_id for update;
  if not found then raise exception 'Correction request not found' using errcode='P0002'; end if;
  if not public.has_association_permission(v_correction.association_id,'meter.reading.correct.approve') then
    raise exception 'Not authorized to review reading corrections' using errcode='42501';
  end if;
  if v_correction.status <> 'PENDING' then
    raise exception 'Correction request is no longer pending' using errcode='22023';
  end if;
  if v_correction.requested_by_user_id=v_actor then
    raise exception 'A user cannot approve their own correction' using errcode='42501';
  end if;

  select * into v_reading from public.meter_readings
    where id=v_correction.reading_id for update;
  if p_approve then
    if v_reading.current_reading <> v_correction.old_value then
      raise exception 'Reading changed after this request; manual reconciliation is required' using errcode='40001';
    end if;
    update public.meter_readings set current_reading=v_correction.new_value
      where id=v_reading.id;
    v_status := 'APPROVED';
  else
    v_status := 'REJECTED';
  end if;

  update public.reading_corrections set status=v_status,
    reviewed_by_user_id=v_actor,reviewed_at=now()
    where id=p_correction_id;
  insert into public.reading_sync_events(association_id,actor_user_id,event_type,details)
  values(v_correction.association_id,v_actor,'CORRECTION_'||v_status,
    concat('Correction ',p_correction_id,': ',coalesce(p_review_note,'No review note')));

  return jsonb_build_object('correction_id',p_correction_id,'status',v_status,
    'reviewed_by',v_actor);
end;
$$;

revoke all on function public.request_meter_reading_correction(uuid,numeric,text,uuid) from public;
revoke all on function public.review_meter_reading_correction(uuid,boolean,text) from public;
grant execute on function public.request_meter_reading_correction(uuid,numeric,text,uuid) to authenticated;
grant execute on function public.review_meter_reading_correction(uuid,boolean,text) to authenticated;
