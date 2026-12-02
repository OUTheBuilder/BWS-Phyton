from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_payment_submission_response_exposes_only_safe_receipt_metadata():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/payments", status_code=201)', 1)[1]
    response = endpoint.split('return {', 1)[1].split('}', 1)[0]

    assert '"payment_id": str(payment.id)' in response
    assert '"status": payment.status' in response
    assert '"amount": str(payment.amount)' in response
    assert '"transaction_reference": payment.transaction_reference' in response
    assert '"proof_image"' not in response
    assert '"proof_image_base64"' not in response
    assert '"association_id"' not in response
    assert '"consumer_id"' not in response
