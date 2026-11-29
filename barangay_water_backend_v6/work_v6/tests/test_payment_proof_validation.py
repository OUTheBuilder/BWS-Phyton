import base64

import pytest
from fastapi import HTTPException

from app.api.consumer_portal import _decode_proof_image


@pytest.mark.parametrize(
    ("content_type", "signature"),
    [
        ("image/jpeg", b"\\xff\\xd8\\xff"),
        ("image/png", b"\\x89PNG\\r\\n\\x1a\\n"),
        ("image/webp", b"RIFFxxxxWEBP"),
    ],
)
def test_valid_payment_proof_formats_are_accepted(content_type, signature):
    image = signature + b"x" * (100 - len(signature))
    assert _decode_proof_image(base64.b64encode(image).decode("ascii"), content_type) == image


def test_invalid_base64_is_rejected():
    with pytest.raises(HTTPException) as exc:
        _decode_proof_image("not-base64!", "image/jpeg")
    assert exc.value.status_code == 422
    assert exc.value.detail == "Proof image is not valid base64."


@pytest.mark.parametrize(
    ("content_type", "image"),
    [
        ("image/jpeg", b"not-a-jpeg" + b"x" * 100),
        ("image/png", b"\\x89PNGwrong" + b"x" * 100),
        ("image/webp", b"RIFFxxxxNOPE" + b"x" * 100),
    ],
)
def test_image_signature_must_match_declared_content_type(content_type, image):
    with pytest.raises(HTTPException) as exc:
        _decode_proof_image(base64.b64encode(image).decode("ascii"), content_type)
    assert exc.value.status_code == 422
    assert "does not match" in exc.value.detail


@pytest.mark.parametrize("size", [99, 5 * 1024 * 1024 + 1])
def test_payment_proof_size_limits_are_enforced(size):
    image = b"\\xff\\xd8\\xff" + b"x" * (size - 3)
    with pytest.raises(HTTPException) as exc:
        _decode_proof_image(base64.b64encode(image).decode("ascii"), "image/jpeg")
    assert exc.value.status_code == 422
    assert "between 100 bytes and 5 MB" in exc.value.detail
