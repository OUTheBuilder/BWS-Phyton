from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network"


def test_android_approved_consumer_api_targets_approval_only_endpoint():
    source = (ANDROID / "SupabaseApprovedConsumerProvisioningApi.kt").read_text(encoding="utf-8")
    assert '@POST("functions/v1/provision-approved-consumer")' in source
    assert "val association_id: String" in source
    assert "val application_id: String" in source
    assert "temporary_password: String" in source
    assert "must_change_password: Boolean" in source
    assert "ProvisionApprovedConsumerRequest" in source


def test_approved_consumer_edge_function_does_not_accept_client_identity_fields():
    function = (ROOT / "supabase" / "functions" / "provision-approved-consumer" / "index.ts").read_text(encoding="utf-8")
    assert 'String(input.application_id ?? "")' in function
    assert '.eq("id", applicationId).eq("association_id", associationId)' in function
    assert 'application.status !== "approved"' in function
    assert 'required_permission: "consumer.manage"' in function
    assert 'action: "consumer.login.provisioned"' in function
