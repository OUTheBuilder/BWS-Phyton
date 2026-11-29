from decimal import Decimal, ROUND_HALF_UP


CENT = Decimal("0.01")


def calculate_overdue_penalty(balance: Decimal, penalty_type: str, penalty_value: Decimal) -> Decimal:
    balance = Decimal(balance)
    penalty_value = Decimal(penalty_value)
    if balance <= 0 or penalty_value <= 0:
        return Decimal("0.00")
    if penalty_type == "percentage":
        amount = balance * penalty_value / Decimal("100")
    else:
        amount = penalty_value
    return amount.quantize(CENT, rounding=ROUND_HALF_UP)
