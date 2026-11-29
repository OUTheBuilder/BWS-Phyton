from app.models.identity import User, Role
from app.core.permission_catalog import PERMISSION_CATALOG


def test_user_and_role_have_explicit_tenant_scope_fields():
    assert "barangay_id" in User.__table__.columns
    assert "association_id" in User.__table__.columns
    assert "scope" in Role.__table__.columns
    assert "barangay_id" in Role.__table__.columns
    assert "association_id" in Role.__table__.columns


def test_permission_catalog_contains_operational_permissions_only():
    assert "staff.create" in PERMISSION_CATALOG
    assert "payment.verify" in PERMISSION_CATALOG
    assert "audit.view" in PERMISSION_CATALOG
    assert "platform.organizations.manage" not in PERMISSION_CATALOG
