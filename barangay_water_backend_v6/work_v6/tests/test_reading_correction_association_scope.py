from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_pending_correction_joins_are_association_scoped():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.get("/reading-corrections/pending")', 1)[1].split(
        '@router.post("/reading-corrections/{correction_id}/decision")', 1
    )[0]

    assert "MeterReading.association_id == association_id" in endpoint
    assert "Consumer.association_id == association_id" in endpoint
    assert "ReadingCorrection.association_id == association_id" in endpoint


def test_conflict_resolution_displaced_submission_is_association_scoped():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/reading-submissions/{submission_id}/resolve")', 1)[1].split(
        '@router.post("/meter-readings/{reading_id}/corrections")', 1
    )[0]

    assert "ReadingSubmission.association_id == association_id" in endpoint
    assert "ReadingSubmission.linked_reading_id == reading.id" in endpoint
