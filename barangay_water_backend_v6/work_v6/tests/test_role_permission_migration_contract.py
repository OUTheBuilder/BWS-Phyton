from pathlib import Path


MIGRATIONS = Path(__file__).parents[1] / "supabase" / "migrations"
PHASE32 = MIGRATIONS / "202612010032_phase32_audit_role_permission_codes.sql"


def test_role_permission_migration_preserves_authorization_guards():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "auth.uid()" in sql
    assert "has_association_permission(p_association_id,'roles.permissions.manage')" in sql
    assert "not public.has_association_permission(p_association_id,x)" in sql
    assert "cannot grant permissions beyond your own authority" in sql
    assert "scope='association'" in sql
    assert "association_id=p_association_id" in sql


def test_role_permission_migration_audits_exact_assigned_codes():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "'assigned_permission_codes',v_codes" in sql
    assert "'role.permissions.replaced'" in sql
    assert "jsonb_build_object('assigned_permission_codes',v_codes,'count',v_count)::text" in sql
