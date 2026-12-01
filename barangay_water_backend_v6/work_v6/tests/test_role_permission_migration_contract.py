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


def test_phase21_privileged_role_admin_rpcs_have_auth_checks_and_restricted_execute():
    sql = (MIGRATIONS / "202611300021_phase21_staff_role_admin.sql").read_text(encoding="utf-8").lower()
    functions = {
        "create_association_role": ("roles.manage", "uuid,text"),
        "deactivate_association_staff": ("staff.manage", "uuid,uuid"),
    }
    for name, (permission, signature) in functions.items():
        marker = "create or replace function public." + name + "("
        body = sql.split(marker, 1)[1].split("$$;", 1)[0]
        assert "auth.uid()" in body
        assert "has_association_permission(p_association_id,'" + permission + "')" in body
        assert "security definer set search_path=public,auth" in body
        assert "revoke all on function public." + name + "(" + signature + ") from public" in sql
        assert "grant execute on function public." + name + "(" + signature + ") to authenticated" in sql


def test_phase21_staff_deactivation_prevents_self_deactivation():
    sql = (MIGRATIONS / "202611300021_phase21_staff_role_admin.sql").read_text(encoding="utf-8").lower()
    body = sql.split("create or replace function public.deactivate_association_staff(", 1)[1].split("$$;", 1)[0]
    assert "p_staff_user_id=v_actor" in body
    assert "you cannot deactivate your own association membership" in body


def test_phase33_staff_deactivation_only_targets_active_staff_accounts():
    sql = (MIGRATIONS / "202612010033_phase33_staff_deactivation_target_guard.sql").read_text(encoding="utf-8").lower()
    body = sql.split("create or replace function public.deactivate_association_staff(", 1)[1].split("$$;", 1)[0]
    assert "p.account_type='staff'" in body
    assert "and p.is_active" in body
    assert "m.association_id=p_association_id" in body
    assert "m.user_id=p_staff_user_id" in body
    assert "active staff membership not found" in body


def test_phase34_creates_protected_audit_log_used_by_privileged_workflows():
    sql = (MIGRATIONS / "202612010034_phase34_audit_log_foundation.sql").read_text(encoding="utf-8").lower()

    for column in ("association_id", "actor_user_id", "action", "entity_type", "entity_id", "change_summary", "created_at"):
        assert column in sql
    assert "enable row level security" in sql
    assert "has_association_permission(association_id, 'audit.read')" in sql
    assert "revoke all on public.audit_logs from anon, authenticated" in sql
    assert "grant select on public.audit_logs to authenticated" in sql
