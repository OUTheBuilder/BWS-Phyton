-- Phase 52: align synced reading conflict resolution with the latest-valid-input rule.
-- Preserve every submission; only change which timestamp wins the single current reading.
do $migration$
declare
  v_definition text;
begin
  select pg_get_functiondef('public.sync_meter_reading_submissions(jsonb)'::regprocedure)
    into v_definition;

  if position('where excluded.device_captured_at < public.meter_readings.device_captured_at' in v_definition) = 0 then
    raise exception 'Expected reading-sync timestamp comparison was not found; refusing to rewrite function';
  end if;

  v_definition := replace(
    v_definition,
    'where excluded.device_captured_at < public.meter_readings.device_captured_at',
    'where excluded.device_captured_at > public.meter_readings.device_captured_at'
  );
  v_definition := replace(
    v_definition,
    'Superseded by an earlier valid device-captured reading',
    'Superseded by a later valid device-captured reading'
  );
  v_definition := replace(
    v_definition,
    'Accepted as earliest valid device-captured reading',
    'Accepted as latest valid device-captured reading'
  );
  v_definition := replace(
    v_definition,
    'An earlier or equal device-captured reading is already accepted',
    'A later or equal device-captured reading is already accepted'
  );

  execute v_definition;
end
$migration$;
