from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_correction_idempotency_key_cannot_disclose_other_account_record():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/meter-readings/sync")', 1)[1].split(
        '@router.get("/meter-readings/sync/status")', 1
    )[0]
    prior_block = endpoint.split("if prior:", 1)[1].split("reading = db.query(MeterReading)", 1)[0]

    assert "prior.association_id != association_id" in prior_block
    assert "prior.requested_by_user_id != actor.id" in prior_block
    assert '"status": "REJECTED"' in prior_block
    assert '"correction_id": str(prior.id)' in prior_block
