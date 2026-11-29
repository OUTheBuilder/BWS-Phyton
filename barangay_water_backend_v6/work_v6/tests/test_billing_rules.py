from decimal import Decimal

import pytest

from app.core.billing_rules import calculate_overdue_penalty


@pytest.mark.parametrize(
    ("balance", "kind", "value", "expected"),
    [
        ("500.00", "flat", "25.00", "25.00"),
        ("500.00", "percentage", "5.00", "25.00"),
        ("123.45", "percentage", "2.50", "3.09"),
        ("0.00", "flat", "25.00", "0.00"),
        ("-10.00", "percentage", "10.00", "0.00"),
        ("100.00", "flat", "0.00", "0.00"),
    ],
)
def test_overdue_penalty_calculation(balance, kind, value, expected):
    assert calculate_overdue_penalty(
        Decimal(balance), kind, Decimal(value)
    ) == Decimal(expected)


def test_percentage_penalty_uses_cents_rounding():
    assert calculate_overdue_penalty(
        Decimal("10.01"), "percentage", Decimal("2.50")
    ) == Decimal("0.25")


@pytest.mark.parametrize(
    ("base", "penalties", "paid", "expected"),
    [
        ("100.00", "10.00", "30.00", "80.00"),
        ("100.00", "10.00", "110.00", "0.00"),
        ("100.00", "10.00", "120.00", "0.00"),
        ("100.00", "0.00", "100.00", "0.00"),
    ],
)
def test_remaining_bill_balance_includes_penalties_and_never_goes_negative(base, penalties, paid, expected):
    from app.core.billing_rules import remaining_bill_balance

    assert remaining_bill_balance(Decimal(base), Decimal(penalties), Decimal(paid)) == Decimal(expected)
