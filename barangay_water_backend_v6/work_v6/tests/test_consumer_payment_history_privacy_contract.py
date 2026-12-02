from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_payment_history_is_limited_to_the_signed_in_consumers_records():
    source = PORTAL_API.read_text(encoding="utf-8")
    history = source.split('@router.get("/payments")', 1)[1]
    assert "Payment.association_id == consumer.association_id" in history
    assert "Payment.consumer_id == consumer.id" in history
    assert '.order_by(Payment.received_at.desc()).limit(100).all()' in history


def test_consumer_payment_proof_lookup_is_limited_to_the_signed_in_consumer():
    source = PORTAL_API.read_text(encoding="utf-8")
    proof = source.split('@router.get("/payments/{payment_id}/proof")', 1)[1]
    proof = proof.split('@router.get("/payments")', 1)[0]
    assert "Payment.id == payment_id" in proof
    assert "Payment.association_id == consumer.association_id" in proof
    assert "Payment.consumer_id == consumer.id" in proof
    assert 'raise HTTPException(404, "Payment not found.")' in proof
