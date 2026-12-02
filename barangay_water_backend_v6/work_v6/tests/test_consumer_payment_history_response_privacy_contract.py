from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_payment_history_returns_metadata_only_not_proof_bytes_or_internal_ids():
    source = PORTAL_API.read_text(encoding="utf-8")
    history = source.split('@router.get("/payments")', 1)[1]
    response = history.split('return {"items": [{', 1)[1].split("} for payment in rows]}", 1)[0]

    assert '"payment_id": str(payment.id)' in response
    assert '"has_proof_image": payment.proof_image is not None' in response
    assert '"proof_image":' not in response
    assert '"association_id":' not in response
    assert '"consumer_id":' not in response


def test_consumer_payment_proof_response_is_private_and_disables_content_sniffing():
    source = PORTAL_API.read_text(encoding="utf-8")
    proof = source.split('@router.get("/payments/{payment_id}/proof")', 1)[1]
    proof = proof.split('@router.get("/payments")', 1)[0]

    assert '"Cache-Control": "no-store, private"' in proof
    assert '"X-Content-Type-Options": "nosniff"' in proof
