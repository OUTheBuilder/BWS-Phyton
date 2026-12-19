from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_offline_sync_and_both_bill_generators_lock_the_same_period_row():
    sync_lock = (
        MIGRATIONS / "202612190003_phase55_serialize_reading_sync_with_billing.sql"
    ).read_text(encoding="utf-8")
    manual_billing = (
        MIGRATIONS / "202611300007_phase7_bill_generation.sql"
    ).read_text(encoding="utf-8")
    automatic_billing = (
        MIGRATIONS / "202612010044_phase44_automatic_bill_generation_after_final_reading.sql"
    ).read_text(encoding="utf-8")

    # Sync locks every referenced period in deterministic order before processing.
    assert "from public.billing_periods bp" in sync_lock
    assert "item.submission->>'association_id'" in sync_lock
    assert "item.submission->>'billing_period_id'" in sync_lock
    assert "as item(submission)" in sync_lock
    assert "bp.association_id = requested.association_id" in sync_lock
    assert "bp.id = requested.billing_period_id" in sync_lock
    assert "order by bp.association_id, bp.id" in sync_lock
    assert "for update of bp" in sync_lock
    replacement_body = sync_lock.split("v_new text := $new$", 1)[1].split("$new$", 1)[0]
    assert replacement_body.index("for update of bp") < replacement_body.index(
        "for v_item in select value from jsonb_array_elements(p_submissions) loop"
    )

    # Manual and automatic bill generation lock the same billing-period row.
    assert "where id=p_billing_period_id and association_id=p_association_id for update" in manual_billing
    assert "where id=p_billing_period_id and association_id=p_association_id" in automatic_billing
    assert "for update;" in automatic_billing

    # Fail closed unless Phase 52/54 protection remains in the target function.
    assert "where excluded.device_captured_at > public.meter_readings.device_captured_at" in sync_lock
    assert "b.meter_reading_id = public.meter_readings.id" in sync_lock
    assert "Expected Phase 52 latest-wins and Phase 54 bill-lock guards were not found" in sync_lock
