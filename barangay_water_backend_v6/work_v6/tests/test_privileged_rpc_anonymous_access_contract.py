from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_privileged_rpc_migration_revokes_anon_and_trigger_only_receipt_function():
    sql = (
        MIGRATIONS / "202612190006_phase58_revoke_anon_privileged_rpc_execution.sql"
    ).read_text(encoding="utf-8")
    assert "from public, anon" in sql
    assert "issue_verified_payment_receipt() from public, anon, authenticated, service_role" in sql
    assert "alter view public.association_staff_directory set (security_invoker = true)" in sql
    assert "to authenticated" in sql
