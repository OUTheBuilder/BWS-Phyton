from pathlib import Path

ROOT = Path(__file__).parents[1]
FUNCTION = ROOT / "supabase" / "functions" / "create-consumer-application" / "index.ts"


def test_public_application_requires_valid_active_association_and_required_selfie():
    source = FUNCTION.read_text(encoding="utf-8")
    assert 'eq("is_active", true)' in source
    assert '["image/jpeg", "image/png", "image/webp"]' in source
    assert "MAX_SELFIE_BYTES = 5 * 1024 * 1024" in source
    assert "A valid JPEG, PNG, or WebP selfie up to 5 MB is required" in source


def test_application_upload_is_private_scoped_and_rolled_back_on_insert_failure():
    source = FUNCTION.read_text(encoding="utf-8")
    assert 'from("consumer-selfies").upload(objectPath' in source
    assert "${associationId}/applications/${applicationId}/selfie." in source
    assert 'from("consumer-selfies").remove([objectPath])' in source
    assert 'status: "pending"' in source


def test_applicant_does_not_get_auth_or_active_consumer_account():
    source = FUNCTION.read_text(encoding="utf-8")
    assert "auth.admin.createUser" not in source
    assert 'from("consumers")' not in source
    assert "No consumer login has been created." in source


def test_public_application_is_rate_limited_before_selfie_upload():
    source = FUNCTION.read_text(encoding="utf-8")
    migration = (ROOT / "supabase" / "migrations" / "202612230001_phase62_consumer_application_rate_limit.sql").read_text(encoding="utf-8")
    assert 'consume_consumer_application_rate_limit' in source
    assert 'p_limit: 10' in source
    assert 'p_window_seconds: 3600' in source
    assert 'Please try again later." }, 429)' in source
    assert source.index('consume_consumer_application_rate_limit') < source.index('from("consumer-selfies").upload')
    assert 'networkBucketHash' in source
    assert 'network_bucket_hash text not null' in migration
    assert 'revoke all on function public.consume_consumer_application_rate_limit' in migration
    assert 'to service_role' in migration
    assert 'from public,anon,authenticated,service_role' in migration
    assert 'request_count+1' in migration
