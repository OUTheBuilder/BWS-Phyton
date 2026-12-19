import base64
import binascii
from datetime import datetime, timezone
from decimal import Decimal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, Response
from pydantic import BaseModel, Field
from sqlalchemy.exc import IntegrityError
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.core.permissions import require_permission
from app.core.reading_rules import correction_requires_approval, existing_reading_resolution
from app.db.session import get_db
from app.models.identity import User, UserRole, Role, RolePermission, Permission
from app.models.operations import (
    AuditLog, Bill, BillingPeriod, Consumer, MeterReading, ReadingCorrection,
    ReadingDevice, ReadingRequest, ReadingSubmission, ReadingSyncEvent,
    ReaderConsumerAssignment,
)

router = APIRouter(tags=["meter readings and offline synchronization"])


def _decode_meter_photo(image_base64: str, content_type: str) -> bytes:
    if content_type not in {"image/jpeg", "image/png", "image/webp"}:
        raise HTTPException(422, "Meter photo must be JPEG, PNG, or WebP.")
    try:
        image_bytes = base64.b64decode(image_base64, validate=True)
    except (binascii.Error, ValueError):
        raise HTTPException(422, "Meter photo image data is invalid.")
    if not 100 <= len(image_bytes) <= 5 * 1024 * 1024:
        raise HTTPException(422, "Meter photo must be between 100 bytes and 5 MB.")
    signatures = {
        "image/jpeg": image_bytes.startswith(bytes.fromhex("FFD8FF")),
        "image/png": image_bytes.startswith(bytes.fromhex("89504E470D0A1A0A")),
        "image/webp": len(image_bytes) >= 12 and image_bytes[:4] == b"RIFF" and image_bytes[8:12] == b"WEBP",
    }
    if not signatures[content_type]:
        raise HTTPException(422, "The selected file does not match its image format.")
    return image_bytes


def _utc(value: datetime) -> datetime:
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


def _assoc(actor: User) -> UUID:
    if not actor.association_id:
        raise HTTPException(403, "This account is not assigned to an association.")
    return actor.association_id


def _consumer(db: Session, consumer_id: UUID, association_id: UUID) -> Consumer:
    item = db.query(Consumer).filter(Consumer.id == consumer_id,
                                     Consumer.association_id == association_id).first()
    if item is None:
        raise HTTPException(404, "Consumer not found.")
    return item


def _can_access_all_readings(db: Session, actor: User, association_id: UUID) -> bool:
    return db.query(Permission.id).join(RolePermission, RolePermission.permission_id == Permission.id).join(
        Role, Role.id == RolePermission.role_id).join(UserRole, UserRole.role_id == Role.id).filter(
            UserRole.user_id == actor.id, Permission.code == "reading.access_all",
            Role.scope == "association", Role.association_id == association_id).first() is not None


def _reader_can_access(db: Session, actor: User, consumer_id: UUID, association_id: UUID) -> bool:
    if _can_access_all_readings(db, actor, association_id):
        return True
    has_assignment = db.query(ReaderConsumerAssignment.id).filter(
        ReaderConsumerAssignment.association_id == association_id,
        ReaderConsumerAssignment.reader_user_id == actor.id,
        ReaderConsumerAssignment.consumer_id == consumer_id,
    ).first()
    return bool(has_assignment)


def _audit(db: Session, actor: User, association_id: UUID, action: str,
           entity_type: str, entity_id: UUID, summary: str):
    db.add(AuditLog(association_id=association_id, actor_user_id=actor.id,
                    action=action, entity_type=entity_type,
                    entity_id=str(entity_id), change_summary=summary))


class OfflineEditIn(BaseModel):
    client_correction_id: UUID
    new_value: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    reason: str = Field(min_length=3, max_length=1000)
    device_captured_at: datetime


class ReadingSubmissionIn(BaseModel):
    client_submission_id: UUID
    consumer_id: UUID
    billing_period_id: UUID
    previous_reading: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    current_reading: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    device_captured_at: datetime
    device_key: str = Field(min_length=8, max_length=120)
    device_name: str = Field(min_length=1, max_length=160)
    photo_reference: str | None = Field(default=None, max_length=500)
    photo_image_base64: str | None = Field(default=None, max_length=7000000)
    photo_content_type: str | None = Field(default=None, max_length=80)
    comment: str | None = Field(default=None, max_length=2000)
    initial_current_reading: Decimal | None = Field(default=None, ge=0, max_digits=14, decimal_places=3)
    local_edits: list[OfflineEditIn] = Field(default_factory=list, max_length=20)


class SyncCorrectionIn(BaseModel):
    client_correction_id: UUID
    reading_id: UUID
    new_value: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    reason: str = Field(min_length=3, max_length=1000)
    device_captured_at: datetime


class SyncBatchIn(BaseModel):
    submissions: list[ReadingSubmissionIn] = Field(default_factory=list, max_length=100)
    corrections: list[SyncCorrectionIn] = Field(default_factory=list, max_length=100)


class DeviceEnrollIn(BaseModel):
    device_key: str = Field(min_length=8, max_length=120)
    device_name: str = Field(min_length=1, max_length=160)


class CorrectionIn(BaseModel):
    new_value: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    reason: str = Field(min_length=3, max_length=1000)


class ReadingRequestIn(BaseModel):
    consumer_id: UUID | None = None
    task_description: str = Field(min_length=3, max_length=500)


@router.post("/reading-devices/enroll", status_code=201)
def enroll_device(data: DeviceEnrollIn,
                  actor: User = Depends(require_permission("reading.record")),
                  db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    device = db.query(ReadingDevice).filter(
        ReadingDevice.association_id == association_id,
        ReadingDevice.device_key == data.device_key,
    ).first()
    if device:
        if device.user_id != actor.id:
            raise HTTPException(409, "This device key is already registered to another staff account.")
        device.device_name = data.device_name
    else:
        device = ReadingDevice(association_id=association_id, user_id=actor.id,
                               device_key=data.device_key, device_name=data.device_name,
                               status="pending")
        db.add(device)
    db.commit()
    db.refresh(device)
    return {"device_id": str(device.id), "status": device.status,
            "message": "Device must be authorized by association staff before syncing readings."}


@router.get("/reading-devices")
def list_devices(actor: User = Depends(require_permission("devices.manage")),
                 db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    rows = db.query(ReadingDevice).filter(ReadingDevice.association_id == association_id).order_by(ReadingDevice.created_at.desc()).all()
    return [{"id": str(x.id), "user_id": str(x.user_id), "device_name": x.device_name,
             "device_key": x.device_key, "status": x.status, "created_at": x.created_at,
             "authorized_at": x.authorized_at} for x in rows]


@router.post("/reading-devices/{device_id}/authorize")
def authorize_device(device_id: UUID,
                     actor: User = Depends(require_permission("devices.manage")),
                     db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    device = db.query(ReadingDevice).filter(ReadingDevice.id == device_id,
                                           ReadingDevice.association_id == association_id).first()
    if not device:
        raise HTTPException(404, "Device not found.")
    device.status = "active"
    device.authorized_at = datetime.now(timezone.utc)
    device.authorized_by_user_id = actor.id
    _audit(db, actor, association_id, "reading_device.authorize", "reading_device", device.id,
           f"Authorized device {device.device_name} for user {device.user_id}")
    db.commit()
    return {"device_id": str(device.id), "status": device.status}


@router.post("/reading-devices/{device_id}/revoke")
def revoke_device(device_id: UUID,
                  actor: User = Depends(require_permission("devices.manage")),
                  db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    device = db.query(ReadingDevice).filter(ReadingDevice.id == device_id,
                                           ReadingDevice.association_id == association_id).first()
    if device is None:
        raise HTTPException(404, "Device not found.")
    device.status = "revoked"
    _audit(db, actor, association_id, "reading_device.revoke", "reading_device", device.id,
           f"Revoked device {device.device_name} for user {device.user_id}")
    db.commit()
    return {"device_id": str(device.id), "status": device.status}


@router.post("/meter-readers/{reader_user_id}/assignments", status_code=201)
def assign_consumer(reader_user_id: UUID, consumer_id: UUID,
                    actor: User = Depends(require_permission("consumer.manage")),
                    db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    reader = db.query(User).join(UserRole, UserRole.user_id == User.id).join(
        Role, Role.id == UserRole.role_id).join(
        RolePermission, RolePermission.role_id == Role.id).join(
        Permission, Permission.id == RolePermission.permission_id).filter(
        User.id == reader_user_id, User.association_id == association_id,
        User.is_active.is_(True), Role.scope == "association",
        Role.association_id == association_id, Permission.code == "reading.record").first()
    if reader is None:
        raise HTTPException(404, "Active meter reader with reading.record permission not found in this association.")
    consumer = _consumer(db, consumer_id, association_id)
    existing = db.query(ReaderConsumerAssignment).filter_by(
        association_id=association_id, reader_user_id=reader.id, consumer_id=consumer.id).first()
    if existing:
        return {"assignment_id": str(existing.id), "status": "already_assigned"}
    item = ReaderConsumerAssignment(association_id=association_id, reader_user_id=reader.id,
                                    consumer_id=consumer.id, assigned_by_user_id=actor.id)
    db.add(item)
    db.flush()
    _audit(db, actor, association_id, "reading.assignment.create", "reader_consumer_assignment", item.id,
           f"Assigned consumer {consumer.account_number} to reader {reader.username}")
    db.commit()
    return {"assignment_id": str(item.id), "status": "assigned"}


@router.delete("/meter-readers/{reader_user_id}/assignments/{consumer_id}")
def remove_consumer_assignment(reader_user_id: UUID, consumer_id: UUID,
                              actor: User = Depends(require_permission("consumer.manage")),
                              db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    assignment = db.query(ReaderConsumerAssignment).filter(
        ReaderConsumerAssignment.association_id == association_id,
        ReaderConsumerAssignment.reader_user_id == reader_user_id,
        ReaderConsumerAssignment.consumer_id == consumer_id).first()
    if assignment is None:
        raise HTTPException(404, "Reader assignment not found.")
    _audit(db, actor, association_id, "reading.assignment.remove", "reader_consumer_assignment", assignment.id,
           f"Removed consumer {consumer_id} from reader {reader_user_id}")
    db.delete(assignment)
    db.commit()
    return {"status": "removed"}


@router.get("/meter-readings/outstanding")
def outstanding_readings(billing_period_id: UUID,
                         search: str | None = Query(default=None, max_length=120),
                         actor: User = Depends(require_permission("reading.view")),
                         db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    period = db.query(BillingPeriod).filter(BillingPeriod.id == billing_period_id,
                                             BillingPeriod.association_id == association_id).first()
    if period is None:
        raise HTTPException(404, "Billing period not found.")
    q = db.query(Consumer).filter(Consumer.association_id == association_id,
                                  Consumer.status == "active")
    if not _can_access_all_readings(db, actor, association_id):
        q = q.filter(Consumer.id.in_(db.query(ReaderConsumerAssignment.consumer_id).filter(
            ReaderConsumerAssignment.association_id == association_id,
            ReaderConsumerAssignment.reader_user_id == actor.id)))
    q = q.filter(~db.query(MeterReading.id).filter(
        MeterReading.association_id == association_id,
        MeterReading.consumer_id == Consumer.id,
        MeterReading.billing_period_id == billing_period_id).exists())
    if search:
        term = f"%{search.strip()}%"
        q = q.filter(Consumer.account_number.ilike(term) | Consumer.first_name.ilike(term) |
                     Consumer.last_name.ilike(term))
    rows = q.order_by(Consumer.last_name, Consumer.first_name).all()
    return [{"consumer_id": str(x.id), "account_number": x.account_number,
             "first_name": x.first_name, "last_name": x.last_name,
             "address": x.address, "sitio_purok": x.sitio_purok} for x in rows]


@router.get("/meter-readings/completed")
def completed_readings(billing_period_id: UUID,
                      actor: User = Depends(require_permission("reading.view")),
                      db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    query = db.query(MeterReading, Consumer, User).join(Consumer, (Consumer.id == MeterReading.consumer_id) &
                  (Consumer.association_id == association_id)).join(
        User, (User.id == MeterReading.meter_reader_user_id) &
              (User.association_id == association_id)).filter(
        MeterReading.association_id == association_id,
        MeterReading.billing_period_id == billing_period_id)
    if not _can_access_all_readings(db, actor, association_id):
        query = query.filter(MeterReading.consumer_id.in_(db.query(ReaderConsumerAssignment.consumer_id).filter(
            ReaderConsumerAssignment.reader_user_id == actor.id,
            ReaderConsumerAssignment.association_id == association_id)))
    rows = query.all()
    return [{"reading_id": str(r.id), "consumer_id": str(c.id), "account_number": c.account_number,
             "current_reading": str(r.current_reading), "device_captured_at": r.device_captured_at,
             "reader_user_id": str(u.id), "reader_name": f"{u.first_name} {u.last_name}"}
            for r, c, u in rows]


@router.post("/meter-readings/sync")
def sync_readings(data: SyncBatchIn,
                  actor: User = Depends(require_permission("reading.record")),
                  db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    if not data.submissions and not data.corrections:
        raise HTTPException(400, "Provide at least one reading submission or correction.")
    results = []
    for entry in data.submissions:
        existing_submission = db.query(ReadingSubmission).filter(
            ReadingSubmission.client_submission_id == entry.client_submission_id).first()
        if existing_submission:
            # An idempotency key is bound to its original association, reader,
            # consumer, billing period, and enrolled device. Reusing it for a
            # different reading must never be reported as an already-synced retry.
            same_device = db.query(ReadingDevice.id).filter(
                ReadingDevice.id == existing_submission.device_id,
                ReadingDevice.association_id == association_id,
                ReadingDevice.user_id == actor.id,
                ReadingDevice.device_key == entry.device_key,
            ).first() is not None
            same_request_scope = (
                existing_submission.association_id == association_id
                and existing_submission.meter_reader_user_id == actor.id
                and existing_submission.consumer_id == entry.consumer_id
                and existing_submission.billing_period_id == entry.billing_period_id
                and same_device
            )
            if not same_request_scope:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                                "reason": "Submission ID is already associated with a different reading, period, device, or account."})
            else:
                results.append({"client_submission_id": str(entry.client_submission_id),
                                "status": "ALREADY_SYNCED" if existing_submission.status == "SYNCED" else existing_submission.status,
                                "reading_id": str(existing_submission.linked_reading_id) if existing_submission.linked_reading_id else None})
            continue
        consumer = db.query(Consumer).filter(Consumer.id == entry.consumer_id,
                                              Consumer.association_id == association_id).first()
        period = db.query(BillingPeriod).filter(BillingPeriod.id == entry.billing_period_id,
                                                 BillingPeriod.association_id == association_id).first()
        if consumer is None or period is None:
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "Consumer or billing period not found in your association."})
            continue
        if not _reader_can_access(db, actor, consumer.id, association_id):
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "This consumer is not assigned to your meter-reader account."})
            continue
        if entry.device_captured_at.tzinfo is None:
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "Device timestamp must include a timezone."})
            continue
        device = db.query(ReadingDevice).filter(
            ReadingDevice.association_id == association_id, ReadingDevice.user_id == actor.id,
            ReadingDevice.device_key == entry.device_key, ReadingDevice.status == "active").first()
        if device is None:
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "Device is not authorized. Enroll it and request association authorization."})
            continue
        if entry.current_reading < entry.previous_reading:
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "Current reading cannot be lower than previous reading."})
            continue
        if entry.local_edits:
            if entry.initial_current_reading is None:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                                "reason": "initial_current_reading is required when local edits are included."})
                continue
            edit_cursor = entry.initial_current_reading
            last_edit_time = _utc(entry.device_captured_at)
            invalid_edit = entry.initial_current_reading < entry.previous_reading
            for edit in entry.local_edits:
                if (edit.device_captured_at.tzinfo is None or edit.new_value < entry.previous_reading
                        or _utc(edit.device_captured_at) < last_edit_time):
                    invalid_edit = True
                    break
                edit_cursor = edit.new_value
                last_edit_time = _utc(edit.device_captured_at)
            if invalid_edit or edit_cursor != entry.current_reading:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                                "reason": "Offline edit history is invalid or does not end at current_reading."})
                continue

        existing_reading = db.query(MeterReading).filter(
            MeterReading.association_id == association_id,
            MeterReading.consumer_id == consumer.id,
            MeterReading.billing_period_id == period.id).first()
        has_issued_bill = bool(existing_reading and db.query(Bill.id).filter(
            Bill.association_id == association_id, Bill.meter_reading_id == existing_reading.id).first())
        later_capture_candidate = bool(existing_reading and
                                       _utc(entry.device_captured_at) > _utc(existing_reading.device_captured_at))
        resolution = existing_reading_resolution(bool(existing_reading), later_capture_candidate, has_issued_bill)
        promote_later_capture = resolution == "PROMOTE_LATER"
        needs_duplicate_review = resolution == "DUPLICATE_REVIEW"
        photo_image = None
        if entry.photo_image_base64:
            if not entry.photo_content_type:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                                "reason": "Photo content type is required when a meter photo is attached."})
                continue
            try:
                photo_image = _decode_meter_photo(entry.photo_image_base64, entry.photo_content_type)
            except HTTPException as exc:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                                "reason": exc.detail})
                continue
        elif entry.photo_content_type:
            results.append({"client_submission_id": str(entry.client_submission_id), "status": "REJECTED",
                            "reason": "Photo image data is missing."})
            continue
        submission = ReadingSubmission(
            client_submission_id=entry.client_submission_id, association_id=association_id,
            consumer_id=consumer.id, billing_period_id=period.id, meter_reader_user_id=actor.id,
            device_id=device.id, previous_reading=entry.previous_reading,
            current_reading=entry.current_reading, device_captured_at=entry.device_captured_at,
            status="DUPLICATE_REVIEW" if needs_duplicate_review else "PENDING",
            photo_reference=entry.photo_reference, photo_image=photo_image,
            photo_content_type=entry.photo_content_type if photo_image else None, comment=entry.comment,
            initial_current_reading=entry.initial_current_reading,
            local_edit_history=[{"client_correction_id": str(e.client_correction_id),
                                 "new_value": str(e.new_value), "reason": e.reason,
                                 "device_captured_at": e.device_captured_at.isoformat()} for e in entry.local_edits],
            linked_reading_id=existing_reading.id if needs_duplicate_review else None,
            resolution_note=("An accepted reading already exists. This submission is preserved for review; it will not overwrite the accepted reading." if needs_duplicate_review else None))
        db.add(submission)
        db.flush()
        device.last_seen_at = datetime.now(timezone.utc)
        if needs_duplicate_review:
            status_value = "DUPLICATE_REVIEW"
            note = ("A bill has already been issued or the submitted capture is not newer; manual review is required."
                    if has_issued_bill or (existing_reading and not promote_later_capture)
                    else "A competing submission was preserved for manual review.")
            submission.resolution_note = note
            _audit(db, actor, association_id, "reading.duplicate.flag", "reading_submission", submission.id,
                   f"Conflicting offline submission for consumer {consumer.account_number}; accepted reading retained")
        elif promote_later_capture:
            # The latest valid device-captured reading wins while the bill is still unissued.
            # The previous accepted submission is retained and explicitly reclassified.
            prior_submission = db.query(ReadingSubmission).filter(
                ReadingSubmission.linked_reading_id == existing_reading.id,
                ReadingSubmission.status == "SYNCED").first()
            previous_value = existing_reading.current_reading
            previous_capture = existing_reading.device_captured_at
            if prior_submission:
                prior_submission.status = "DUPLICATE_REVIEW"
                prior_submission.resolution_note = (
                    "A submission with an earlier device-captured timestamp was received later and promoted; "
                    "this prior value is retained in history for review.")
            existing_reading.client_transaction_id = entry.client_submission_id
            existing_reading.meter_reader_user_id = actor.id
            existing_reading.previous_reading = entry.previous_reading
            existing_reading.current_reading = (entry.initial_current_reading if entry.local_edits else entry.current_reading)
            existing_reading.device_captured_at = entry.device_captured_at
            existing_reading.comment = entry.comment
            submission.linked_reading_id = existing_reading.id
            submission.status = "SYNCED"
            status_value = "SYNCED"
            _audit(db, actor, association_id, "reading.latest_capture.promote", "meter_reading", existing_reading.id,
                   f"Promoted latest captured submission {entry.client_submission_id}; preserved prior value {previous_value} captured {previous_capture}")
        else:
            reading = MeterReading(client_transaction_id=entry.client_submission_id,
                                   association_id=association_id, consumer_id=consumer.id,
                                   billing_period_id=period.id, meter_reader_user_id=actor.id,
                                   previous_reading=entry.previous_reading,
                                   current_reading=(entry.initial_current_reading if entry.local_edits else entry.current_reading),
                                   device_captured_at=entry.device_captured_at,
                                   sync_status="synced", comment=entry.comment)
            db.add(reading)
            db.flush()
            submission.linked_reading_id = reading.id
            submission.status = "SYNCED"
            status_value = "SYNCED"
            _audit(db, actor, association_id, "reading.sync.accept", "meter_reading", reading.id,
                   f"Accepted offline/online reading for {consumer.account_number}; device {device.device_name}")
        pending_offline_corrections = 0
        if status_value == "SYNCED" and entry.local_edits:
            resolved_reading = existing_reading if promote_later_capture else reading
            moved_on_before_sync = db.query(MeterReading.id).filter(
                MeterReading.association_id == association_id,
                MeterReading.meter_reader_user_id == actor.id,
                MeterReading.device_captured_at > entry.device_captured_at,
            ).first() is not None or any(
                other.consumer_id != entry.consumer_id and
                _utc(other.device_captured_at) > _utc(entry.device_captured_at)
                for other in data.submissions
            )
            correction_cursor = entry.initial_current_reading
            for edit_number, edit in enumerate(entry.local_edits, start=1):
                needs_approval = edit_number > 3 or moved_on_before_sync
                correction_status = "PENDING" if needs_approval else "APPLIED"
                correction = ReadingCorrection(
                    client_correction_id=edit.client_correction_id,
                    association_id=association_id, reading_id=resolved_reading.id,
                    requested_by_user_id=actor.id, old_value=correction_cursor,
                    new_value=edit.new_value, reason=edit.reason, edit_number=edit_number,
                    requires_approval=needs_approval, status=correction_status,
                    device_captured_at=edit.device_captured_at,
                    applied_at=None if needs_approval else datetime.now(timezone.utc),
                )
                db.add(correction)
                if needs_approval:
                    pending_offline_corrections += 1
                else:
                    resolved_reading.current_reading = edit.new_value
                correction_cursor = edit.new_value
                _audit(db, actor, association_id, "reading.offline_correction." + correction_status.lower(),
                       "reading_correction", correction.id,
                       f"Offline edit {edit_number}: {correction.old_value} -> {correction.new_value}; {correction_status}; reason: {edit.reason}")
        if status_value == "SYNCED":
            # Close consumer-specific Treasurer requests when the requested reading is accepted.
            for request_item in db.query(ReadingRequest).filter(
                ReadingRequest.association_id == association_id,
                ReadingRequest.consumer_id == consumer.id,
                ReadingRequest.status == "OPEN",
            ).all():
                request_item.status = "COMPLETED"
                request_item.completed_at = datetime.now(timezone.utc)
        db.add(ReadingSyncEvent(association_id=association_id, submission_id=submission.id,
                               actor_user_id=actor.id, event_type=status_value,
                               details=f"Client submission {entry.client_submission_id}"))
        try:
            db.commit()
        except IntegrityError:
            db.rollback()
            # Concurrent devices may race for the unique consumer/period key. Preserve
            # the losing submission separately so it can be reviewed; never overwrite.
            raced = db.query(MeterReading).filter(
                MeterReading.association_id == association_id,
                MeterReading.consumer_id == consumer.id,
                MeterReading.billing_period_id == period.id).first()
            if raced:
                preserved = ReadingSubmission(
                    client_submission_id=entry.client_submission_id, association_id=association_id,
                    consumer_id=consumer.id, billing_period_id=period.id, meter_reader_user_id=actor.id,
                    previous_reading=entry.previous_reading, current_reading=entry.current_reading,
                    device_captured_at=entry.device_captured_at, status="DUPLICATE_REVIEW",
                    linked_reading_id=raced.id, photo_reference=entry.photo_reference,
                    photo_image=photo_image, photo_content_type=entry.photo_content_type if photo_image else None,
                    comment=entry.comment,
                    resolution_note="Concurrent submission conflict; accepted reading retained for manual review.")
                db.add(preserved)
                db.add(ReadingSyncEvent(association_id=association_id, actor_user_id=actor.id,
                                       event_type="DUPLICATE_REVIEW",
                                       details=f"Concurrent client submission {entry.client_submission_id}"))
                try:
                    db.commit()
                except IntegrityError:
                    db.rollback()
                results.append({"client_submission_id": str(entry.client_submission_id),
                                "status": "DUPLICATE_REVIEW",
                                "reason": "A concurrent submission was accepted first; this submission is preserved for review."})
            else:
                results.append({"client_submission_id": str(entry.client_submission_id), "status": "RETRY",
                                "reason": "Temporary database conflict. Retry using the same submission ID."})
            continue
        results.append({"client_submission_id": str(entry.client_submission_id),
                        "status": status_value,
                        "reading_id": str(submission.linked_reading_id) if submission.linked_reading_id else None,
                        "pending_corrections": pending_offline_corrections})

    for correction_entry in data.corrections:
        prior = db.query(ReadingCorrection).filter(
            ReadingCorrection.client_correction_id == correction_entry.client_correction_id).first()
        if prior:
            # Idempotency keys are client supplied; never disclose another account's
            # correction identifier or status when a key is reused across accounts.
            if prior.association_id != association_id or prior.requested_by_user_id != actor.id:
                results.append({"client_correction_id": str(correction_entry.client_correction_id),
                                "status": "REJECTED",
                                "reason": "Correction ID is already associated with another account."})
            else:
                results.append({"client_correction_id": str(correction_entry.client_correction_id),
                                "status": "ALREADY_SYNCED" if prior.status != "PENDING" else "APPROVAL_REQUIRED",
                                "correction_id": str(prior.id)})
            continue
        reading = db.query(MeterReading).filter(
            MeterReading.id == correction_entry.reading_id,
            MeterReading.association_id == association_id).first()
        if reading is None:
            results.append({"client_correction_id": str(correction_entry.client_correction_id),
                            "status": "REJECTED", "reason": "Meter reading not found in your association."})
            continue
        if correction_entry.device_captured_at.tzinfo is None or correction_entry.new_value < reading.previous_reading:
            results.append({"client_correction_id": str(correction_entry.client_correction_id),
                            "status": "REJECTED", "reason": "Invalid correction timestamp or value."})
            continue
        if not _reader_can_access(db, actor, reading.consumer_id, association_id):
            results.append({"client_correction_id": str(correction_entry.client_correction_id),
                            "status": "REJECTED", "reason": "This consumer is not assigned to your meter-reader account."})
            continue
        applied_count = db.query(func.count(ReadingCorrection.id)).filter(
            ReadingCorrection.reading_id == reading.id,
            ReadingCorrection.status.in_(["APPLIED", "APPROVED"])).scalar() or 0
        max_edit_number = db.query(func.max(ReadingCorrection.edit_number)).filter(
            ReadingCorrection.reading_id == reading.id).scalar() or 0
        pending_prior = db.query(ReadingCorrection).filter(
            ReadingCorrection.reading_id == reading.id,
            ReadingCorrection.status == "PENDING").order_by(ReadingCorrection.edit_number.desc()).first()
        later_exists = db.query(MeterReading.id).filter(
            MeterReading.association_id == association_id,
            MeterReading.meter_reader_user_id == actor.id,
            MeterReading.received_at > reading.received_at).first() is not None
        needs_approval = bool(pending_prior) or correction_requires_approval(applied_count, later_exists)
        correction = ReadingCorrection(
            client_correction_id=correction_entry.client_correction_id,
            association_id=association_id, reading_id=reading.id,
            requested_by_user_id=actor.id, old_value=(pending_prior.new_value if pending_prior else reading.current_reading),
            new_value=correction_entry.new_value, reason=correction_entry.reason,
            edit_number=max_edit_number + 1, requires_approval=needs_approval,
            status="PENDING" if needs_approval else "APPLIED",
            device_captured_at=correction_entry.device_captured_at,
            applied_at=None if needs_approval else datetime.now(timezone.utc))
        db.add(correction)
        db.flush()
        if not needs_approval:
            reading.current_reading = correction_entry.new_value
        _audit(db, actor, association_id, "reading.offline_correction.request", "reading_correction", correction.id,
               f"Offline correction {correction.old_value} -> {correction.new_value}; reason: {correction.reason}; status: {correction.status}")
        db.commit()
        results.append({"client_correction_id": str(correction_entry.client_correction_id),
                        "status": "APPROVAL_REQUIRED" if needs_approval else "SYNCED",
                        "correction_id": str(correction.id)})
    return {"results": results}


@router.get("/meter-readings/sync/status")
def sync_status(actor: User = Depends(require_permission("reading.view")),
                db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    rows = db.query(ReadingSubmission).filter(
        ReadingSubmission.association_id == association_id,
        ReadingSubmission.meter_reader_user_id == actor.id).order_by(ReadingSubmission.received_at.desc()).limit(200).all()
    return [{"client_submission_id": str(x.client_submission_id), "status": x.status,
             "consumer_id": str(x.consumer_id), "billing_period_id": str(x.billing_period_id),
             "received_at": x.received_at, "resolution_note": x.resolution_note} for x in rows]


@router.get("/meter-readings/conflicts")
def list_reading_conflicts(actor: User = Depends(require_permission("reading.view")),
                           db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    query = db.query(ReadingSubmission, Consumer).join(
        Consumer, (Consumer.id == ReadingSubmission.consumer_id) &
        (Consumer.association_id == association_id)).filter(
        ReadingSubmission.association_id == association_id,
        ReadingSubmission.status == "DUPLICATE_REVIEW")
    if not _can_access_all_readings(db, actor, association_id):
        query = query.filter(ReadingSubmission.consumer_id.in_(
            db.query(ReaderConsumerAssignment.consumer_id).filter(
                ReaderConsumerAssignment.association_id == association_id,
                ReaderConsumerAssignment.reader_user_id == actor.id)))
    rows = query.order_by(ReadingSubmission.received_at).all()
    return [{"submission_id": str(sub.id), "client_submission_id": str(sub.client_submission_id),
             "consumer_id": str(sub.consumer_id), "account_number": consumer.account_number,
             "billing_period_id": str(sub.billing_period_id), "current_reading": str(sub.current_reading),
             "device_captured_at": sub.device_captured_at, "received_at": sub.received_at,
             "meter_reader_user_id": str(sub.meter_reader_user_id),
             "linked_reading_id": str(sub.linked_reading_id) if sub.linked_reading_id else None,
             "resolution_note": sub.resolution_note} for sub, consumer in rows]


@router.post("/reading-submissions/{submission_id}/resolve")
def resolve_reading_conflict(submission_id: UUID, decision: str = Query(pattern="^(retain_existing|accept_candidate)$"),
                             actor: User = Depends(require_permission("reading.correct.approve")),
                             db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    submission = db.query(ReadingSubmission).filter(
        ReadingSubmission.id == submission_id, ReadingSubmission.association_id == association_id,
        ReadingSubmission.status == "DUPLICATE_REVIEW").first()
    if submission is None or submission.linked_reading_id is None:
        raise HTTPException(404, "Unresolved reading conflict not found.")
    reading = db.query(MeterReading).filter(MeterReading.id == submission.linked_reading_id,
                                            MeterReading.association_id == association_id).first()
    if reading is None:
        raise HTTPException(404, "Accepted meter reading not found.")
    if decision == "accept_candidate":
        issued_bill = db.query(Bill.id).filter(Bill.association_id == association_id,
                                              Bill.meter_reading_id == reading.id).first()
        if issued_bill:
            raise HTTPException(409, "A bill has already been issued. Use the approved reading-correction workflow instead.")
        old_value = reading.current_reading
        old_reader = reading.meter_reader_user_id
        displaced_submission = db.query(ReadingSubmission).filter(
            ReadingSubmission.association_id == association_id,
            ReadingSubmission.linked_reading_id == reading.id,
            ReadingSubmission.status == "SYNCED",
            ReadingSubmission.id != submission.id,
        ).first()
        if displaced_submission:
            displaced_submission.status = "REJECTED"
            displaced_submission.resolution_note = f"Replaced by an explicit conflict decision from {actor.username}."
        reading.client_transaction_id = submission.client_submission_id
        reading.previous_reading = submission.previous_reading
        reading.current_reading = submission.current_reading
        reading.device_captured_at = submission.device_captured_at
        reading.meter_reader_user_id = submission.meter_reader_user_id
        reading.comment = submission.comment
        # The explicit conflict decision is an administrator approval. Preserve every
        # offline edit as an approved correction record instead of dropping its history.
        local_history = submission.local_edit_history or []
        cursor_value = submission.initial_current_reading or submission.previous_reading
        for edit_number, edit in enumerate(local_history, start=1):
            new_value = Decimal(str(edit["new_value"]))
            correction = ReadingCorrection(
                client_correction_id=UUID(edit["client_correction_id"]),
                association_id=association_id, reading_id=reading.id,
                requested_by_user_id=submission.meter_reader_user_id,
                reviewed_by_user_id=actor.id, old_value=cursor_value, new_value=new_value,
                reason=edit["reason"], edit_number=edit_number,
                requires_approval=edit_number > 3, status="APPROVED",
                device_captured_at=datetime.fromisoformat(edit["device_captured_at"]),
                reviewed_at=datetime.now(timezone.utc), applied_at=datetime.now(timezone.utc),
            )
            db.add(correction)
            cursor_value = new_value
        submission.status = "SYNCED"
        submission.resolution_note = f"Accepted after explicit conflict decision by {actor.username}; replaced unbilled candidate value {old_value} from reader {old_reader}. Offline edit history was retained and approved."
        action = "reading.conflict.accept_candidate"
    else:
        submission.status = "REJECTED"
        submission.resolution_note = f"Existing accepted reading retained by {actor.username}."
        action = "reading.conflict.retain_existing"
    _audit(db, actor, association_id, action, "reading_submission", submission.id,
           f"Conflict decision={decision}; linked reading={reading.id}")
    db.commit()
    return {"submission_id": str(submission.id), "decision": decision, "status": submission.status}


@router.post("/meter-readings/{reading_id}/corrections", status_code=201)
def request_correction(reading_id: UUID, data: CorrectionIn,
                       actor: User = Depends(require_permission("reading.correct")),
                       db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    reading = db.query(MeterReading).filter(MeterReading.id == reading_id,
                                            MeterReading.association_id == association_id).first()
    if reading is None:
        raise HTTPException(404, "Meter reading not found.")
    if not _reader_can_access(db, actor, reading.consumer_id, association_id):
        raise HTTPException(404, "Meter reading not found.")
    if data.new_value < reading.previous_reading:
        raise HTTPException(400, "Corrected reading cannot be lower than the previous reading.")
    pending_correction = db.query(ReadingCorrection.id).filter(
        ReadingCorrection.reading_id == reading.id,
        ReadingCorrection.status == "PENDING").first()
    if pending_correction:
        raise HTTPException(409, "A previous correction is awaiting approval. Resolve it before submitting another correction.")
    count = db.query(func.count(ReadingCorrection.id)).filter(
        ReadingCorrection.reading_id == reading.id,
        ReadingCorrection.status.in_(["APPLIED", "APPROVED"])).scalar() or 0
    # Determine whether this reader has already completed a later reading using
    # server-received order; do not trust a client-supplied moved-on flag.
    later_reading_exists = db.query(MeterReading.id).filter(
        MeterReading.association_id == association_id,
        MeterReading.meter_reader_user_id == actor.id,
        MeterReading.received_at > reading.received_at,
    ).first() is not None
    requires_approval = correction_requires_approval(count, later_reading_exists)
    correction = ReadingCorrection(association_id=association_id, reading_id=reading.id,
                                   requested_by_user_id=actor.id, old_value=reading.current_reading,
                                   new_value=data.new_value, reason=data.reason,
                                   edit_number=count + 1, requires_approval=requires_approval,
                                   status="PENDING" if requires_approval else "APPLIED",
                                   applied_at=None if requires_approval else datetime.now(timezone.utc))
    db.add(correction)
    db.flush()
    if not requires_approval:
        reading.current_reading = data.new_value
    _audit(db, actor, association_id, "reading.correction.request", "reading_correction", correction.id,
           f"Reading {reading.id}: {correction.old_value} -> {correction.new_value}; reason: {data.reason}; status {correction.status}")
    db.commit()
    return {"correction_id": str(correction.id), "status": correction.status,
            "requires_approval": requires_approval, "edit_number": correction.edit_number}


@router.get("/reading-corrections/pending")
def list_pending_corrections(actor: User = Depends(require_permission("reading.correct.approve")),
                             db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    rows = db.query(ReadingCorrection, MeterReading, Consumer).join(
        MeterReading, (MeterReading.id == ReadingCorrection.reading_id) &
        (MeterReading.association_id == association_id)).join(
        Consumer, (Consumer.id == MeterReading.consumer_id) &
        (Consumer.association_id == association_id)).filter(
        ReadingCorrection.association_id == association_id,
        ReadingCorrection.status == "PENDING").order_by(
            ReadingCorrection.requested_at, ReadingCorrection.edit_number).all()
    return [{"correction_id": str(c.id), "reading_id": str(r.id),
             "consumer_id": str(consumer.id), "account_number": consumer.account_number,
             "old_value": str(c.old_value), "new_value": str(c.new_value),
             "reason": c.reason, "edit_number": c.edit_number,
             "requested_by_user_id": str(c.requested_by_user_id),
             "requested_at": c.requested_at, "device_captured_at": c.device_captured_at}
            for c, r, consumer in rows]


@router.post("/reading-corrections/{correction_id}/decision")
def decide_correction(correction_id: UUID, approve: bool,
                      actor: User = Depends(require_permission("reading.correct.approve")),
                      db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    correction = db.query(ReadingCorrection).filter(
        ReadingCorrection.id == correction_id,
        ReadingCorrection.association_id == association_id,
        ReadingCorrection.status == "PENDING").first()
    if correction is None:
        raise HTTPException(404, "Pending correction not found.")
    reading = db.query(MeterReading).filter(MeterReading.id == correction.reading_id,
                                            MeterReading.association_id == association_id).first()
    if reading is None:
        raise HTTPException(404, "Meter reading not found.")
    earlier_pending = db.query(ReadingCorrection.id).filter(
        ReadingCorrection.reading_id == correction.reading_id,
        ReadingCorrection.status == "PENDING",
        ReadingCorrection.edit_number < correction.edit_number).first()
    if earlier_pending:
        raise HTTPException(409, "Approve or reject earlier pending corrections first.")
    correction.reviewed_by_user_id = actor.id
    correction.reviewed_at = datetime.now(timezone.utc)
    correction.status = "APPROVED" if approve else "REJECTED"
    if approve:
        # Do not apply a stale correction over a later valid edit.
        if reading.current_reading != correction.old_value:
            correction.status = "REJECTED"
            db.commit()
            raise HTTPException(409, "Reading changed after this correction was requested. Submit a new correction.")
        reading.current_reading = correction.new_value
        correction.applied_at = datetime.now(timezone.utc)
    _audit(db, actor, association_id, f"reading.correction.{correction.status.lower()}",
           "reading_correction", correction.id, f"Decision by {actor.username}; reason: {correction.reason}")
    db.commit()
    return {"correction_id": str(correction.id), "status": correction.status}


@router.get("/meter-readings/{reading_id}")
def get_reading(reading_id: UUID,
                actor: User = Depends(require_permission("reading.view")),
                db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    reading = db.query(MeterReading).filter(MeterReading.id == reading_id,
                                            MeterReading.association_id == association_id).first()
    if reading is None or not _reader_can_access(db, actor, reading.consumer_id, association_id):
        raise HTTPException(404, "Meter reading not found.")
    consumer = _consumer(db, reading.consumer_id, association_id)
    return {"reading_id": str(reading.id), "consumer_id": str(consumer.id),
            "account_number": consumer.account_number, "billing_period_id": str(reading.billing_period_id),
            "previous_reading": str(reading.previous_reading), "current_reading": str(reading.current_reading),
            "meter_reader_user_id": str(reading.meter_reader_user_id),
            "device_captured_at": reading.device_captured_at, "received_at": reading.received_at,
            "sync_status": reading.sync_status, "comment": reading.comment}


@router.get("/meter-readings/{reading_id}/photo")
def get_meter_reading_photo(
    reading_id: UUID,
    actor: User = Depends(require_permission("reading.view")),
    db: Session = Depends(get_db),
):
    association_id = _assoc(actor)
    reading = db.query(MeterReading).filter(
        MeterReading.id == reading_id,
        MeterReading.association_id == association_id,
    ).first()
    if reading is None or not _reader_can_access(db, actor, reading.consumer_id, association_id):
        raise HTTPException(404, "Meter reading not found.")
    submission = db.query(ReadingSubmission).filter(
        ReadingSubmission.linked_reading_id == reading.id,
        ReadingSubmission.association_id == association_id,
        ReadingSubmission.status == "SYNCED",
        ReadingSubmission.photo_image.isnot(None),
    ).order_by(ReadingSubmission.received_at.desc()).first()
    if submission is None:
        raise HTTPException(404, "No meter photo is stored for this reading.")
    return Response(
        content=submission.photo_image,
        media_type=submission.photo_content_type or "application/octet-stream",
        headers={"Cache-Control": "no-store, private", "X-Content-Type-Options": "nosniff"},
    )


@router.get("/meter-readings/{reading_id}/history")
def reading_history(reading_id: UUID,
                    actor: User = Depends(require_permission("reading.view")),
                    db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    reading = db.query(MeterReading).filter(MeterReading.id == reading_id,
                                            MeterReading.association_id == association_id).first()
    if reading is None or not _reader_can_access(db, actor, reading.consumer_id, association_id):
        raise HTTPException(404, "Meter reading not found.")
    corrections = db.query(ReadingCorrection).filter(
        ReadingCorrection.reading_id == reading.id,
        ReadingCorrection.association_id == association_id).order_by(ReadingCorrection.requested_at).all()
    return {"reading_id": str(reading.id), "original_reading": str(reading.current_reading if not corrections else corrections[0].old_value),
            "current_reading": str(reading.current_reading),
            "corrections": [{"id": str(c.id), "old_value": str(c.old_value), "new_value": str(c.new_value),
                             "reason": c.reason, "edit_number": c.edit_number, "status": c.status,
                             "requires_approval": c.requires_approval, "requested_by": str(c.requested_by_user_id),
                             "reviewed_by": str(c.reviewed_by_user_id) if c.reviewed_by_user_id else None,
                             "requested_at": c.requested_at, "reviewed_at": c.reviewed_at,
                             "applied_at": c.applied_at} for c in corrections]}


@router.post("/reading-requests", status_code=201)
def create_reading_request(data: ReadingRequestIn,
                          actor: User = Depends(require_permission("reading.request")),
                          db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    if data.consumer_id:
        _consumer(db, data.consumer_id, association_id)
    item = ReadingRequest(association_id=association_id, consumer_id=data.consumer_id,
                          requested_by_user_id=actor.id, task_description=data.task_description)
    db.add(item)
    db.flush()
    _audit(db, actor, association_id, "reading.request.create", "reading_request", item.id,
           f"Reading request: {data.task_description}")
    db.commit()
    return {"request_id": str(item.id), "status": item.status}


@router.get("/reading-requests")
def list_reading_requests(actor: User = Depends(require_permission("reading.view")),
                          db: Session = Depends(get_db)):
    association_id = _assoc(actor)
    request_query = db.query(ReadingRequest).filter(
        ReadingRequest.association_id == association_id,
        ReadingRequest.status == "OPEN")
    if not _can_access_all_readings(db, actor, association_id):
        assigned_consumer_ids = db.query(ReaderConsumerAssignment.consumer_id).filter(
            ReaderConsumerAssignment.association_id == association_id,
            ReaderConsumerAssignment.reader_user_id == actor.id)
        request_query = request_query.filter(
            (ReadingRequest.consumer_id.is_(None)) | (ReadingRequest.consumer_id.in_(assigned_consumer_ids)))
    rows = request_query.order_by(ReadingRequest.requested_at.desc()).all()
    return [{"id": str(x.id), "consumer_id": str(x.consumer_id) if x.consumer_id else None,
             "task_description": x.task_description, "requested_by_user_id": str(x.requested_by_user_id),
             "requested_at": x.requested_at, "status": x.status} for x in rows]


@router.get("/billing-periods")
def list_billing_periods(actor: User = Depends(require_permission("reading.view")),
                        db: Session = Depends(get_db)):
    """List billing periods belonging only to the signed-in staff member's association."""
    association_id = _assoc(actor)
    rows = db.query(BillingPeriod).filter(
        BillingPeriod.association_id == association_id
    ).order_by(BillingPeriod.starts_on.desc(), BillingPeriod.period_code.desc()).all()
    return {"items": [
        {"id": str(period.id), "period_code": period.period_code,
         "starts_on": period.starts_on, "ends_on": period.ends_on,
         "status": period.status}
        for period in rows
    ]}
