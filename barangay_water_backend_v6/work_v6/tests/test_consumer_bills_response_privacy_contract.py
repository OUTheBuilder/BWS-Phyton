from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_bill_list_is_scoped_and_returns_only_bill_summary_fields():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = source.split('@router.get("/bills")', 1)[1]
    endpoint = endpoint.split('@router.get("/readings")', 1)[0]

    assert "Bill.association_id == consumer.association_id" in endpoint
    assert "Bill.consumer_id == consumer.id" in endpoint
    response = endpoint.split("items.append({", 1)[1].split("})", 1)[0]

    assert '"bill_id": str(bill.id)' in response
    assert '"period_code": period.period_code' in response
    assert '"balance": str(max(balance, Decimal("0.00")))' in response
    assert '"association_id":' not in response
    assert '"consumer_id":' not in response
    assert '"payment_id":' not in response
