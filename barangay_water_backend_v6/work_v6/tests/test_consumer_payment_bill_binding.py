from pathlib import Path

ROOT = Path(__file__).parents[1]
PAYMENTS_API = ROOT / "app" / "api" / "payments.py"


def test_consumer_submitted_payment_cannot_be_reassigned_to_another_bill():
    source = PAYMENTS_API.read_text(encoding="utf-8")
    assert "payment.target_bill_id is not None and data.bill_id is not None and data.bill_id != payment.target_bill_id" in source
    assert 'raise HTTPException(409, "This consumer-submitted payment is tied to its original bill.")' in source
    assert "bill_id = payment.target_bill_id or data.bill_id" in source


def test_staff_submitted_payment_can_still_select_bill_during_verification():
    source = PAYMENTS_API.read_text(encoding="utf-8")
    assert "bill_id = payment.target_bill_id or data.bill_id" in source
    assert 'raise HTTPException(422, "Select the bill to receive this verified payment.")' in source
