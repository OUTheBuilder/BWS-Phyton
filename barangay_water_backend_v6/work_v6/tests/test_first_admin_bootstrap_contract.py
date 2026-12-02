from pathlib import Path


BOOTSTRAP = Path(__file__).parents[1] / "supabase" / "FIRST_ADMIN_BOOTSTRAP_TEMPLATE.sql"


def test_first_admin_bootstrap_seeds_permissions_and_association_admin_role():
    sql = BOOTSTRAP.read_text(encoding="utf-8").lower()

    assert "insert into public.permissions(code,description)" in sql
    assert "'roles.manage'" in sql
    assert "'roles.permissions.manage'" in sql
    assert "insert into public.roles(scope,barangay_id,association_id,name)" in sql
    assert "'association admin'" in sql
    assert "insert into public.role_permissions(role_id,permission_id)" in sql
    assert "insert into public.user_role_assignments(user_id,role_id)" in sql


def test_first_admin_bootstrap_is_idempotent_for_catalog_and_role_links():
    sql = BOOTSTRAP.read_text(encoding="utf-8").lower()

    assert "on conflict(code) do nothing" in sql
    assert "on conflict do nothing" in sql
    assert "on conflict(user_id,role_id) do nothing" in sql


def test_first_admin_bootstrap_requires_existing_auth_identity_and_staff_profile():
    sql = BOOTSTRAP.read_text(encoding="utf-8").lower()

    assert "from auth.users where lower(email)=lower(v_admin_email)" in sql
    assert "auth user % does not exist" in sql
    assert "existing profile is not an active staff profile" in sql
