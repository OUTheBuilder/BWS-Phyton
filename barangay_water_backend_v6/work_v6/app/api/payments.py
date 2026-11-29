import re
from datetime import datetime, timezone
from decimal import Decimal
from typing import Literal
from uuid import UUID, uuid4
from fastapi import APIRouter, Depends, HTTPException, Response
from pydantic import BaseModel, Field
from sqlalchemy import func
from sqlalchemy.orm import Session
from app.core.permissions import require_permission
from app.core.billing_service import assess_overdue_for_association
from app.api.deps import get_current_user
from app.db.session import get_db
from app.models.identity import User, Role, RolePermission, Permission, UserRole
from app.models.organization import Association
from app.models.operations import AssociationPaymentSettings, AssociationBillingSettings, AuditLog, Payment, PaymentAllocation, Bill, BillPenalty, Consumer, BillingPeriod

router = APIRouter(prefix="/payments", tags=["payments"])


class PaymentAccountSettingsIn(BaseModel):
    gcash_number: str | None = Field(default=None, max_length=40)
    maya_number: str | None = Field(default=None, max_length=40)


def _validate_number(value: str | None, channel: str) -> str | None:
    if value is None:
        return None
    normalized = value.strip()
    if not normalized:
        return None
    if not re.fullmatch(r"\+?[0-9][0-9 -]{5,22}[0-9]", normalized):
        raise HTTPException(422, f"Enter a valid {channel} account/mobile number.")
    digits = re.sub(r"\D", "", normalized)
    if not 7 <= len(digits) <= 20:
        raise HTTPException(422, f"Enter a valid {channel} account/mobile number.")
    return normalized



def _has_association_permission(db: Session, actor: User, code: str) -> bool:
    return db.query(Permission.id).join(
        RolePermission, RolePermission.permission_id == Permission.id
    ).join(
        Role, Role.id == RolePermission.role_id
    ).join(
        UserRole, UserRole.role_id == Role.id
    ).filter(
        UserRole.user_id == actor.id, Permission.code == code
    ).filter(
        (Role.scope == "platform") |
        ((Role.scope == "barangay") & (Role.barangay_id == actor.barangay_id)) |
        ((Role.scope == "association") & (Role.association_id == actor.association_id))
    ).first() is not None

def _association_id(actor: User):
    if not actor.association_id:
        raise HTTPException(403, "This account is not assigned to an association.")
    return actor.association_id


@router.get("/account-settings")
def get_payment_account_settings(
    actor: User = Depends(require_permission("payment.settings.manage")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    association = db.query(Association).filter(
        Association.id == association_id, Association.is_active.is_(True)
    ).first()
    if not association:
        raise HTTPException(403, "Your association is inactive.")
    settings = db.query(AssociationPaymentSettings).filter(
        AssociationPaymentSettings.association_id == association_id
    ).first()
    return {
        "association_id": str(association_id),
        "association_name": association.name,
        "gcash_number": settings.gcash_number if settings else None,
        "maya_number": settings.maya_number if settings else None,
        "updated_at": settings.updated_at if settings else None,
    }


@router.put("/account-settings")
def update_payment_account_settings(
    data: PaymentAccountSettingsIn,
    actor: User = Depends(require_permission("payment.settings.manage")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    association = db.query(Association).filter(
        Association.id == association_id, Association.is_active.is_(True)
    ).first()
    if not association:
        raise HTTPException(403, "Your association is inactive.")
    settings = db.query(AssociationPaymentSettings).filter(
        AssociationPaymentSettings.association_id == association_id
    ).first()
    if settings is None:
        settings = AssociationPaymentSettings(association_id=association_id)
        db.add(settings)
    fields = data.model_fields_set
    if "gcash_number" in fields:
        settings.gcash_number = _validate_number(data.gcash_number, "GCash")
    if "maya_number" in fields:
        settings.maya_number = _validate_number(data.maya_number, "Maya")
    settings.updated_by_user_id = actor.id
    db.add(AuditLog(
        association_id=association_id,
        actor_user_id=actor.id,
        action="payment.account_settings.update",
        entity_type="association_payment_settings",
        entity_id=str(association_id),
        change_summary=(
            f"GCash ending {settings.gcash_number[-4:] if settings.gcash_number else 'not configured'}; "
            f"Maya ending {settings.maya_number[-4:] if settings.maya_number else 'not configured'}"
        ),
    ))
    db.commit()
    db.refresh(settings)
    return {
        "association_id": str(association_id),
        "association_name": association.name,
        "gcash_number": settings.gcash_number,
        "maya_number": settings.maya_number,
        "updated_at": settings.updated_at,
    }


class CashPaymentIn(BaseModel):
    consumer_id: UUID
    bill_id: UUID
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    client_transaction_id: UUID | None = None


class OnlinePaymentEntryIn(BaseModel):
    consumer_id: UUID
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    method: Literal["gcash", "maya"]
    transaction_reference: str = Field(min_length=3, max_length=160)
    proof_reference: str | None = Field(default=None, max_length=500)


class PaymentVerificationIn(BaseModel):
    approved: bool
    bill_id: UUID | None = None
    note: str | None = Field(default=None, max_length=1000)


def _consumer_for_association(db: Session, consumer_id: UUID, association_id):
    consumer = db.query(Consumer).filter(
        Consumer.id == consumer_id, Consumer.association_id == association_id
    ).first()
    if consumer is None:
        raise HTTPException(404, "Consumer not found in your association.")
    return consumer


def _allocate_payment(db: Session, payment: Payment, bill_id: UUID, association_id):
    bill = db.query(Bill).filter(
        Bill.id == bill_id,
        Bill.association_id == association_id,
        Bill.consumer_id == payment.consumer_id,
    ).first()
    if bill is None:
        raise HTTPException(404, "Bill not found for this consumer in your association.")
    already_paid = db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
        PaymentAllocation.bill_id == bill.id,
        PaymentAllocation.association_id == association_id,
    ).scalar() or Decimal("0.00")
    penalties = db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
        BillPenalty.bill_id == bill.id,
        BillPenalty.association_id == association_id,
    ).scalar() or Decimal("0.00")
    balance = Decimal(bill.total_amount) + Decimal(penalties) - Decimal(already_paid)
    if balance <= 0:
        raise HTTPException(409, "This bill is already fully paid.")
    if payment.amount > balance:
        raise HTTPException(409, f"Payment exceeds the remaining bill balance of {balance:.2f}.")
    db.add(PaymentAllocation(
        association_id=association_id, payment_id=payment.id,
        bill_id=bill.id, amount_applied=payment.amount,
    ))
    remaining = balance - payment.amount
    bill.status = "paid" if remaining == 0 else ("overdue" if bill.status == "overdue" else "partially_paid")



class BillingSettingsIn(BaseModel):
    grace_period_days: int = Field(ge=0, le=365)
    penalty_type: Literal["flat", "percentage"]
    penalty_value: Decimal = Field(ge=0, max_digits=12, decimal_places=2)


class ManualPenaltyIn(BaseModel):
    bill_id: UUID
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    description: str = Field(min_length=3, max_length=500)


@router.get("/billing-settings")
def get_billing_settings(
    actor: User = Depends(require_permission("billing.view")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    settings = db.query(AssociationBillingSettings).filter(
        AssociationBillingSettings.association_id == association_id
    ).first()
    return {
        "grace_period_days": settings.grace_period_days if settings else 0,
        "penalty_type": settings.penalty_type if settings else "flat",
        "penalty_value": str(settings.penalty_value) if settings else "0.00",
        "updated_at": settings.updated_at if settings else None,
    }


@router.put("/billing-settings")
def update_billing_settings(
    data: BillingSettingsIn,
    actor: User = Depends(require_permission("billing.configure")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    settings = db.query(AssociationBillingSettings).filter(
        AssociationBillingSettings.association_id == association_id
    ).first()
    if settings is None:
        settings = AssociationBillingSettings(association_id=association_id)
        db.add(settings)
    settings.grace_period_days = data.grace_period_days
    settings.penalty_type = data.penalty_type
    settings.penalty_value = data.penalty_value
    settings.updated_by_user_id = actor.id
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action="billing.settings.update", entity_type="association_billing_settings",
        entity_id=str(association_id),
        change_summary=f"Grace period {data.grace_period_days} days; penalty {data.penalty_type} {data.penalty_value}.",
    ))
    db.commit()
    db.refresh(settings)
    return {
        "grace_period_days": settings.grace_period_days,
        "penalty_type": settings.penalty_type,
        "penalty_value": str(settings.penalty_value),
        "updated_at": settings.updated_at,
    }


@router.post("/manual-penalties", status_code=201)
def add_manual_penalty(
    data: ManualPenaltyIn,
    actor: User = Depends(require_permission("billing.configure")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    bill = db.query(Bill).filter(
        Bill.id == data.bill_id, Bill.association_id == association_id,
        Bill.status.in_(["issued", "partially_paid", "overdue"]),
    ).first()
    if bill is None:
        raise HTTPException(404, "Unpaid bill not found in your association.")
    paid = db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
        PaymentAllocation.bill_id == bill.id,
        PaymentAllocation.association_id == association_id,
    ).scalar() or Decimal("0.00")
    penalties = db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
        BillPenalty.bill_id == bill.id,
        BillPenalty.association_id == association_id,
    ).scalar() or Decimal("0.00")
    if Decimal(bill.total_amount) + Decimal(penalties) - Decimal(paid) <= 0:
        raise HTTPException(409, "This bill has no outstanding balance.")
    penalty = BillPenalty(
        association_id=association_id, bill_id=bill.id, amount=data.amount,
        penalty_type="manual", description=data.description.strip(),
        created_by_user_id=actor.id,
    )
    db.add(penalty)
    db.flush()
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action="billing.penalty.manual_add", entity_type="bill_penalty",
        entity_id=str(penalty.id),
        change_summary=f"Manual penalty {data.amount:.2f} added to bill {bill.id}: {data.description.strip()}",
    ))
    db.commit()
    return {
        "penalty_id": str(penalty.id), "bill_id": str(bill.id),
        "amount": str(penalty.amount), "penalty_type": penalty.penalty_type,
        "description": penalty.description, "created_by_user_id": str(actor.id),
    }


@router.get("/outstanding-bills")
def list_outstanding_bills(
    actor: User = Depends(require_permission("payment.record")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    assess_overdue_for_association(db, association_id, actor.id)
    rows = db.query(Bill, Consumer).join(
        Consumer, Consumer.id == Bill.consumer_id
    ).filter(
        Bill.association_id == association_id,
        Bill.status.in_(["issued", "partially_paid", "overdue"]),
    ).order_by(Bill.due_at.asc(), Consumer.account_number.asc()).all()
    items = []
    for bill, consumer in rows:
        paid = db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
            PaymentAllocation.bill_id == bill.id,
            PaymentAllocation.association_id == association_id,
        ).scalar() or Decimal("0.00")
        penalties = db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
            BillPenalty.bill_id == bill.id,
            BillPenalty.association_id == association_id,
        ).scalar() or Decimal("0.00")
        balance = Decimal(bill.total_amount) + Decimal(penalties) - Decimal(paid)
        if balance > 0:
            items.append({
                "bill_id": str(bill.id), "consumer_id": str(consumer.id),
                "account_number": consumer.account_number,
                "consumer_name": f"{consumer.first_name} {consumer.last_name}",
                "billing_period_id": str(bill.billing_period_id),
                "total_amount": str(bill.total_amount),
                "amount_paid": str(paid), "balance": str(balance),
                "due_at": bill.due_at, "status": bill.status,
            })
    return {"items": items}


@router.post("/cash", status_code=201)
def record_cash_payment(
    data: CashPaymentIn,
    actor: User = Depends(require_permission("payment.record")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    _consumer_for_association(db, data.consumer_id, association_id)
    if data.client_transaction_id:
        existing = db.query(Payment).filter(
            Payment.client_transaction_id == data.client_transaction_id,
            Payment.association_id == association_id,
        ).first()
        if existing:
            if existing.consumer_id != data.consumer_id or existing.amount != data.amount or existing.method != "cash":
                raise HTTPException(409, "This payment transaction ID was already used for a different payment.")
            allocation = db.query(PaymentAllocation).filter(
                PaymentAllocation.payment_id == existing.id,
                PaymentAllocation.association_id == association_id,
            ).first()
            if allocation is None or allocation.bill_id != data.bill_id:
                raise HTTPException(409, "This payment transaction ID was already allocated to a different bill.")
            return {"payment_id": str(existing.id), "status": existing.status,
                    "method": existing.method, "amount": str(existing.amount),
                    "recorded_by_user_id": str(existing.recorded_by_user_id)}
    payment = Payment(
        client_transaction_id=data.client_transaction_id or uuid4(),
        association_id=association_id, consumer_id=data.consumer_id,
        recorded_by_user_id=actor.id, amount=data.amount,
        method="cash", status="confirmed", device_captured_at=datetime.now(timezone.utc),
    )
    db.add(payment)
    db.flush()
    _allocate_payment(db, payment, data.bill_id, association_id)
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action="payment.cash.record", entity_type="payment", entity_id=str(payment.id),
        change_summary=f"Cash payment {payment.amount:.2f} recorded for consumer {data.consumer_id}.",
    ))
    db.commit()
    return {"payment_id": str(payment.id), "status": payment.status,
            "method": payment.method, "amount": str(payment.amount),
            "recorded_by_user_id": str(actor.id)}


@router.post("/online-submissions", status_code=201)
def record_online_payment_for_verification(
    data: OnlinePaymentEntryIn,
    actor: User = Depends(require_permission("payment.verify")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    _consumer_for_association(db, data.consumer_id, association_id)
    if not data.transaction_reference.strip():
        raise HTTPException(422, "Transaction reference is required.")
    duplicate = db.query(Payment).filter(
        Payment.association_id == association_id,
        Payment.method == data.method,
        Payment.transaction_reference == data.transaction_reference.strip(),
        Payment.status.in_(["pending", "confirmed"]),
    ).first()
    if duplicate:
        raise HTTPException(409, "This transaction reference has already been submitted for this payment channel.")
    payment = Payment(
        association_id=association_id, consumer_id=data.consumer_id,
        recorded_by_user_id=actor.id, amount=data.amount,
        method=data.method, status="pending",
        transaction_reference=data.transaction_reference.strip(),
        proof_reference=data.proof_reference.strip() if data.proof_reference else None,
    )
    db.add(payment)
    db.flush()
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action="payment.online.submit_for_verification", entity_type="payment",
        entity_id=str(payment.id),
        change_summary=f"{data.method.upper()} payment {payment.amount:.2f} submitted for verification; reference {payment.transaction_reference}.",
    ))
    db.commit()
    return {"payment_id": str(payment.id), "status": payment.status,
            "method": payment.method, "amount": str(payment.amount),
            "transaction_reference": payment.transaction_reference}


@router.get("/pending-online")
def list_pending_online_payments(
    actor: User = Depends(require_permission("payment.verify")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    rows = db.query(Payment, Consumer).join(
        Consumer, Consumer.id == Payment.consumer_id
    ).filter(
        Payment.association_id == association_id,
        Payment.status == "pending",
        Payment.method.in_(["gcash", "maya"]),
    ).order_by(Payment.received_at.asc()).all()
    return [{
        "payment_id": str(payment.id), "consumer_id": str(consumer.id),
        "account_number": consumer.account_number,
        "consumer_name": f"{consumer.first_name} {consumer.last_name}",
        "amount": str(payment.amount), "method": payment.method,
        "transaction_reference": payment.transaction_reference,
        "proof_reference": payment.proof_reference,
        "has_proof_image": payment.proof_image is not None,
        "target_bill_id": str(payment.target_bill_id) if payment.target_bill_id else None,
        "received_at": payment.received_at,
        "recorded_by_user_id": str(payment.recorded_by_user_id),
    } for payment, consumer in rows]


@router.post("/{payment_id}/verify")
def verify_online_payment(
    payment_id: UUID,
    data: PaymentVerificationIn,
    actor: User = Depends(require_permission("payment.verify")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    payment = db.query(Payment).filter(
        Payment.id == payment_id, Payment.association_id == association_id,
        Payment.status == "pending", Payment.method.in_(["gcash", "maya"]),
    ).first()
    if payment is None:
        raise HTTPException(404, "Pending online payment not found.")
    if data.approved:
        bill_id = data.bill_id or payment.target_bill_id
        if bill_id is None:
            raise HTTPException(422, "Select the bill to receive this verified payment.")
        _allocate_payment(db, payment, bill_id, association_id)
        payment.status = "confirmed"
        action = "payment.online.verify"
    else:
        payment.status = "rejected"
        action = "payment.online.reject"
    payment.verified_by_user_id = actor.id
    payment.verified_at = datetime.now(timezone.utc)
    payment.verification_note = data.note
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action=action, entity_type="payment", entity_id=str(payment.id),
        change_summary=f"{payment.method.upper()} payment {payment.amount:.2f} {payment.status}; reviewer {actor.username}; note: {data.note or 'none'}.",
    ))
    db.commit()
    return {"payment_id": str(payment.id), "status": payment.status,
            "verified_by_user_id": str(actor.id), "verified_at": payment.verified_at}


@router.get("/{payment_id}/proof")
def get_online_payment_proof(
    payment_id: UUID,
    actor: User = Depends(require_permission("payment.verify")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    payment = db.query(Payment).filter(
        Payment.id == payment_id,
        Payment.association_id == association_id,
        Payment.method.in_(["gcash", "maya"]),
    ).first()
    if payment is None:
        raise HTTPException(404, "Online payment not found.")
    if payment.proof_image is None:
        raise HTTPException(404, "No screenshot was attached to this payment.")
    return Response(
        content=payment.proof_image,
        media_type=payment.proof_content_type or "application/octet-stream",
        headers={"Cache-Control": "no-store, private", "X-Content-Type-Options": "nosniff"},
    )


@router.get("/{payment_id}/receipt")
def get_payment_receipt(
    payment_id: UUID,
    actor: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    payment = db.query(Payment).filter(
        Payment.id == payment_id, Payment.association_id == association_id
    ).first()
    if payment is None:
        raise HTTPException(404, "Payment receipt not found.")
    can_view_all = _has_association_permission(db, actor, "payment.view")
    can_view_own = payment.recorded_by_user_id == actor.id and _has_association_permission(db, actor, "payment.record")
    if not can_view_all and not can_view_own:
        raise HTTPException(403, "You can view only payment receipts you recorded.")
    consumer = _consumer_for_association(db, payment.consumer_id, association_id)
    association = db.query(Association).filter(Association.id == association_id).first()
    recorder = db.query(User).filter(User.id == payment.recorded_by_user_id).first()
    verifier = db.query(User).filter(User.id == payment.verified_by_user_id).first() if payment.verified_by_user_id else None
    allocations = db.query(PaymentAllocation, Bill, BillingPeriod).join(
        Bill, Bill.id == PaymentAllocation.bill_id
    ).join(BillingPeriod, BillingPeriod.id == Bill.billing_period_id).filter(
        PaymentAllocation.payment_id == payment.id,
        PaymentAllocation.association_id == association_id,
    ).all()
    received_at = payment.received_at
    receipt_date = received_at.strftime("%Y%m%d") if received_at else "UNDATED"
    receipt_number = f"BWS-{receipt_date}-{str(payment.id).replace('-', '')[:8].upper()}"
    return {
        "receipt_number": receipt_number,
        "association_name": association.name if association else "Water Association",
        "consumer_name": f"{consumer.first_name} {consumer.last_name}",
        "account_number": consumer.account_number,
        "amount": str(payment.amount),
        "method": payment.method,
        "status": payment.status,
        "transaction_reference": payment.transaction_reference,
        "received_at": received_at,
        "recorded_by": recorder.username if recorder else str(payment.recorded_by_user_id),
        "verified_by": verifier.username if verifier else None,
        "verified_at": payment.verified_at,
        "allocations": [{
            "period_code": period.period_code,
            "amount_applied": str(allocation.amount_applied),
        } for allocation, bill, period in allocations],
        "note": payment.verification_note,
    }


@router.get("")
def list_payments(
    actor: User = Depends(require_permission("payment.view")),
    db: Session = Depends(get_db),
):
    association_id = _association_id(actor)
    rows = db.query(Payment, Consumer).join(
        Consumer, Consumer.id == Payment.consumer_id
    ).filter(Payment.association_id == association_id).order_by(
        Payment.received_at.desc()
    ).limit(200).all()
    return [{
        "payment_id": str(payment.id), "consumer_id": str(consumer.id),
        "account_number": consumer.account_number,
        "consumer_name": f"{consumer.first_name} {consumer.last_name}",
        "amount": str(payment.amount), "method": payment.method,
        "status": payment.status, "transaction_reference": payment.transaction_reference,
        "recorded_by_user_id": str(payment.recorded_by_user_id),
        "verified_by_user_id": str(payment.verified_by_user_id) if payment.verified_by_user_id else None,
        "received_at": payment.received_at, "verified_at": payment.verified_at,
    } for payment, consumer in rows]
