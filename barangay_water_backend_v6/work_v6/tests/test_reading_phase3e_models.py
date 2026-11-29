from app.models.operations import (
    MeterReading, ReadingDevice, ReadingSubmission, ReadingCorrection,
    ReadingSyncEvent, ReadingRequest, ReaderConsumerAssignment,
)
from app.core.permission_catalog import PERMISSION_CATALOG
from app.core.reading_rules import correction_requires_approval, existing_reading_resolution


def test_phase_3e_tables_are_registered():
    expected = {
        "reading_devices", "reading_submissions", "reading_corrections",
        "reading_sync_events", "reading_requests", "reader_consumer_assignments",
    }
    actual = {model.__tablename__ for model in (
        ReadingDevice, ReadingSubmission, ReadingCorrection,
        ReadingSyncEvent, ReadingRequest, ReaderConsumerAssignment,
    )}
    assert actual == expected


def test_reading_submission_has_idempotency_key_and_audit_fields():
    cols = ReadingSubmission.__table__.columns
    assert "client_submission_id" in cols
    assert "meter_reader_user_id" in cols
    assert "device_captured_at" in cols
    assert "received_at" in cols
    assert "status" in cols


def test_meter_reading_still_enforces_one_reading_per_consumer_period():
    constraints = {c.name for c in MeterReading.__table__.constraints}
    assert "uq_reading_consumer_period" in constraints


def test_reading_permissions_are_granular():
    assert "reading.correct.approve" in PERMISSION_CATALOG
    assert "reading.request" in PERMISSION_CATALOG
    assert "devices.manage" in PERMISSION_CATALOG


def test_correction_approval_threshold():
    assert correction_requires_approval(0, False) is False
    assert correction_requires_approval(1, False) is False
    assert correction_requires_approval(2, False) is False
    assert correction_requires_approval(3, False) is True
    assert correction_requires_approval(0, True) is True


def test_competing_offline_readings_use_earliest_capture_before_bill_issue():
    assert existing_reading_resolution(False, False, False) == "ACCEPT_NEW"
    assert existing_reading_resolution(True, True, False) == "PROMOTE_EARLIER"
    assert existing_reading_resolution(True, False, False) == "DUPLICATE_REVIEW"
    assert existing_reading_resolution(True, True, True) == "DUPLICATE_REVIEW"
