import base64
import pytest
from fastapi import HTTPException
from app.api.consumers import _decode_selfie


def test_decode_valid_jpeg_selfie():
    payload = bytes.fromhex("FFD8FF") + b"x" * 200
    encoded = base64.b64encode(payload).decode("ascii")
    assert _decode_selfie(encoded, "image/jpeg") == payload


def test_reject_mismatched_image_signature():
    payload = b"not an image" * 20
    encoded = base64.b64encode(payload).decode("ascii")
    with pytest.raises(HTTPException) as exc:
        _decode_selfie(encoded, "image/png")
    assert exc.value.status_code == 422


def test_reject_unsupported_image_format():
    with pytest.raises(HTTPException) as exc:
        _decode_selfie(base64.b64encode(b"x" * 200).decode("ascii"), "image/gif")
    assert exc.value.status_code == 422


def test_reject_oversized_selfie():
    payload = bytes.fromhex("FFD8FF") + b"x" * (5 * 1024 * 1024)
    with pytest.raises(HTTPException) as exc:
        _decode_selfie(base64.b64encode(payload).decode("ascii"), "image/jpeg")
    assert exc.value.status_code == 422
