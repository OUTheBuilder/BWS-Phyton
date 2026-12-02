from pathlib import Path


ORGANIZATIONS = Path(__file__).parents[1] / "app" / "api" / "organizations.py"


def test_association_creation_is_barangay_scoped_and_audited():
    source = ORGANIZATIONS.read_text(encoding="utf-8")

    assert '@router.post("/barangays/{barangay_id}/associations", status_code=201)' in source
    assert '_require_type(actor, "barangay_admin", "system_super_admin")' in source
    assert 'actor.account_type == "barangay_admin" and actor.barangay_id != barangay_id' in source
    assert 'Association(barangay_id=barangay.id, name=data.name' in source
    assert '"organization.association.create"' in source
    assert "db.commit()" in source


def test_association_admin_creation_is_limited_to_same_barangay_and_audited():
    source = ORGANIZATIONS.read_text(encoding="utf-8")

    assert '@router.post("/associations/{association_id}/admins", status_code=201)' in source
    assert '_require_type(actor, "barangay_admin")' in source
    assert 'actor.barangay_id != association.barangay_id' in source
    assert 'association_id=association.id, name="Association Admin"' in source
    assert 'account_type="association_admin"' in source
    assert 'association_id=association.id, summary=f"Created Association Admin {admin.username}"' in source
    assert "must_change_password=True" in source


def test_association_admin_is_created_with_catalog_permissions_and_membership_role_link():
    source = ORGANIZATIONS.read_text(encoding="utf-8")

    assert "for code, description in PERMISSION_CATALOG.items():" in source
    assert "RolePermission(role_id=role.id, permission_id=permission.id)" in source
    assert "UserRole(user_id=admin.id, role_id=role.id)" in source
    assert "_unique_username(db, data.username)" in source


def test_association_provisioning_rejects_inactive_or_missing_organizations():
    source = ORGANIZATIONS.read_text(encoding="utf-8")

    assert 'filter(Association.id == association_id, Association.is_active.is_(True))' in source
    assert 'HTTPException(404, "Association not found or inactive.")' in source
    assert 'filter(Barangay.id == barangay_id, Barangay.is_active.is_(True))' in source
    assert 'HTTPException(404, "Barangay not found or inactive.")' in source
