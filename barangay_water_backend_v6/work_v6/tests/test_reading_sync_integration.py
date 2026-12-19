from datetime import datetime, timedelta, timezone
from decimal import Decimal
from uuid import uuid4

import pytest
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker
from sqlalchemy.pool import StaticPool

from app.db.base import Base
from app.models.organization import Barangay, Association
from app.models.identity import User
from app.models.operations import (
    Consumer, BillingPeriod, ReadingDevice, ReaderConsumerAssignment,
    MeterReading, ReadingCorrection, ReadingSubmission, Bill, AuditLog,
)
from app.api.readings import (
    OfflineEditIn, ReadingSubmissionIn, SyncBatchIn, SyncCorrectionIn, sync_readings,
    decide_correction, resolve_reading_conflict, completed_readings,
)


@pytest.fixture()
def reading_env():
    engine = create_engine("sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool)
    Base.metadata.create_all(engine)
    Session = sessionmaker(bind=engine, autoflush=False)
    db = Session()
    now = datetime.now(timezone.utc)
    barangay = Barangay(name="Test Barangay", municipality="Test City", province="Test Province")
    db.add(barangay)
    db.flush()
    association = Association(barangay_id=barangay.id, name="Test Association")
    db.add(association)
    db.flush()
    reader = User(barangay_id=barangay.id, association_id=association.id,
                  username="reader-test", password_hash="not-used", first_name="Test", last_name="Reader")
    db.add(reader)
    db.flush()
    consumer = Consumer(association_id=association.id, account_number="T-001",
                        first_name="Ari", last_name="Test", address="Test address")
    db.add(consumer)
    db.flush()
    period = BillingPeriod(association_id=association.id, period_code="TEST-2026-11",
                           starts_on=now - timedelta(days=5), ends_on=now + timedelta(days=5))
    db.add(period)
    db.flush()
    device = ReadingDevice(association_id=association.id, user_id=reader.id,
                           device_key="test-device-key-123", device_name="Test Android", status="active")
    db.add(device)
    db.flush()
    db.add(ReaderConsumerAssignment(association_id=association.id, reader_user_id=reader.id,
                                    consumer_id=consumer.id, assigned_by_user_id=reader.id))
    db.commit()
    yield db, reader, consumer, period, device, now
    db.close()
    Base.metadata.drop_all(engine)
    engine.dispose()


def _submission(consumer, period, device, captured_at, current, **kwargs):
    return ReadingSubmissionIn(
        client_submission_id=kwargs.pop("client_submission_id", uuid4()),
        consumer_id=consumer.id, billing_period_id=period.id,
        previous_reading=Decimal("100"), current_reading=Decimal(str(current)),
        device_captured_at=captured_at, device_key=device.device_key,
        device_name=device.device_name, **kwargs,
    )


def test_offline_submission_is_idempotent_and_preserves_local_edits(reading_env):
    db, reader, consumer, period, device, now = reading_env
    submission = _submission(
        consumer, period, device, now, "102.000",
        initial_current_reading=Decimal("100.000"),
        local_edits=[
            OfflineEditIn(client_correction_id=uuid4(), new_value=Decimal("101.000"),
                          reason="Dial recheck", device_captured_at=now + timedelta(seconds=1)),
            OfflineEditIn(client_correction_id=uuid4(), new_value=Decimal("102.000"),
                          reason="Final check", device_captured_at=now + timedelta(seconds=2)),
        ],
    )
    data = SyncBatchIn(submissions=[submission])
    first = sync_readings(data, reader, db)
    second = sync_readings(data, reader, db)
    assert first["results"][0]["status"] == "SYNCED"
    assert second["results"][0]["status"] == "ALREADY_SYNCED"
    assert db.query(MeterReading).one().current_reading == Decimal("102.000")
    assert db.query(ReadingCorrection).count() == 2


def test_fourth_offline_edit_waits_for_approval(reading_env):
    db, reader, consumer, period, device, now = reading_env
    edits = [OfflineEditIn(client_correction_id=uuid4(), new_value=Decimal(value),
                           reason=f"Offline edit {i}", device_captured_at=now + timedelta(seconds=i))
             for i, value in enumerate(("101", "102", "103", "104"), start=1)]
    result = sync_readings(SyncBatchIn(submissions=[_submission(
        consumer, period, device, now, "104", initial_current_reading=Decimal("100"), local_edits=edits
    )]), reader, db)
    assert result["results"][0]["pending_corrections"] == 1
    reading = db.query(MeterReading).one()
    assert reading.current_reading == Decimal("103.000")
    pending = db.query(ReadingCorrection).filter_by(status="PENDING").one()
    decision = decide_correction(pending.id, True, reader, db)
    assert decision["status"] == "APPROVED"
    assert db.query(MeterReading).one().current_reading == Decimal("104.000")


def test_latest_capture_wins_and_older_capture_requires_review(reading_env):
    db, reader, consumer, period, device, now = reading_env
    first = _submission(consumer, period, device, now + timedelta(minutes=2), "120")
    accepted = sync_readings(SyncBatchIn(submissions=[first]), reader, db)
    assert accepted["results"][0]["status"] == "SYNCED"
    later = _submission(consumer, period, device, now + timedelta(minutes=3), "121")
    promoted = sync_readings(SyncBatchIn(submissions=[later]), reader, db)
    assert promoted["results"][0]["status"] == "SYNCED"
    assert db.query(MeterReading).one().current_reading == Decimal("121.000")
    assert db.query(ReadingSubmission).filter_by(client_submission_id=first.client_submission_id).one().status == "DUPLICATE_REVIEW"
    earlier = _submission(consumer, period, device, now + timedelta(minutes=1), "119")
    duplicate = sync_readings(SyncBatchIn(submissions=[earlier]), reader, db)
    assert duplicate["results"][0]["status"] == "DUPLICATE_REVIEW"
    assert db.query(MeterReading).one().current_reading == Decimal("121.000")


def test_admin_conflict_resolution_is_audited_and_not_silent(reading_env):
    db, reader, consumer, period, device, now = reading_env
    first = _submission(consumer, period, device, now + timedelta(minutes=2), "120")
    sync_readings(SyncBatchIn(submissions=[first]), reader, db)
    candidate = _submission(consumer, period, device, now + timedelta(minutes=2), "121")
    sync_readings(SyncBatchIn(submissions=[candidate]), reader, db)
    conflict = db.query(ReadingSubmission).filter_by(client_submission_id=candidate.client_submission_id).one()
    decision = resolve_reading_conflict(conflict.id, "accept_candidate", reader, db)
    assert decision["status"] == "SYNCED"
    assert db.query(MeterReading).one().current_reading == Decimal("121.000")
    assert conflict.resolution_note and "explicit conflict decision" in conflict.resolution_note.lower()


def test_offline_correction_after_reader_moved_on_requires_approval(reading_env):
    db, reader, consumer, period, device, now = reading_env
    second_consumer = Consumer(association_id=consumer.association_id, account_number="T-002",
                               first_name="Bri", last_name="Test", address="Test address")
    db.add(second_consumer)
    db.flush()
    db.add(ReaderConsumerAssignment(association_id=consumer.association_id, reader_user_id=reader.id,
                                    consumer_id=second_consumer.id, assigned_by_user_id=reader.id))
    db.commit()
    old_consumer_submission = _submission(
        consumer, period, device, now, "111", initial_current_reading=Decimal("110"),
        local_edits=[OfflineEditIn(client_correction_id=uuid4(), new_value=Decimal("111"),
                                   reason="Corrected old consumer after moving on",
                                   device_captured_at=now + timedelta(seconds=1))],
    )
    next_consumer_submission = _submission(second_consumer, period, device, now + timedelta(minutes=1), "210")
    sync_readings(SyncBatchIn(submissions=[old_consumer_submission, next_consumer_submission]), reader, db)
    pending = db.query(ReadingCorrection).filter_by(status="PENDING").one()
    old_reading = db.query(MeterReading).filter_by(consumer_id=consumer.id).one()
    assert pending.new_value == Decimal("111")
    assert old_reading.current_reading == Decimal("110")


def test_offline_correction_batch_for_existing_reading_is_idempotent(reading_env):
    db, reader, consumer, period, device, now = reading_env
    base = _submission(consumer, period, device, now, "120")
    sync_readings(SyncBatchIn(submissions=[base]), reader, db)
    reading = db.query(MeterReading).one()
    correction = SyncCorrectionIn(client_correction_id=uuid4(), reading_id=reading.id,
                                  new_value=Decimal("121"), reason="Offline dial correction",
                                  device_captured_at=now + timedelta(minutes=1))
    batch = SyncBatchIn(corrections=[correction])
    first = sync_readings(batch, reader, db)
    retry = sync_readings(batch, reader, db)
    assert first["results"][0]["status"] == "SYNCED"
    assert retry["results"][0]["status"] == "ALREADY_SYNCED"
    assert db.query(MeterReading).one().current_reading == Decimal("121")


def test_completed_readings_never_joins_foreign_association_profiles(reading_env):
    db, reader, consumer, period, device, now = reading_env
    foreign_barangay = Barangay(name="Foreign Barangay", municipality="Other City", province="Other Province")
    db.add(foreign_barangay)
    db.flush()
    foreign_association = Association(barangay_id=foreign_barangay.id, name="Foreign Association")
    db.add(foreign_association)
    db.flush()
    foreign_consumer = Consumer(association_id=foreign_association.id, account_number="X-999",
                                first_name="Private", last_name="Profile", address="Foreign address")
    db.add(foreign_consumer)
    db.flush()
    db.add(ReaderConsumerAssignment(association_id=consumer.association_id, reader_user_id=reader.id,
                                    consumer_id=foreign_consumer.id, assigned_by_user_id=reader.id))
    db.add(MeterReading(association_id=consumer.association_id, consumer_id=foreign_consumer.id,
                        billing_period_id=period.id, meter_reader_user_id=reader.id,
                        previous_reading=Decimal("1"), current_reading=Decimal("2"),
                        device_captured_at=now))
    db.commit()

    result = completed_readings(period.id, reader, db)

    assert result == []

def test_later_offline_capture_after_bill_issue_is_preserved_for_review(reading_env):
    db, reader, consumer, period, device, now = reading_env
    original = _submission(consumer, period, device, now + timedelta(minutes=2), "120")
    accepted = sync_readings(SyncBatchIn(submissions=[original]), reader, db)
    assert accepted["results"][0]["status"] == "SYNCED"
    reading = db.query(MeterReading).one()
    db.add(Bill(
        association_id=consumer.association_id, consumer_id=consumer.id,
        billing_period_id=period.id, meter_reading_id=reading.id,
        rate_plan_id=uuid4(), rate_snapshot='{"plan":"test","unit_rate":"10.00"}',
        total_amount=Decimal("200.00"), due_at=now + timedelta(days=10), status="issued",
    ))
    db.commit()
    later = _submission(consumer, period, device, now + timedelta(minutes=5), "125")
    result = sync_readings(SyncBatchIn(submissions=[later]), reader, db)
    assert result["results"][0]["status"] == "DUPLICATE_REVIEW"
    db.refresh(reading)
    assert reading.current_reading == Decimal("120.000")
    conflict = db.query(ReadingSubmission).filter_by(client_submission_id=later.client_submission_id).one()
    assert conflict.status == "DUPLICATE_REVIEW"
    assert conflict.linked_reading_id == reading.id
    assert conflict.resolution_note and "bill" in conflict.resolution_note.lower()
    assert db.query(ReadingSubmission).filter_by(client_submission_id=original.client_submission_id).one().status == "SYNCED"


def test_sync_rejects_consumer_from_another_association_without_persisting_data(reading_env):
    db, reader, consumer, period, device, now = reading_env
    foreign_barangay = Barangay(
        name="Foreign Barangay", municipality="Other City", province="Other Province"
    )
    db.add(foreign_barangay)
    db.flush()
    foreign_association = Association(
        barangay_id=foreign_barangay.id, name="Foreign Association"
    )
    db.add(foreign_association)
    db.flush()
    foreign_consumer = Consumer(
        association_id=foreign_association.id, account_number="FOREIGN-001",
        first_name="Private", last_name="Consumer", address="Private address"
    )
    db.add(foreign_consumer)
    db.commit()

    entry = _submission(foreign_consumer, period, device, now, "150")
    result = sync_readings(SyncBatchIn(submissions=[entry]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "not found in your association" in result["results"][0]["reason"]
    assert db.query(MeterReading).count() == 0
    assert db.query(ReadingSubmission).count() == 0
    assert db.query(AuditLog).count() == 0

def test_revoked_reader_device_cannot_sync_and_creates_no_reading(reading_env):
    db, reader, consumer, period, device, now = reading_env
    device.status = "revoked"
    db.commit()

    entry = _submission(consumer, period, device, now, "150")
    result = sync_readings(SyncBatchIn(submissions=[entry]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "Device is not authorized" in result["results"][0]["reason"]
    assert db.query(MeterReading).count() == 0
    assert db.query(ReadingSubmission).count() == 0
    assert db.query(AuditLog).count() == 0


def test_pending_reader_device_cannot_sync_and_creates_no_reading(reading_env):
    db, reader, consumer, period, device, now = reading_env
    device.status = "pending"
    db.commit()

    entry = _submission(consumer, period, device, now, "150")
    result = sync_readings(SyncBatchIn(submissions=[entry]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "Device is not authorized" in result["results"][0]["reason"]
    assert db.query(MeterReading).count() == 0
    assert db.query(ReadingSubmission).count() == 0
    assert db.query(AuditLog).count() == 0

def test_removed_reader_consumer_assignment_cannot_sync(reading_env):
    db, reader, consumer, period, device, now = reading_env
    db.query(ReaderConsumerAssignment).filter_by(
        association_id=consumer.association_id,
        reader_user_id=reader.id,
        consumer_id=consumer.id,
    ).delete(synchronize_session=False)
    db.commit()

    entry = _submission(consumer, period, device, now, "150")
    result = sync_readings(SyncBatchIn(submissions=[entry]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "not assigned" in result["results"][0]["reason"].lower()
    assert db.query(MeterReading).count() == 0
    assert db.query(ReadingSubmission).count() == 0
    assert db.query(AuditLog).count() == 0

def test_reused_submission_id_for_another_consumer_is_rejected(reading_env):
    db, reader, consumer, period, device, now = reading_env
    client_id = uuid4()
    original = _submission(consumer, period, device, now, "120", client_submission_id=client_id)
    first = sync_readings(SyncBatchIn(submissions=[original]), reader, db)
    assert first["results"][0]["status"] == "SYNCED"

    other_consumer = Consumer(
        association_id=consumer.association_id, account_number="T-003",
        first_name="Casey", last_name="Test", address="Test address"
    )
    db.add(other_consumer)
    db.commit()
    reused = _submission(
        other_consumer, period, device, now + timedelta(minutes=1), "130",
        client_submission_id=client_id
    )
    result = sync_readings(SyncBatchIn(submissions=[reused]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "different reading" in result["results"][0]["reason"].lower()
    assert db.query(MeterReading).count() == 1
    assert db.query(ReadingSubmission).count() == 1


def test_reused_submission_id_for_another_device_is_rejected(reading_env):
    db, reader, consumer, period, device, now = reading_env
    client_id = uuid4()
    original = _submission(consumer, period, device, now, "120", client_submission_id=client_id)
    first = sync_readings(SyncBatchIn(submissions=[original]), reader, db)
    assert first["results"][0]["status"] == "SYNCED"

    other_device = ReadingDevice(
        association_id=consumer.association_id, user_id=reader.id,
        device_key="second-test-device-key", device_name="Second Android", status="active"
    )
    db.add(other_device)
    db.commit()
    reused = _submission(
        consumer, period, other_device, now + timedelta(minutes=1), "121",
        client_submission_id=client_id
    )
    result = sync_readings(SyncBatchIn(submissions=[reused]), reader, db)

    assert result["results"][0]["status"] == "REJECTED"
    assert "different reading" in result["results"][0]["reason"].lower()
    assert db.query(MeterReading).count() == 1
    assert db.query(ReadingSubmission).count() == 1
