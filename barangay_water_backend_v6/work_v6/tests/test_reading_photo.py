import base64
import pytest
from fastapi import HTTPException
from app.api.readings import _decode_meter_photo


def test_decode_valid_jpeg_meter_photo():
    payload = bytes.fromhex("FFD8FF") + b"meter-photo" * 20
    encoded = base64.b64encode(payload).decode("ascii")
    assert _decode_meter_photo(encoded, "image/jpeg") == payload


def test_reject_meter_photo_signature_mismatch():
    payload = b"not an image" * 20
    encoded = base64.b64encode(payload).decode("ascii")
    with pytest.raises(HTTPException) as exc:
        _decode_meter_photo(encoded, "image/png")
    assert exc.value.status_code == 422


def test_reject_unsupported_meter_photo_format():
    with pytest.raises(HTTPException) as exc:
        _decode_meter_photo(base64.b64encode(b"x" * 200).decode("ascii"), "image/gif")
    assert exc.value.status_code == 422


def test_reject_meter_photo_over_five_megabytes():
    payload = bytes.fromhex("FFD8FF") + b"x" * (5 * 1024 * 1024)
    with pytest.raises(HTTPException) as exc:
        _decode_meter_photo(base64.b64encode(payload).decode("ascii"), "image/jpeg")
    assert exc.value.status_code == 422
