from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def _endpoint(source: str, route: str, next_route: str) -> str:
    return source.split(route, 1)[1].split(next_route, 1)[0]


def test_consumer_media_responses_disable_caching_and_content_sniffing():
    source = PORTAL_API.read_text(encoding="utf-8")
    payment_proof = _endpoint(
        source,
        '@router.get("/payments/{payment_id}/proof")',
        '@router.get("/payments")',
    )
    reading_photo = _endpoint(
        source,
        '@router.get("/readings/{reading_id}/photo")',
        '@router.get("/payment-accounts")',
    )

    for endpoint in (payment_proof, reading_photo):
        assert '"Cache-Control": "no-store, private"' in endpoint
        assert '"X-Content-Type-Options": "nosniff"' in endpoint


def test_consumer_payment_proof_requires_exact_consumer_and_association_match():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = _endpoint(
        source,
        '@router.get("/payments/{payment_id}/proof")',
        '@router.get("/payments")',
    )

    assert "Payment.id == payment_id" in endpoint
    assert "Payment.association_id == consumer.association_id" in endpoint
    assert "Payment.consumer_id == consumer.id" in endpoint
    assert "if payment.proof_image is None:" in endpoint


def test_consumer_reading_photo_requires_visibility_and_scoped_synced_submission():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = _endpoint(
        source,
        '@router.get("/readings/{reading_id}/photo")',
        '@router.get("/payment-accounts")',
    )

    assert "if not consumer.show_meter_photo:" in endpoint
    assert "MeterReading.id == reading_id" in endpoint
    assert "MeterReading.association_id == consumer.association_id" in endpoint
    assert "MeterReading.consumer_id == consumer.id" in endpoint
    assert "ReadingSubmission.association_id == consumer.association_id" in endpoint
    assert 'ReadingSubmission.status == "SYNCED"' in endpoint
    assert "ReadingSubmission.photo_image.isnot(None)" in endpoint
