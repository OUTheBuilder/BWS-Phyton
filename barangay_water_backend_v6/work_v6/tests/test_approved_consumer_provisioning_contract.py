from pathlib import Path

ROOT = Path(__file__).parents[1]
FUNCTION = ROOT / "supabase" / "functions" / "provision-approved-consumer" / "index.ts"


def test_login_provisioning_requires_association_permission_and_approved_application():
    source = FUNCTION.read_text(encoding="utf-8")
    assert 'required_permission: "consumer.manage"' in source
    assert '.eq("id", applicationId).eq("association_id", associationId)' in source
    assert 'application.status !== "approved"' in source
    assert "application.consumer_id" in source
    assert "application.account_number" in source


def test_login_provisioning_rejects_duplicate_or_mismatched_consumer():
    source = FUNCTION.read_text(encoding="utf-8")
    assert '.eq("consumer_id", application.consumer_id)' in source
    assert "A login already exists" in source
    assert '.eq("id", application.consumer_id).eq("association_id", associationId)' in source
    assert 'consumer.status !== "active"' in source
    assert "consumer.account_number !== application.account_number" in source


def test_login_provisioning_rolls_back_auth_and_membership_on_failure():
    source = FUNCTION.read_text(encoding="utf-8")
    assert "admin.auth.admin.deleteUser(userId)" in source
    assert 'admin.from("association_memberships").delete()' in source
    assert 'admin.from("user_profiles").delete()' in source
    assert "if (auditError)" in source


def test_login_provisioning_returns_one_time_password_and_requires_change():
    source = FUNCTION.read_text(encoding="utf-8")
    assert "crypto.getRandomValues(bytes)" in source
    assert "temporary_password: password" in source
    assert "must_change_password: true" in source
    assert "consumer.login.provisioned" in source
