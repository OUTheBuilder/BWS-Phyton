from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_supabase_offline_sync_cannot_promote_a_reading_after_bill_issuance():
    migration = (
        MIGRATIONS / "202612190002_phase54_lock_billed_readings_during_sync.sql"
    ).read_text(encoding="utf-8")
    latest_rule = (
        MIGRATIONS / "20261202105200_phase52_latest_valid_reading_wins.sql"
    ).read_text(encoding="utf-8")
    billing = (
        MIGRATIONS / "202611300003_phase3_billing_payments.sql"
    ).read_text(encoding="utf-8")

    # Phase 52 defines the approved latest-valid-capture-wins rule.
    latest_clause = (
        "where excluded.device_captured_at > public.meter_readings.device_captured_at"
    )
    assert latest_clause in latest_rule
    assert "A later or equal device-captured reading is already accepted" in latest_rule

    # Phase 54 must preserve that direction while adding the issued-bill guard.
    new_clause = (
        "where excluded.device_captured_at > public.meter_readings.device_captured_at\n"
        "      and not exists ("
    )
    assert "v_new text := $new$" in migration
    assert new_clause in migration
    assert "b.association_id = v_association" in migration
    assert "b.meter_reading_id = public.meter_readings.id" in migration
    assert "An accepted reading is locked because its bill has been issued or a later or equal capture is already accepted" in migration
    assert "Expected Phase 52 latest-reading conflict guard was not found" in migration

    # Confirm the schema uses the tenant-scoped bill-to-reading relationship.
    assert "meter_reading_id uuid not null" in billing
    assert "v_definition := replace(v_definition, v_old, v_new)" in migration
