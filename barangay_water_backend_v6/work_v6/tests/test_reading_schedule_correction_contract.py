from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_android_reading_schedule_contract_matches_backend_validation_and_audit():
    api = (ANDROID / "network" / "SupabaseReadingManagementApi.kt").read_text(encoding="utf-8")
    panel = (ANDROID / "SupabaseReadingSchedulePanel.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300012_phase12_reading_schedules_routes.sql").read_text(encoding="utf-8")
    assert "rest/v1/rpc/save_association_reading_schedule" in api
    assert "function public.save_association_reading_schedule(" in sql
    for field in ("p_association_id", "p_schedule_name", "p_day_of_month", "p_interval_days", "p_starts_on"):
        assert field in api
        assert field in sql
    assert "reading.schedule.manage" in sql
    assert "update public.association_reading_schedules set is_active=false" in sql
    assert "reading.schedule.updated" in sql
    assert "day.toIntOrNull()?.let { it in 1..31 }" in panel
    assert "interval.toIntOrNull()?.let { it in 1..366 }" in panel


def test_android_reading_correction_review_contract_matches_backend_guards():
    api = (ANDROID / "network" / "SupabaseReadingCorrectionApi.kt").read_text(encoding="utf-8")
    panel = (ANDROID / "SupabaseReadingCorrectionPanel.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300006_phase6_reading_corrections.sql").read_text(encoding="utf-8")
    assert "rest/v1/rpc/review_meter_reading_correction" in api
    assert "function public.review_meter_reading_correction(" in sql
    for field in ("p_correction_id", "p_approve", "p_review_note"):
        assert field in api
        assert field in sql
    assert "meter.reading.correct.approve" in sql
    assert "v_correction.requested_by_user_id=v_actor" in sql
    assert "v_reading.current_reading <> v_correction.old_value" in sql
    assert "reviewed_by_user_id=v_actor,reviewed_at=now()" in sql
    assert "Approve correction" in panel
    assert "Reject correction" in panel
