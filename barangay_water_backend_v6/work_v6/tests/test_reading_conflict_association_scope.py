from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_reading_conflicts_join_consumer_with_association_scope():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.get("/meter-readings/conflicts")', 1)[1].split(
        '@router.post("/reading-submissions/{submission_id}/resolve")', 1
    )[0]

    assert "Consumer.id == ReadingSubmission.consumer_id" in endpoint
    assert "Consumer.association_id == association_id" in endpoint
    assert "ReadingSubmission.association_id == association_id" in endpoint
