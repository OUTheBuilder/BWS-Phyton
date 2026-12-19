from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_supabase_sync_retry_is_bound_to_the_complete_original_payload():
    migration = (
        MIGRATIONS / "202612190001_phase53_idempotency_payload_binding.sql"
    ).read_text(encoding="utf-8")

    # The migration must locate the existing sync RPC and fail closed if the
    # expected Phase 5 guard has drifted, rather than silently doing nothing.
    assert "public.sync_meter_reading_submissions(jsonb)" in migration
    assert "if position(v_old in v_definition) = 0 then" in migration
    assert "refusing to alter sync function" in migration
    assert "v_definition := replace(v_definition, v_old, v_new)" in migration

    # Reusing a submission UUID with a changed reading payload must not be
    # treated as an idempotent retry.
    for field in (
        "device_id",
        "device_captured_at",
        "previous_reading",
        "current_reading",
        "initial_current_reading",
        "local_edit_history",
        "photo_storage_path",
        "comment",
    ):
        assert f"v_existing.{field}" in migration

    assert "is distinct from" in migration
    assert "coalesce(v_item->'local_edit_history','[]'::jsonb)" in migration
