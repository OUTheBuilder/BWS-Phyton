from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "20261202105200_phase52_latest_valid_reading_wins.sql"


def test_reading_sync_conflict_resolution_uses_latest_valid_capture_time():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "where excluded.device_captured_at > public.meter_readings.device_captured_at" in sql
    assert "accepted as latest valid device-captured reading" in sql
    assert "superseded by a later valid device-captured reading" in sql
    assert "a later or equal device-captured reading is already accepted" in sql


def test_migration_fails_closed_if_expected_function_body_changed():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "if position(" in sql
    assert "refusing to rewrite function" in sql
