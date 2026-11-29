import base64
import binascii
from decimal import Decimal
from typing import Literal
from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException, Response
from pydantic import BaseModel, Field
from sqlalchemy import func
from sqlalchemy.orm import Session
from app.api.deps import get_current_user
from app.db.session import get_db
from app.core.billing_service import assess_overdue_for_association
from app.models.identity import User
from app.models.operations import (
    Consumer, Bill, BillingPeriod, MeterReading, ReadingSubmission,
    Payment, PaymentAllocation, AssociationPaymentSettings, AssociationBillingSettings, BillPenalty, AuditLog,
)

router = APIRouter(prefix="/consumer-portal", tags=["consumer portal"])


class ConsumerOnlinePaymentIn(BaseModel):
    bill_id: UUID
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    method: Literal["gcash", "maya"]
    transaction_reference: str = Field(min_length=3, max_length=160)
    proof_reference: str | None = Field(default=None, max_length=500)
    proof_image_base64: str | None = Field(default=None, max_length=7_000_000)
    proof_content_type: Literal["image/jpeg", "image/png", "image/webp"] | None = None


def _decode_proof_image(encoded: str, content_type: str) -> bytes:
    if content_type not in {"image/jpeg", "image/png", "image/webp"}:
        raise HTTPException(422, "Proof image must be JPEG, PNG, or WebP.")
    try:
        image = base64.b64decode(encoded, validate=True)
    except (binascii.Error, ValueError):
        raise HTTPException(422, "Proof image is not valid base64.")
    if len(image) < 100 or len(image) > 5 * 1024 * 1024:
        raise HTTPException(422, "Proof image must be between 100 bytes and 5 MB.")
    valid_signature = (
        (content_type == "image/jpeg" and image.startswith(b"\xff\xd8\xff")) or
        (content_type == "image/png" and image.startswith(b"\x89PNG\r\n\x1a\n")) or
        (content_type == "image/webp" and image.startswith(b"RIFF") and image[8:12] == b"WEBP")
    )
    if not valid_signature:
        raise HTTPException(422, "Proof image content does not match its declared type.")
    return image


def _consumer(actor: User, db: Session) -> Consumer:
    if actor.account_type != "consumer" or actor.consumer_id is None or actor.association_id is None:
        raise HTTPException(403, "This feature is available only to a linked consumer account.")
    item = db.query(Consumer).filter(
        Consumer.id == actor.consumer_id,
        Consumer.association_id == actor.association_id,
    ).first()
    if item is None:
        raise HTTPException(403, "The consumer account is not linked to an active consumer record.")
    return item


def _bill_balance(db: Session, bill: Bill):
    paid = db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
        PaymentAllocation.bill_id == bill.id,
        PaymentAllocation.association_id == bill.association_id,
    ).scalar() or Decimal("0.00")
    penalties = db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
        BillPenalty.bill_id == bill.id,
        BillPenalty.association_id == bill.association_id,
    ).scalar() or Decimal("0.00")
    return Decimal(bill.total_amount) + Decimal(penalties) - Decimal(paid), Decimal(paid), Decimal(penalties)


@router.get("/profile")
def consumer_profile(actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    consumer = _consumer(actor, db)
    return {
        "consumer_id": str(consumer.id),
        "association_id": str(consumer.association_id),
        "account_number": consumer.account_number,
        "first_name": consumer.first_name,
        "middle_name": consumer.middle_name,
        "last_name": consumer.last_name,
        "address": consumer.address,
        "sitio_purok": consumer.sitio_purok,
        "contact_number": consumer.contact_number,
        "status": consumer.status,
        "show_meter_photo": consumer.show_meter_photo,
    }


@router.get("/bills")
def consumer_bills(actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    consumer = _consumer(actor, db)
    assess_overdue_for_association(db, consumer.association_id)
    rows = db.query(Bill, BillingPeriod).join(
        BillingPeriod, BillingPeriod.id == Bill.billing_period_id
    ).filter(
        Bill.association_id == consumer.association_id,
        Bill.consumer_id == consumer.id,
    ).order_by(Bill.issued_at.desc()).all()
    items = []
    for bill, period in rows:
        balance, paid, penalties = _bill_balance(db, bill)
        items.append({
            "bill_id": str(bill.id),
            "period_code": period.period_code,
            "base_amount": str(bill.total_amount),
            "penalty_amount": str(penalties),
            "total_amount": str(Decimal(bill.total_amount) + penalties),
            "amount_paid": str(paid),
            "balance": str(max(balance, Decimal("0.00"))),
            "due_at": bill.due_at,
            "status": "paid" if balance <= 0 else bill.status,
        })
    return {"items": items}


@router.get("/readings")
def consumer_readings(actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    consumer = _consumer(actor, db)
    rows = db.query(MeterReading, BillingPeriod).join(
        BillingPeriod, BillingPeriod.id == MeterReading.billing_period_id
    ).filter(
        MeterReading.association_id == consumer.association_id,
        MeterReading.consumer_id == consumer.id,
    ).order_by(BillingPeriod.starts_on.desc()).all()
    items = []
    for reading, period in rows:
        photo = None
        if consumer.show_meter_photo:
            submission = db.query(ReadingSubmission).filter(
                ReadingSubmission.linked_reading_id == reading.id,
                ReadingSubmission.association_id == consumer.association_id,
                ReadingSubmission.status == "SYNCED",
                ReadingSubmission.photo_image.isnot(None),
            ).order_by(ReadingSubmission.received_at.desc()).first()
            photo = f"/api/v1/consumer-portal/readings/{reading.id}/photo" if submission else None
        items.append({
            "reading_id": str(reading.id),
            "period_code": period.period_code,
            "previous_reading": str(reading.previous_reading),
            "current_reading": str(reading.current_reading),
            "consumption": str(reading.current_reading - reading.previous_reading),
            "captured_at": reading.device_captured_at,
            "photo_reference": photo,
            "comment": reading.comment,
        })
    return {"items": items, "meter_photo_visible": consumer.show_meter_photo}


@router.get("/readings/{reading_id}/photo")
def consumer_reading_photo(
    reading_id: UUID,
    actor: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    consumer = _consumer(actor, db)
    if not consumer.show_meter_photo:
        raise HTTPException(403, "Your association has not enabled meter photo visibility.")
    reading = db.query(MeterReading).filter(
        MeterReading.id == reading_id,
        MeterReading.association_id == consumer.association_id,
        MeterReading.consumer_id == consumer.id,
    ).first()
    if reading is None:
        raise HTTPException(404, "Meter reading not found.")
    submission = db.query(ReadingSubmission).filter(
        ReadingSubmission.linked_reading_id == reading.id,
        ReadingSubmission.association_id == consumer.association_id,
        ReadingSubmission.status == "SYNCED",
        ReadingSubmission.photo_image.isnot(None),
    ).order_by(ReadingSubmission.received_at.desc()).first()
    if submission is None:
        raise HTTPException(404, "No meter photo is available for this reading.")
    return Response(
        content=submission.photo_image,
        media_type=submission.photo_content_type or "application/octet-stream",
        headers={"Cache-Control": "no-store, private", "X-Content-Type-Options": "nosniff"},
    )


@router.get("/payment-accounts")
def consumer_payment_accounts(actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    consumer = _consumer(actor, db)
    settings = db.query(AssociationPaymentSettings).filter(
        AssociationPaymentSettings.association_id == consumer.association_id
    ).first()
    return {
        "gcash_number": settings.gcash_number if settings else None,
        "maya_number": settings.maya_number if settings else None,
    }


@router.post("/payments", status_code=201)
def submit_consumer_online_payment(
    data: ConsumerOnlinePaymentIn,
    actor: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    consumer = _consumer(actor, db)
    if not data.transaction_reference.strip():
        raise HTTPException(422, "Transaction reference is required.")
    bill = db.query(Bill).filter(
        Bill.id == data.bill_id,
        Bill.association_id == consumer.association_id,
        Bill.consumer_id == consumer.id,
    ).first()
    if bill is None:
        raise HTTPException(404, "Bill not found for this consumer.")
    balance, _, _ = _bill_balance(db, bill)
    if balance <= 0:
        raise HTTPException(409, "This bill is already fully paid.")
    if data.amount > balance:
        raise HTTPException(409, f"Payment amount exceeds the bill balance of {balance:.2f}.")
    duplicate = db.query(Payment).filter(
        Payment.association_id == consumer.association_id,
        Payment.method == data.method,
        Payment.transaction_reference == data.transaction_reference.strip(),
    ).first()
    if duplicate:
        raise HTTPException(409, "This transaction reference has already been submitted.")
    proof_image = None
    proof_content_type = data.proof_content_type
    if data.proof_image_base64:
        proof_image = _decode_proof_image(data.proof_image_base64, proof_content_type)
    elif proof_content_type:
        raise HTTPException(422, "A proof image is required when a content type is supplied.")

    payment = Payment(
        association_id=consumer.association_id,
        consumer_id=consumer.id,
        recorded_by_user_id=actor.id,
        amount=data.amount,
        method=data.method,
        status="pending",
        transaction_reference=data.transaction_reference.strip(),
        proof_reference=data.proof_reference.strip() if data.proof_reference else None,
        proof_image=proof_image,
        proof_content_type=proof_content_type if proof_image else None,
        target_bill_id=bill.id,
    )
    db.add(payment)
    db.flush()
    db.add(AuditLog(
        association_id=consumer.association_id,
        actor_user_id=actor.id,
        action="consumer.payment.submit",
        entity_type="payment",
        entity_id=str(payment.id),
        change_summary=f"Consumer submitted {data.method.upper()} payment {data.amount:.2f} for bill {bill.id}; awaiting Treasurer verification.",
    ))
    db.commit()
    return {
        "payment_id": str(payment.id),
        "status": payment.status,
        "amount": str(payment.amount),
        "method": payment.method,
        "transaction_reference": payment.transaction_reference,
        "message": "Payment submitted. Your bill will update after the Treasurer verifies the transfer.",
    }


@router.get("/payments/{payment_id}/proof")
def consumer_payment_proof(
    payment_id: UUID,
    actor: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    consumer = _consumer(actor, db)
    payment = db.query(Payment).filter(
        Payment.id == payment_id,
        Payment.association_id == consumer.association_id,
        Payment.consumer_id == consumer.id,
    ).first()
    if payment is None:
        raise HTTPException(404, "Payment not found.")
    if payment.proof_image is None:
        raise HTTPException(404, "No proof image was uploaded for this payment.")
    return Response(
        content=payment.proof_image,
        media_type=payment.proof_content_type or "application/octet-stream",
        headers={"Cache-Control": "no-store, private", "X-Content-Type-Options": "nosniff"},
    )


@router.get("/payments")
def consumer_payment_history(actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    consumer = _consumer(actor, db)
    rows = db.query(Payment).filter(
        Payment.association_id == consumer.association_id,
        Payment.consumer_id == consumer.id,
    ).order_by(Payment.received_at.desc()).limit(100).all()
    return {"items": [{
        "payment_id": str(payment.id),
        "amount": str(payment.amount),
        "method": payment.method,
        "status": payment.status,
        "transaction_reference": payment.transaction_reference,
        "has_proof_image": payment.proof_image is not None,
        "received_at": payment.received_at,
        "verified_at": payment.verified_at,
        "verification_note": payment.verification_note,
    } for payment in rows]}
