from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_automatic_penalty_rpc_allows_only_authenticated_permission_or_trusted_scheduler():
    sql = (
        MIGRATIONS / "202612190004_phase56_allow_trusted_penalty_scheduler.sql"
    ).read_text(encoding="utf-8")

    assert "auth.uid()" in sql
    assert "coalesce(auth.jwt()->>'role','') = 'service_role'" in sql
    assert "session_user in ('postgres','supabase_admin')" in sql
    assert "not v_trusted_scheduler" in sql
    assert "has_association_permission(p_association_id,'penalty.manage')" in sql
    assert "created_by_user_id)" in sql
    assert "'penalties.automatic.scheduler_applied'" in sql
    assert "revoke all on function public.apply_overdue_penalties(uuid) from public, anon" in sql
