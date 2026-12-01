from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "20261201133000_phase51_pin_authorization_helper_search_paths.sql"


def test_authorization_helpers_use_empty_search_path():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert sql.count("set search_path = ''") == 3
    for signature in [
        "public.has_association_permission(uuid, text)",
        "public.has_platform_role()",
        "public.is_association_member(uuid)",
    ]:
        assert f"alter function {signature} set search_path = ''" in sql


def test_authorization_helper_migration_does_not_change_grants_or_policy_logic():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "revoke" not in sql
    assert "grant" not in sql
    assert "create policy" not in sql
    assert "drop policy" not in sql
