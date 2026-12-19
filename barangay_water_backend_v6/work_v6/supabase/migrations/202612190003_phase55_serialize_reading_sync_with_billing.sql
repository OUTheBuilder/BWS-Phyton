-- Phase 55: serialize offline reading sync with manual and automatic bill generation.
-- All three workflows lock the same billing_periods row. This prevents a sync
-- upsert from passing the bill-existence check while a bill is being issued.
do $migration$
declare
  v_definition text;
  v_old text := $old$
  for v_item in select value from jsonb_array_elements(p_submissions) loop
$old$;
  v_new text := $new$
  -- Lock every referenced billing period in a stable order before processing
  -- the batch. Bill-generation RPCs use FOR UPDATE on these same rows.
  perform bp.id
  from public.billing_periods bp
  join (
    select distinct
      (item.submission->>'association_id')::uuid as association_id,
      (item.submission->>'billing_period_id')::uuid as billing_period_id
    from jsonb_array_elements(p_submissions) as item(submission)
  ) requested
    on bp.association_id = requested.association_id
   and bp.id = requested.billing_period_id
  order by bp.association_id, bp.id
  for update of bp;

  for v_item in select value from jsonb_array_elements(p_submissions) loop
$new$;
begin
  select pg_get_functiondef('public.sync_meter_reading_submissions(jsonb)'::regprocedure)
    into v_definition;

  if position(v_old in v_definition) = 0 then
    raise exception 'Expected Phase 54 sync loop was not found; refusing to add billing-period locks';
  end if;
  if position('for update of bp' in lower(v_definition)) > 0 then
    raise exception 'Phase 55 billing-period lock already exists; refusing duplicate rewrite';
  end if;
  if position('where excluded.device_captured_at > public.meter_readings.device_captured_at' in v_definition) = 0
     or position('b.meter_reading_id = public.meter_readings.id' in v_definition) = 0 then
    raise exception 'Expected Phase 52 latest-wins and Phase 54 bill-lock guards were not found';
  end if;

  v_definition := replace(v_definition, v_old, v_new);
  execute v_definition;
end
$migration$;
