from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_payment_proof_is_scoped_to_linked_consumer_and_association():
    source = PORTAL_API.read_text(encoding="utf-8")
    proof = source.split('@router.get("/payments/{payment_id}/proof")', 1)[1]
    proof = proof.split('@router.get("/payments")', 1)[0]

    assert "Payment.id == payment_id" in proof
    assert "Payment.association_id == consumer.association_id" in proof
    assert "Payment.consumer_id == consumer.id" in proof
    assert "if payment is None:" in proof
    assert 'HTTPException(404, "Payment not found.")' in proof


def test_consumer_payment_accounts_are_scoped_to_linked_association_and_expose_only_payment_destinations():
    source = PORTAL_API.read_text(encoding="utf-8")
    accounts = source.split('@router.get("/payment-accounts")', 1)[1]
    accounts = accounts.split('@router.post("/payments")', 1)[0]

    assert "AssociationPaymentSettings.association_id == consumer.association_id" in accounts
    assert '"gcash_number": settings.gcash_number if settings else None' in accounts
    assert '"maya_number": settings.maya_number if settings else None' in accounts
    assert '"association_id":' not in accounts
    assert '"settings_id":' not in accounts
