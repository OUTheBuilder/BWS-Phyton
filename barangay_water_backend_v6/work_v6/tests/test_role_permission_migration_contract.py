from pathlib import Path


MIGRATIONS = Path(__file__).parents[1] / "supabase" / "migrations"
PHASE1 = MIGRATIONS / "202611300001_phase1_foundation.sql"
PHASE32 = MIGRATIONS / "202612010032_phase32_audit_role_permission_codes.sql"


def test_role_permission_migration_preserves_authorization_guards():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "auth.uid()" in sql
    assert "has_association_permission(p_association_id,'roles.permissions.manage')" in sql
    assert "not public.has_association_permission(p_association_id,x)" in sql
    assert "cannot grant permissions beyond your own authority" in sql
    assert "scope='association'" in sql
    assert "association_id=p_association_id" in sql


def test_platform_role_bypass_is_preserved_by_shared_permission_helper():
    sql = PHASE1.read_text(encoding="utf-8").lower()

    helper = sql.split("create or replace function public.has_association_permission(", 1)[1]
    helper = helper.split("$$;", 1)[0]

    assert "public.has_platform_role() or exists (" in helper
    assert "perm.code = required_permission" in helper


def test_role_permission_migration_audits_exact_assigned_codes():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "'assigned_permission_codes',v_codes" in sql
    assert "'role.permissions.replaced'" in sql
    assert "jsonb_build_object('assigned_permission_codes',v_codes,'count',v_count)::text" in sql


def test_role_permission_function_is_not_publicly_executable():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "revoke all on function public.replace_association_role_permissions(uuid,uuid,text[]) from public" in sql
    assert "grant execute on function public.replace_association_role_permissions(uuid,uuid,text[]) to authenticated" in sql


def test_role_permission_migration_rejects_unknown_codes_and_requires_role_scope():
    sql = PHASE32.read_text(encoding="utf-8").lower()

    assert "one or more permission codes do not exist" in sql
    assert "on p.code=x" in sql
    assert "where id=p_role_id and scope='association' and association_id=p_association_id" in sql
