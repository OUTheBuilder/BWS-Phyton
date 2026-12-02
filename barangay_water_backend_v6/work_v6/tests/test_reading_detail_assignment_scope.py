from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_reading_detail_endpoints_enforce_reader_assignments():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoints = [
        ('@router.get("/meter-readings/{reading_id}")',
         '@router.get("/meter-readings/{reading_id}/photo")'),
        ('@router.get("/meter-readings/{reading_id}/photo")',
         '@router.get("/meter-readings/{reading_id}/history")'),
        ('@router.get("/meter-readings/{reading_id}/history")',
         '@router.post("/reading-requests", status_code=201)'),
    ]

    for start, end in endpoints:
        endpoint = source.split(start, 1)[1].split(end, 1)[0]
        assert "_reader_can_access(db, actor, reading.consumer_id, association_id)" in endpoint
