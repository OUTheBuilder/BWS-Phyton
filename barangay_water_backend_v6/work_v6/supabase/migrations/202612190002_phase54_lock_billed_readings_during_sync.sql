-- Phase 54: do not replace an accepted meter reading after its bill exists.
-- Match the FastAPI rule: a later offline capture after bill issuance is retained
-- as a duplicate submission for review, never used to mutate the billed reading.
do $migration$
declare
  v_definition text;
  v_old text := $old$
    where excluded.device_captured_at < public.meter_readings.device_captured_at
$old$;
  v_new text := $new$
    where excluded.device_captured_at < public.meter_readings.device_captured_at
      and not exists (
        select 1
        from public.bills b
        where b.association_id = v_association
          and b.meter_reading_id = public.meter_readings.id
      )
$new$;
  v_old_note text := 'An earlier or equal device-captured reading is already accepted';
  v_new_note text := 'An accepted reading is locked because its bill has been issued or an earlier or equal capture is already accepted';
begin
  select pg_get_functiondef('public.sync_meter_reading_submissions(jsonb)'::regprocedure)
    into v_definition;

  if position(v_old in v_definition) = 0 then
    raise exception 'Expected Phase 5 earliest-reading conflict guard was not found; refusing to alter sync function';
  end if;
  if position('b.meter_reading_id = public.meter_readings.id' in v_definition) > 0 then
    raise exception 'Phase 54 bill lock already exists; refusing duplicate rewrite';
  end if;
  if position(v_old_note in v_definition) = 0 then
    raise exception 'Expected duplicate resolution note was not found; refusing to alter sync function';
  end if;

  v_definition := replace(v_definition, v_old, v_new);
  v_definition := replace(v_definition, v_old_note, v_new_note);
  execute v_definition;
end
$migration$;
