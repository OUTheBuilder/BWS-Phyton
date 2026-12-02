from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_profile_uses_linked_consumer_and_limits_profile_fields():
    source = PORTAL_API.read_text(encoding="utf-8")
    helper = source.split("def _consumer(", 1)[1].split("@router.get", 1)[0]

    assert "actor.account_type != \"consumer\"" in helper
    assert "Consumer.id == actor.consumer_id" in helper
    assert "Consumer.association_id == actor.association_id" in helper

    endpoint = source.split('@router.get("/profile")', 1)[1].split('@router.get("/bills")', 1)[0]
    response = endpoint.split("return {", 1)[1].split("}", 1)[0]
    allowed_fields = {
        "consumer_id", "association_id", "account_number", "first_name",
        "middle_name", "last_name", "address", "sitio_purok",
        "contact_number", "status", "show_meter_photo",
    }
    returned_fields = {
        line.strip().split('"', 2)[1]
        for line in response.splitlines()
        if line.strip().startswith('"')
    }

    assert returned_fields == allowed_fields
    assert "password" not in response.lower()
    assert "selfie" not in response.lower()
    assert "proof_image" not in response.lower()
