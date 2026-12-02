from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_conflict_list_is_limited_to_assigned_consumers_for_readers():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.get("/meter-readings/conflicts")', 1)[1].split(
        '@router.post("/reading-submissions/{submission_id}/resolve")', 1
    )[0]

    assert "_can_access_all_readings(db, actor, association_id)" in endpoint
    assert "ReadingConsumerAssignment.association_id == association_id" in endpoint
    assert "ReadingConsumerAssignment.reader_user_id == actor.id" in endpoint
    assert "ReadingSubmission.consumer_id.in_(" in endpoint
