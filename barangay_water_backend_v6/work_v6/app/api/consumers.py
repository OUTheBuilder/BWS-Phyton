import base64
import binascii
from datetime import datetime, timezone
import secrets
from decimal import Decimal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException, Query, Response
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.core.permissions import require_permission
from app.core.security import hash_password
from app.db.session import get_db
from app.models.identity import User
from app.models.organization import Association
from app.models.operations import AuditLog, Consumer, WaterMeter

router = APIRouter(tags=["consumers and meters"])


class ConsumerCreate(BaseModel):
    account_number: str = Field(min_length=1, max_length=40)
    first_name: str = Field(min_length=1, max_length=100)
    middle_name: str | None = Field(default=None, max_length=100)
    last_name: str = Field(min_length=1, max_length=100)
    address: str = Field(min_length=1, max_length=500)
    sitio_purok: str | None = Field(default=None, max_length=160)
    contact_number: str | None = Field(default=None, max_length=40)
    show_meter_photo: bool = False
    selfie_image_base64: str | None = Field(default=None, max_length=7000000)
    selfie_content_type: str | None = Field(default=None, max_length=80)


class ConsumerSelfieUpload(BaseModel):
    image_base64: str = Field(min_length=100, max_length=7000000)
    content_type: str = Field(pattern=r"^image/(jpeg|png|webp)$")


class ConsumerAccountCreate(BaseModel):
    username: str | None = Field(default=None, min_length=4, max_length=80)


class ConsumerUpdate(BaseModel):
    first_name: str | None = Field(default=None, min_length=1, max_length=100)
    middle_name: str | None = Field(default=None, max_length=100)
    last_name: str | None = Field(default=None, min_length=1, max_length=100)
    address: str | None = Field(default=None, max_length=500)
    sitio_purok: str | None = Field(default=None, max_length=160)
    contact_number: str | None = Field(default=None, max_length=40)
    show_meter_photo: bool | None = None


class MeterInstall(BaseModel):
    installed_at: datetime
    initial_reading: Decimal = Field(ge=0, max_digits=14, decimal_places=3)


class MeterReplacement(BaseModel):
    replaced_at: datetime
    final_old_reading: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    initial_new_reading: Decimal = Field(ge=0, max_digits=14, decimal_places=3)
    reason: str = Field(min_length=3, max_length=500)


def _decode_selfie(image_base64: str, content_type: str) -> bytes:
    if content_type not in {"image/jpeg", "image/png", "image/webp"}:
        raise HTTPException(422, "Selfie must be JPEG, PNG, or WebP.")
    try:
        image_bytes = base64.b64decode(image_base64, validate=True)
    except (binascii.Error, ValueError):
        raise HTTPException(422, "Selfie image data is invalid.")
    if not 100 <= len(image_bytes) <= 5 * 1024 * 1024:
        raise HTTPException(422, "Selfie image must be between 100 bytes and 5 MB.")
    signatures = {
        "image/jpeg": image_bytes.startswith(bytes.fromhex("FFD8FF")),
        "image/png": image_bytes.startswith(bytes.fromhex("89504E470D0A1A0A")),
        "image/webp": len(image_bytes) >= 12 and image_bytes[:4] == b"RIFF" and image_bytes[8:12] == b"WEBP",
    }
    if not signatures[content_type]:
        raise HTTPException(422, "The selected file does not match its image format.")
    return image_bytes


def _association_id(user: User) -> UUID:
    if not user.association_id:
        raise HTTPException(403, "This account is not assigned to an association.")
    return user.association_id


def _consumer_in_scope(db: Session, consumer_id: UUID, association_id: UUID) -> Consumer:
    item = db.query(Consumer).filter(
        Consumer.id == consumer_id, Consumer.association_id == association_id
    ).first()
    if item is None:
        raise HTTPException(404, "Consumer not found.")
    return item


def _current_meter_in_scope(db: Session, consumer_id: UUID, association_id: UUID):
    return db.query(WaterMeter).filter(
        WaterMeter.association_id == association_id,
        WaterMeter.consumer_id == consumer_id,
        WaterMeter.is_current.is_(True)
    ).first()


def _audit(db: Session, actor: User, association_id: UUID, action: str,
           entity_type: str, entity_id: UUID, summary: str):
    db.add(AuditLog(association_id=association_id, actor_user_id=actor.id,
                    action=action, entity_type=entity_type,
                    entity_id=str(entity_id), change_summary=summary))


def _consumer_out(item: Consumer):
    return {
        "id": str(item.id), "association_id": str(item.association_id),
        "account_number": item.account_number, "first_name": item.first_name,
        "middle_name": item.middle_name, "last_name": item.last_name,
        "address": item.address, "sitio_purok": item.sitio_purok,
        "contact_number": item.contact_number, "status": item.status,
        "show_meter_photo": item.show_meter_photo,
        "has_selfie": item.selfie_image is not None,
        "created_at": item.created_at,
    }


@router.post("/consumers", status_code=201)
def create_consumer(data: ConsumerCreate,
                    actor: User = Depends(require_permission("consumer.manage")),
                    db: Session = Depends(get_db)):
    association_id = _association_id(actor)
    association = db.query(Association).filter(
        Association.id == association_id, Association.is_active.is_(True)
    ).first()
    if association is None:
        raise HTTPException(403, "Your association is inactive.")
    if db.query(Consumer.id).filter(
        Consumer.association_id == association_id,
        Consumer.account_number == data.account_number
    ).first():
        raise HTTPException(409, "That account number is already used in your association.")
    if not data.selfie_image_base64 or not data.selfie_content_type:
        raise HTTPException(422, "A consumer selfie is required during registration.")
    payload = data.model_dump(exclude={"selfie_image_base64", "selfie_content_type"})
    item = Consumer(association_id=association_id, **payload)
    if data.selfie_image_base64:
        image_bytes = _decode_selfie(data.selfie_image_base64, data.selfie_content_type)
        item.selfie_image = image_bytes
        item.selfie_content_type = data.selfie_content_type
        item.selfie_uploaded_by_user_id = actor.id
        item.selfie_uploaded_at = datetime.now(timezone.utc)
    db.add(item)
    db.flush()
    _audit(db, actor, association_id, "consumer.create", "consumer", item.id,
           f"Created consumer account {item.account_number}")
    db.commit()
    db.refresh(item)
    return _consumer_out(item)


@router.post("/consumers/{consumer_id}/account", status_code=201)
def create_consumer_login_account(
    consumer_id: UUID,
    data: ConsumerAccountCreate,
    actor: User = Depends(require_permission("consumer.manage")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    consumer = _consumer_in_scope(db, consumer_id, association_id)
    existing_account = db.query(User).filter(User.consumer_id == consumer.id).first()
    if consumer.selfie_image is None:
        raise HTTPException(409, "Upload the required consumer selfie before creating the login account.")
    if existing_account:
        raise HTTPException(409, "This consumer already has a login account.")
    username = (data.username or consumer.account_number).strip()
    if len(username) < 4:
        username = f"consumer-{consumer.account_number}"
    if db.query(User.id).filter(User.username == username).first():
        raise HTTPException(409, "That username is already used. Choose a different consumer username.")
    temporary_password = secrets.token_urlsafe(12)
    association = db.query(Association).filter(Association.id == association_id).first()
    account = User(
        username=username,
        password_hash=hash_password(temporary_password),
        first_name=consumer.first_name,
        middle_name=consumer.middle_name,
        last_name=consumer.last_name,
        account_type="consumer",
        barangay_id=association.barangay_id if association else actor.barangay_id,
        association_id=association_id,
        consumer_id=consumer.id,
        must_change_password=True,
        is_active=True,
    )
    db.add(account)
    db.flush()
    _audit(db, actor, association_id, "consumer.account.create", "user", account.id,
           f"Created consumer login for account {consumer.account_number}; username {username}.")
    db.commit()
    return {
        "user_id": str(account.id),
        "consumer_id": str(consumer.id),
        "account_number": consumer.account_number,
        "username": username,
        "temporary_password": temporary_password,
        "must_change_password": True,
        "message": "Give this initial account slip privately to the consumer. The password is shown only once.",
    }


@router.get("/consumers")
def list_consumers(search: str | None = Query(default=None, max_length=120),
                   status_filter: str | None = Query(default=None, alias="status", max_length=40),
                   limit: int = Query(default=50, ge=1, le=200),
                   offset: int = Query(default=0, ge=0),
                   actor: User = Depends(require_permission("consumer.view")),
                   db: Session = Depends(get_db)):
    association_id = _association_id(actor)
    query = db.query(Consumer).filter(Consumer.association_id == association_id)
    if status_filter:
        query = query.filter(Consumer.status == status_filter)
    if search:
        term = f"%{search.strip()}%"
        query = query.filter(
            Consumer.account_number.ilike(term) |
            Consumer.first_name.ilike(term) |
            Consumer.last_name.ilike(term)
        )
    rows = query.order_by(Consumer.last_name, Consumer.first_name).offset(offset).limit(limit).all()
    return {"items": [_consumer_out(row) for row in rows], "limit": limit, "offset": offset}


@router.get("/consumers/{consumer_id}")
def get_consumer(consumer_id: UUID, actor: User = Depends(require_permission("consumer.view")),
                 db: Session = Depends(get_db)):
    return _consumer_out(_consumer_in_scope(db, consumer_id, _association_id(actor)))


@router.patch("/consumers/{consumer_id}")
def update_consumer(consumer_id: UUID, data: ConsumerUpdate,
                    actor: User = Depends(require_permission("consumer.manage")),
                    db: Session = Depends(get_db)):
    association_id = _association_id(actor)
    item = _consumer_in_scope(db, consumer_id, association_id)
    changes = data.model_dump(exclude_unset=True)
    if not changes:
        return _consumer_out(item)
    before = {key: getattr(item, key) for key in changes}
    for key, value in changes.items():
        setattr(item, key, value)
    after = {key: getattr(item, key) for key in changes}
    _audit(db, actor, association_id, "consumer.update", "consumer", item.id,
           f"Changed values: before={before}; after={after}")
    db.commit()
    db.refresh(item)
    return _consumer_out(item)


@router.post("/consumers/{consumer_id}/meter", status_code=201)
def install_meter(consumer_id: UUID, data: MeterInstall,
                  actor: User = Depends(require_permission("consumer.manage")),
                  db: Session = Depends(get_db)):
    association_id = _association_id(actor)
    consumer = _consumer_in_scope(db, consumer_id, association_id)
    current = _current_meter_in_scope(db, consumer.id, association_id)
    if current:
        raise HTTPException(409, "This consumer already has a current water meter. Use the replacement workflow.")
    if data.installed_at.tzinfo is None:
        raise HTTPException(400, "installed_at must include a timezone.")
    meter = WaterMeter(association_id=association_id, consumer_id=consumer.id,
                       installed_at=data.installed_at, initial_reading=data.initial_reading,
                       is_current=True)
    db.add(meter)
    db.flush()
    _audit(db, actor, association_id, "meter.install", "water_meter", meter.id,
           f"Installed for account {consumer.account_number}; initial reading {data.initial_reading}")
    db.commit()
    return {"id": str(meter.id), "consumer_id": str(consumer.id),
            "installed_at": meter.installed_at, "initial_reading": str(meter.initial_reading),
            "is_current": True}


@router.post("/consumers/{consumer_id}/meter/replace", status_code=201)
def replace_meter(consumer_id: UUID, data: MeterReplacement,
                  actor: User = Depends(require_permission("consumer.manage")),
                  db: Session = Depends(get_db)):
    association_id = _association_id(actor)
    consumer = _consumer_in_scope(db, consumer_id, association_id)
    old = _current_meter_in_scope(db, consumer.id, association_id)
    if old is None:
        raise HTTPException(409, "No current meter exists for this consumer.")
    if data.replaced_at.tzinfo is None:
        raise HTTPException(400, "replaced_at must include a timezone.")
    if data.replaced_at < old.installed_at:
        raise HTTPException(400, "Replacement time cannot be earlier than installation.")
    old.removed_at = data.replaced_at
    old.final_reading = data.final_old_reading
    old.replacement_reason = data.reason
    old.is_current = False
    new_meter = WaterMeter(association_id=association_id, consumer_id=consumer.id,
                           installed_at=data.replaced_at, initial_reading=data.initial_new_reading,
                           is_current=True)
    db.add(new_meter)
    db.flush()
    _audit(db, actor, association_id, "meter.replace", "water_meter", new_meter.id,
           f"Account {consumer.account_number}; old final {data.final_old_reading}; "
           f"new initial {data.initial_new_reading}; reason: {data.reason}")
    db.commit()
    return {"old_meter_id": str(old.id), "old_final_reading": str(data.final_old_reading),
            "new_meter_id": str(new_meter.id), "new_initial_reading": str(new_meter.initial_reading),
            "replaced_at": data.replaced_at, "reason": data.reason}



@router.put("/consumers/{consumer_id}/selfie")
def upload_consumer_selfie(
    consumer_id: UUID,
    data: ConsumerSelfieUpload,
    actor: User = Depends(require_permission("consumer.manage")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    consumer = _consumer_in_scope(db, consumer_id, association_id)
    image_bytes = _decode_selfie(data.image_base64, data.content_type)
    consumer.selfie_image = image_bytes
    consumer.selfie_content_type = data.content_type
    consumer.selfie_uploaded_by_user_id = actor.id
    consumer.selfie_uploaded_at = datetime.now(timezone.utc)
    _audit(db, actor, association_id, "consumer.selfie.upload", "consumer", consumer.id,
           f"Uploaded or replaced required consumer selfie for account {consumer.account_number}.")
    db.commit()
    return {
        "consumer_id": str(consumer.id),
        "has_selfie": True,
        "content_type": consumer.selfie_content_type,
        "uploaded_at": consumer.selfie_uploaded_at,
        "uploaded_by_user_id": str(actor.id),
    }


@router.get("/consumers/{consumer_id}/selfie")
def get_consumer_selfie(
    consumer_id: UUID,
    actor: User = Depends(require_permission("consumer.view")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    consumer = _consumer_in_scope(db, consumer_id, association_id)
    if not consumer.selfie_image or not consumer.selfie_content_type:
        raise HTTPException(404, "No consumer selfie has been uploaded.")
    return Response(
        content=consumer.selfie_image,
        media_type=consumer.selfie_content_type,
        headers={"Cache-Control": "no-store, private", "X-Content-Type-Options": "nosniff"},
    )
