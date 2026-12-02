from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_payment_submission_binds_bill_to_logged_in_consumer_and_association():
    source = PORTAL_API.read_text(encoding="utf-8")
    assert 'Bill.id == data.bill_id' in source
    assert 'Bill.association_id == consumer.association_id' in source
    assert 'Bill.consumer_id == consumer.id' in source
    assert 'raise HTTPException(404, "Bill not found for this consumer.")' in source


def test_consumer_payment_submission_rejects_paid_or_over_balance_bill():
    source = PORTAL_API.read_text(encoding="utf-8")
    assert 'if balance <= 0:' in source
    assert 'raise HTTPException(409, "This bill is already fully paid.")' in source
    assert 'if data.amount > balance:' in source
    assert 'raise HTTPException(409, f"Payment amount exceeds the bill balance of {balance:.2f}.")' in source


def test_consumer_payment_submission_persists_original_bill_binding():
    source = PORTAL_API.read_text(encoding="utf-8")
    assert 'target_bill_id=bill.id' in source
    assert 'action="consumer.payment.submit"' in source
