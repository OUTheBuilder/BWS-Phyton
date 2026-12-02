from pathlib import Path

ROOT = Path(__file__).parents[1]
PORTAL_API = ROOT / "app" / "api" / "consumer_portal.py"


def test_consumer_readings_are_scoped_and_photo_visibility_is_gated():
    source = PORTAL_API.read_text(encoding="utf-8")
    endpoint = source.split('@router.get("/readings")', 1)[1].split(
        '@router.get("/readings/{reading_id}/photo")', 1
    )[0]

    assert "MeterReading.association_id == consumer.association_id" in endpoint
    assert "MeterReading.consumer_id == consumer.id" in endpoint
    assert "if consumer.show_meter_photo:" in endpoint
    assert "ReadingSubmission.association_id == consumer.association_id" in endpoint
    assert '"status" == "SYNCED"' not in endpoint
    assert '"photo_reference": photo' in endpoint

    response = endpoint.split("items.append({", 1)[1].split("})", 1)[0]
    assert '"reading_id": str(reading.id)' in response
    assert '"consumption": str(reading.current_reading - reading.previous_reading)' in response
    assert '"association_id":' not in response
    assert '"consumer_id":' not in response
    assert '"photo_image":' not in response
