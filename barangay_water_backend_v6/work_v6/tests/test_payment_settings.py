import pytest
from fastapi import HTTPException
from app.api.payments import _validate_number


@pytest.mark.parametrize("value", ["09171234567", "+639171234567", "0917 123 4567"])
def test_valid_gcash_and_maya_mobile_numbers_are_accepted(value):
    assert _validate_number(value, "GCash") == value


@pytest.mark.parametrize("value", ["abc", "123", "09-17-ABC-4567", "123456789012345678901"])
def test_invalid_payment_account_numbers_are_rejected(value):
    with pytest.raises(HTTPException) as exc:
        _validate_number(value, "Maya")
    assert exc.value.status_code == 422


def test_blank_payment_number_clears_channel():
    assert _validate_number("   ", "GCash") is None


def test_none_payment_number_is_allowed_for_unconfigured_channel():
    assert _validate_number(None, "Maya") is None
