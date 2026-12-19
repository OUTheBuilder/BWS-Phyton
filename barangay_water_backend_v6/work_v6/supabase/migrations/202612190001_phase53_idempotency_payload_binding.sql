-- Phase 53: bind an offline submission UUID to its complete reading payload.
-- A retry may be acknowledged as duplicate_request only when its immutable
-- reading payload matches the first accepted submission exactly.
do $migration$
declare
  v_definition text;
  v_old text := $old$
         v_existing.device_id <> v_device then
$old$;
  v_new text := $new$
         v_existing.device_id <> v_device or
         v_existing.device_captured_at is distinct from v_captured or
         v_existing.previous_reading is distinct from v_previous or
         v_existing.current_reading is distinct from v_current or
         v_existing.initial_current_reading is distinct from
           coalesce(nullif(v_item->>'initial_current_reading','')::numeric(14,3),v_current) or
         v_existing.local_edit_history is distinct from
           coalesce(v_item->'local_edit_history','[]'::jsonb) or
         v_existing.photo_storage_path is distinct from nullif(v_item->>'photo_storage_path','') or
         v_existing.comment is distinct from nullif(v_item->>'comment','') then
$new$;
begin
  select pg_get_functiondef('public.sync_meter_reading_submissions(jsonb)'::regprocedure)
    into v_definition;

  if position(v_old in v_definition) = 0 then
    raise exception 'Expected Phase 5 idempotency scope guard was not found; refusing to alter sync function';
  end if;
  if position(v_new in v_definition) > 0 then
    raise exception 'Phase 53 payload guard already exists; refusing duplicate rewrite';
  end if;

  v_definition := replace(v_definition, v_old, v_new);
  execute v_definition;
end
$migration$;
