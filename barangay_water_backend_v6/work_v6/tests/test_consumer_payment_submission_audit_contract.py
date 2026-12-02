from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_online_payment_is_pending_until_treasurer_verification_and_is_audited():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/payments", status_code=201)', 1)[1]
    creation = endpoint.split("payment = Payment(", 1)[1].split("\n    )", 1)[0]
    audit = endpoint.split("db.add(AuditLog(", 1)[1].split("))", 1)[0]

    assert 'status="pending"' in creation
    assert "recorded_by_user_id=actor.id" in creation
    assert "target_bill_id=bill.id" in creation
    assert 'action="consumer.payment.submit"' in audit
    assert "actor_user_id=actor.id" in audit
    assert "awaiting Treasurer verification" in audit
    assert "db.commit()" in endpoint


def test_consumer_online_payment_rejects_duplicate_reference_within_association_and_method():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/payments", status_code=201)', 1)[1]
    duplicate = endpoint.split("duplicate = db.query(Payment)", 1)[1].split(").first()", 1)[0]

    assert "Payment.association_id == consumer.association_id" in duplicate
    assert "Payment.method == data.method" in duplicate
    assert "Payment.transaction_reference == data.transaction_reference.strip()" in duplicate
    assert "if duplicate:" in endpoint
    assert "HTTPException(409" in endpoint
