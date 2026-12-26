from pathlib import Path

ROOT = Path(__file__).parents[1]
FUNCTIONS = ROOT / "supabase" / "functions"


def test_public_association_directory_exposes_only_active_public_labels():
    source = (FUNCTIONS / "public-associations" / "index.ts").read_text()
    assert 'req.method !== "GET"' in source
    assert '.eq("is_active", true)' in source
    assert '.select("id,name,barangays(name)")' in source
    assert "service" in source
    assert "contact_number" not in source
    assert "account_number" not in source
    # The function may mention the consumer application in comments, but must not expose consumer data fields.\n    assert "consumer_id" not in source.lower()\n    assert "account_number" not in source.lower()


def test_public_application_endpoint_keeps_auth_and_rate_limit_server_side():
    source = (FUNCTIONS / "create-consumer-application" / "index.ts").read_text()
    assert "SUPABASE_SERVICE_ROLE_KEY" in source
    assert "consume_consumer_application_rate_limit" in source
    assert "status: \"pending\"" in source
    assert "No consumer login has been created" in source
