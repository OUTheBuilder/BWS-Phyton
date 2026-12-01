from pathlib import Path


ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseDisconnectionApi.kt"
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_android_disconnection_rpc_contract_matches_backend():
    api = ANDROID.read_text(encoding="utf-8")
    phase9 = (MIGRATIONS / "202611300009_phase9_penalties_disconnection.sql").read_text(encoding="utf-8")
    phase27 = (MIGRATIONS / "202612010027_phase27_validate_disconnection_execution.sql").read_text(encoding="utf-8")

    for rpc in ("review_disconnection_request", "record_disconnection_execution"):
        assert f'rest/v1/rpc/{rpc}' in api
        assert f"function public.{rpc}(" in phase9
    for field in ("p_request_id", "p_approve", "p_note", "p_result"):
        assert field in api
        assert field in phase9
    assert "p_result is null or p_result not in ('disconnected','unable_to_disconnect')" in phase27


def test_disconnection_queue_fields_and_permission_gate_match_android():
    api = ANDROID.read_text(encoding="utf-8")
    view = (MIGRATIONS / "202611300026_phase26_disconnection_queue_view.sql").read_text(encoding="utf-8").lower()

    for field in ("association_id", "consumer_id", "account_number", "consumer_name", "status",
                  "reviewed_by_user_id", "executed_by_user_id", "execution_result"):
        assert field in api
        assert field in view
    for permission in ("disconnection.request", "disconnection.approve", "disconnection.execute"):
        assert permission in view


def test_disconnection_review_and_execution_are_permission_checked_and_audited():
    sql = (MIGRATIONS / "202611300009_phase9_penalties_disconnection.sql").read_text(encoding="utf-8").lower()
    for rpc, permission, audit_action in (
        ("review_disconnection_request", "disconnection.approve", "'disconnection.'||v_status"),
        ("record_disconnection_execution", "disconnection.execute", "'disconnection.execution.recorded'"),
    ):
        body = sql.split(f"create or replace function public.{rpc}(", 1)[1].split("$$;", 1)[0]
        assert f"has_association_permission(v_req.association_id,'{permission}')" in body
        assert "auth.uid()" in body
        assert "insert into public.audit_logs" in body
        assert audit_action in body
        assert "revoke all on function public." + rpc in sql
        assert "grant execute on function public." + rpc in sql
