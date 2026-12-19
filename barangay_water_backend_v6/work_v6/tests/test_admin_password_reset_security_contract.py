from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"
FUNCTION = ROOT / "supabase" / "functions" / "admin-reset-account-password" / "index.ts"


def test_admin_password_reset_requires_scoped_permission_and_revokes_sessions():
    edge = FUNCTION.read_text(encoding="utf-8")
    migration = (
        MIGRATIONS / "202612190008_phase60_service_role_session_revocation.sql"
    ).read_text(encoding="utf-8")

    assert 'target.account_type === "consumer" ? "consumer.manage" : "staff.manage"' in edge
    assert "association_memberships" in edge
    assert "temporary_password" in edge
    assert "must_change_password: true" in edge
    assert 'admin.rpc("revoke_user_sessions"' in edge
    assert "auth.jwt()->>'role' <> 'service_role'" in migration
    assert "delete from auth.sessions where user_id=p_user_id" in migration
    assert "to service_role" in migration
    assert "from public, anon, authenticated" in migration
