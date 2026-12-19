from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_supabase_offline_sync_cannot_promote_a_reading_after_bill_issuance():
    migration = (
        MIGRATIONS / "202612190002_phase54_lock_billed_readings_during_sync.sql"
    ).read_text(encoding="utf-8")
    sync = (
        MIGRATIONS / "202611300005_phase5_reading_sync.sql"
    ).read_text(encoding="utf-8")
    billing = (
        MIGRATIONS / "202611300003_phase3_billing_payments.sql"
    ).read_text(encoding="utf-8")

    # The lock must be associated with the exact tenant and accepted reading.
    assert "public.bills b" in migration
    assert "b.association_id = v_association" in migration
    assert "b.meter_reading_id = public.meter_readings.id" in migration
    assert "and not exists (" in migration

    # Confirm the underlying schema uses this bill-to-reading relationship and
    # that the migration patches the earliest-capture-wins conflict clause.
    assert "meter_reading_id uuid not null" in billing
    assert "where excluded.device_captured_at < public.meter_readings.device_captured_at" in sync
    assert "v_definition := replace(v_definition, v_old, v_new)" in migration
    assert "bill has been issued" in migration
