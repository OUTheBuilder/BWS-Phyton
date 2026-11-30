-- Phase 5: authenticated, idempotent offline meter-reading synchronization.
insert into public.permissions(code, description) values
 ('meter.reading.submit','Submit offline or online meter readings'),
 ('meter.reading.read','View and work assigned meter-reading accounts')
on conflict (code) do nothing;

alter table public.reading_submissions
  add constraint reading_submissions_association_id_id_uq unique (association_id, id);

alter table public.reading_sync_events
  drop constraint if exists reading_sync_events_submission_id_fkey;
alter table public.reading_sync_events
  add constraint reading_sync_events_submission_same_association_fk
  foreign key (association_id, submission_id)
  references public.reading_submissions(association_id, id) on delete restrict;

create index if not exists reading_submissions_pending_idx
  on public.reading_submissions(association_id, status, received_at);

create or replace function public.sync_meter_reading_submissions(p_submissions jsonb)
returns jsonb language plpgsql security definer
set search_path = public, auth
as $$
declare
  v_actor uuid := auth.uid();
  v_item jsonb;
  v_count integer := 0;
  v_association uuid;
  v_consumer uuid;
  v_period uuid;
  v_device uuid;
  v_client_id uuid;
  v_captured timestamptz;
  v_previous numeric(14,3);
  v_current numeric(14,3);
  v_submission_id uuid;
  v_reading_id uuid;
  v_existing public.reading_submissions%rowtype;
  v_saved public.meter_readings%rowtype;
  v_status text;
  v_results jsonb := '[]'::jsonb;
begin
  if v_actor is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if jsonb_typeof(p_submissions) <> 'array' or jsonb_array_length(p_submissions) not between 1 and 100 then
    raise exception 'Submit a JSON array containing 1 to 100 readings' using errcode='22023';
  end if;

  for v_item in select value from jsonb_array_elements(p_submissions) loop
    v_count := v_count + 1;
    v_association := (v_item->>'association_id')::uuid;
    v_consumer := (v_item->>'consumer_id')::uuid;
    v_period := (v_item->>'billing_period_id')::uuid;
    v_device := (v_item->>'device_id')::uuid;
    v_client_id := (v_item->>'client_submission_id')::uuid;
    v_captured := (v_item->>'device_captured_at')::timestamptz;
    v_previous := (v_item->>'previous_reading')::numeric(14,3);
    v_current := (v_item->>'current_reading')::numeric(14,3);

    if v_association is null or v_consumer is null or v_period is null or v_device is null or
       v_client_id is null or v_captured is null or v_previous is null or v_current is null then
      raise exception 'Missing required fields in reading item %',v_count using errcode='22023';
    end if;
    if v_previous < 0 or v_current < v_previous then
      raise exception 'Invalid meter values in reading item %',v_count using errcode='22023';
    end if;
    if v_captured > now() + interval '10 minutes' then
      raise exception 'Device timestamp is too far in the future' using errcode='22023';
    end if;
    if not public.has_association_permission(v_association,'meter.reading.submit') then
      raise exception 'Not authorized for this association' using errcode='42501';
    end if;
    if not exists(select 1 from public.reading_devices d where d.id=v_device
      and d.association_id=v_association and d.user_id=v_actor and d.status='authorized') then
      raise exception 'Device is not authorized for this user and association' using errcode='42501';
    end if;
    if not exists(select 1 from public.billing_periods b where b.id=v_period
      and b.association_id=v_association and b.status in ('open','reading')) then
      raise exception 'Billing period is not open for readings' using errcode='22023';
    end if;
    if not exists(select 1 from public.consumers c where c.id=v_consumer
      and c.association_id=v_association and c.status='active') then
      raise exception 'Consumer is not active in this association' using errcode='22023';
    end if;
    if not exists(select 1 from public.reader_consumer_assignments a where
      a.association_id=v_association and a.reader_user_id=v_actor and a.consumer_id=v_consumer)
      and not public.has_association_permission(v_association,'meter.reading.read') then
      raise exception 'Consumer is not assigned to this reader' using errcode='42501';
    end if;

    select * into v_existing from public.reading_submissions s
      where s.client_submission_id=v_client_id for update;
    if found then
      if v_existing.association_id <> v_association or v_existing.consumer_id <> v_consumer or
         v_existing.billing_period_id <> v_period or v_existing.meter_reader_user_id <> v_actor or
         v_existing.device_id <> v_device then
        raise exception 'Client submission ID reused for a different submission' using errcode='23505';
      end if;
      v_results := v_results || jsonb_build_array(jsonb_build_object(
        'client_submission_id',v_client_id,'submission_id',v_existing.id,
        'reading_id',v_existing.linked_reading_id,'status',v_existing.status,'duplicate_request',true));
      continue;
    end if;

    insert into public.reading_submissions(client_submission_id,association_id,consumer_id,
      billing_period_id,meter_reader_user_id,device_id,previous_reading,current_reading,
      device_captured_at,initial_current_reading,local_edit_history,photo_storage_path,comment,status)
    values(v_client_id,v_association,v_consumer,v_period,v_actor,v_device,v_previous,v_current,
      v_captured,coalesce(nullif(v_item->>'initial_current_reading','')::numeric(14,3),v_current),
      coalesce(v_item->'local_edit_history','[]'::jsonb),
      nullif(v_item->>'photo_storage_path',''),nullif(v_item->>'comment',''),'RECEIVED')
    returning id into v_submission_id;

    insert into public.meter_readings(association_id,consumer_id,billing_period_id,
      meter_reader_user_id,previous_reading,current_reading,device_captured_at,
      meter_photo_storage_path,comment,sync_status)
    values(v_association,v_consumer,v_period,v_actor,v_previous,v_current,v_captured,
      nullif(v_item->>'photo_storage_path',''),nullif(v_item->>'comment',''),'synced')
    on conflict(association_id,consumer_id,billing_period_id) do update set
      meter_reader_user_id=excluded.meter_reader_user_id,
      previous_reading=excluded.previous_reading,current_reading=excluded.current_reading,
      device_captured_at=excluded.device_captured_at,
      meter_photo_storage_path=excluded.meter_photo_storage_path,
      comment=excluded.comment,received_at=now(),sync_status='synced'
    where excluded.device_captured_at < public.meter_readings.device_captured_at
    returning * into v_saved;

    if found then
      v_reading_id := v_saved.id;
      update public.reading_submissions set status='DUPLICATE',
        linked_reading_id=v_reading_id,
        resolution_note='Superseded by an earlier valid device-captured reading'
      where association_id=v_association and consumer_id=v_consumer
        and billing_period_id=v_period and id<>v_submission_id
        and linked_reading_id=v_reading_id and status='ACCEPTED';
      update public.reading_submissions set status='ACCEPTED',
        linked_reading_id=v_reading_id,
        resolution_note='Accepted as earliest valid device-captured reading'
      where id=v_submission_id;
      v_status := 'ACCEPTED';
    else
      select id into v_reading_id from public.meter_readings
      where association_id=v_association and consumer_id=v_consumer and billing_period_id=v_period;
      update public.reading_submissions set status='DUPLICATE',
        linked_reading_id=v_reading_id,
        resolution_note='An earlier or equal device-captured reading is already accepted'
      where id=v_submission_id;
      v_status := 'DUPLICATE';
    end if;

    insert into public.reading_sync_events(association_id,submission_id,actor_user_id,event_type,details)
    values(v_association,v_submission_id,v_actor,
      case when v_status='ACCEPTED' then 'READING_ACCEPTED' else 'DUPLICATE_FLAGGED' end,
      'Reading synchronized through authenticated RPC');
    update public.reading_devices set last_seen_at=now()
      where id=v_device and association_id=v_association;

    v_results := v_results || jsonb_build_array(jsonb_build_object(
      'client_submission_id',v_client_id,'submission_id',v_submission_id,
      'reading_id',v_reading_id,'status',v_status,'duplicate_request',false));
  end loop;
  return jsonb_build_object('processed',v_count,'results',v_results);
end;
$$;
revoke all on function public.sync_meter_reading_submissions(jsonb) from public;
grant execute on function public.sync_meter_reading_submissions(jsonb) to authenticated;
