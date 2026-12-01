from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_android_route_assignment_rpc_contract_matches_backend():
    api = (ANDROID / "network" / "SupabaseReadingManagementApi.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300012_phase12_reading_schedules_routes.sql").read_text(encoding="utf-8")
    assert "rest/v1/rpc/assign_reader_consumer_route" in api
    assert "function public.assign_reader_consumer_route(" in sql
    for field in ("p_association_id", "p_reader_user_id", "p_consumer_ids"):
        assert field in api
        assert field in sql
    assert "reading.assignment.manage" in sql
    assert "route_order" in sql
    assert "reading.route.assigned" in sql


def test_android_device_review_contract_matches_backend_and_blocks_self_approval():
    api = (ANDROID / "network" / "SupabaseDeviceEnrollmentApi.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300013_phase13_device_enrollment.sql").read_text(encoding="utf-8")
    view = (MIGRATIONS / "202611300025_phase25_device_admin_view.sql").read_text(encoding="utf-8")
    for rpc in ("request_reading_device_enrollment", "review_reading_device"):
        assert f"rest/v1/rpc/{rpc}" in api
        assert f"function public.{rpc}(" in sql
    for field in ("p_association_id", "p_device_key", "p_device_name", "p_device_id", "p_approve", "p_note"):
        assert field in api
        assert field in sql
    assert "reading.device.approve" in sql
    assert "v_device.user_id=v_actor" in sql
    assert "insert into public.audit_logs" in sql
    assert "has_association_permission(d.association_id,'reading.device.approve')" in view


def test_device_admin_panel_only_offers_actions_for_reviewable_states():
    panel = (ANDROID / "SupabaseDeviceAdminPanel.kt").read_text(encoding="utf-8")
    assert 'device.status=="pending"' in panel
    assert 'device.status=="authorized"' in panel
    assert "reviewDevice" in panel
