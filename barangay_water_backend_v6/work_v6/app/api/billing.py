from datetime import datetime, timedelta, timezone
from decimal import Decimal
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.core.billing_service import assess_overdue_for_association
from app.core.billing_rules import remaining_bill_balance
from app.core.permissions import require_permission
from app.db.session import get_db
from app.models.identity import User
from app.models.operations import (
    AssociationBillingSettings, AuditLog, Bill, BillPenalty, Consumer,
    PaymentAllocation,
)

router = APIRouter(prefix="/billing", tags=["billing and overdue penalties"])


class BillingSettingsIn(BaseModel):
    grace_period_days: int = Field(ge=0, le=365)
    penalty_type: str = Field(pattern="^(flat|percentage)$")
    penalty_value: Decimal = Field(ge=0, max_digits=12, decimal_places=2)


class ManualPenaltyIn(BaseModel):
    bill_id: UUID
    amount: Decimal = Field(gt=0, max_digits=14, decimal_places=2)
    reason: str = Field(min_length=3, max_length=500)


def _association(actor: User):
    if not actor.association_id:
        raise HTTPException(403, "This account is not assigned to an association.")
    return actor.association_id


def _bill_penalty_total(db: Session, bill_id: UUID, association_id) -> Decimal:
    return db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
        BillPenalty.bill_id == bill_id,
        BillPenalty.association_id == association_id,
    ).scalar() or Decimal("0.00")


def _bill_paid(db: Session, bill_id: UUID, association_id) -> Decimal:
    return db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
        PaymentAllocation.bill_id == bill_id,
        PaymentAllocation.association_id == association_id,
    ).scalar() or Decimal("0.00")


def _bill_balance(db: Session, bill: Bill, association_id) -> Decimal:
    return remaining_bill_balance(
        Decimal(bill.total_amount),
        _bill_penalty_total(db, bill.id, association_id),
        _bill_paid(db, bill.id, association_id),
    )


def _as_utc(value: datetime) -> datetime:
    return value.replace(tzinfo=timezone.utc) if value.tzinfo is None else value.astimezone(timezone.utc)


@router.get("/penalty-settings")
def get_penalty_settings(
    actor: User = Depends(require_permission("billing.view")),
    db: Session = Depends(get_db),
):
    association_id = _association(actor)
    settings = db.query(AssociationBillingSettings).filter(
        AssociationBillingSettings.association_id == association_id
    ).first()
    return {
        "grace_period_days": settings.grace_period_days if settings else 0,
        "penalty_type": settings.penalty_type if settings else "flat",
        "penalty_value": str(settings.penalty_value if settings else Decimal("0.00")),
        "updated_at": settings.updated_at if settings else None,
    }


@router.put("/penalty-settings")
def update_penalty_settings(
    data: BillingSettingsIn,
    actor: User = Depends(require_permission("billing.configure")),
    db: Session = Depends(get_db),
):
    association_id = _association(actor)
    if data.penalty_type == "percentage" and data.penalty_value > 100:
        raise HTTPException(422, "Percentage penalty cannot exceed 100%.")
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
        action="billing.penalty_settings.update",
        entity_type="association_billing_settings", entity_id=str(association_id),
        change_summary=f"Overdue grace period {data.grace_period_days} days; {data.penalty_type} penalty {data.penalty_value}.",
    ))
    db.commit()
    db.refresh(settings)
    return {
        "grace_period_days": settings.grace_period_days,
        "penalty_type": settings.penalty_type,
        "penalty_value": str(settings.penalty_value),
        "updated_at": settings.updated_at,
    }


@router.post("/overdue/assess")
def assess_overdue_bills(
    actor: User = Depends(require_permission("billing.configure")),
    db: Session = Depends(get_db),
):
    association_id = _association(actor)
    assessed = assess_overdue_for_association(db, association_id, actor.id)
    return {"assessed": len(assessed), "items": assessed}



@router.post("/penalties/manual", status_code=201)
def add_manual_penalty(
    data: ManualPenaltyIn,
    actor: User = Depends(require_permission("billing.configure")),
    db: Session = Depends(get_db),
):
    association_id = _association(actor)
    bill = db.query(Bill).filter(
        Bill.id == data.bill_id, Bill.association_id == association_id
    ).first()
    if bill is None:
        raise HTTPException(404, "Bill not found in your association.")
    if bill.status not in {"issued", "partially_paid", "overdue"}:
        raise HTTPException(409, "Manual penalties can be added only to unpaid bills.")
    if _bill_balance(db, bill, association_id) <= 0:
        raise HTTPException(409, "This bill has no outstanding balance.")
    penalty = BillPenalty(
        association_id=association_id, bill_id=bill.id,
        amount=data.amount, penalty_type="manual",
        description=data.reason.strip(), created_by_user_id=actor.id,
    )
    db.add(penalty)
    db.flush()
    if _as_utc(bill.due_at) < datetime.now(timezone.utc):
        bill.status = "overdue"
    db.add(AuditLog(
        association_id=association_id, actor_user_id=actor.id,
        action="billing.penalty.manual.add", entity_type="bill_penalty",
        entity_id=str(penalty.id),
        change_summary=f"Manual penalty {data.amount:.2f} added to bill {bill.id}: {data.reason.strip()}",
    ))
    db.commit()
    return {"penalty_id": str(penalty.id), "bill_id": str(bill.id),
            "amount": str(penalty.amount), "penalty_type": penalty.penalty_type}


@router.get("/penalties")
def list_bill_penalties(
    bill_id: UUID,
    actor: User = Depends(require_permission("billing.view")),
    db: Session = Depends(get_db),
):
    association_id = _association(actor)
    bill = db.query(Bill).filter(
        Bill.id == bill_id, Bill.association_id == association_id
    ).first()
    if bill is None:
        raise HTTPException(404, "Bill not found in your association.")
    rows = db.query(BillPenalty).filter(
        BillPenalty.bill_id == bill.id,
        BillPenalty.association_id == association_id,
    ).order_by(BillPenalty.created_at.asc()).all()
    return {
        "bill_id": str(bill.id),
        "base_amount": str(bill.total_amount),
        "penalty_total": str(_bill_penalty_total(db, bill.id, association_id)),
        "paid_amount": str(_bill_paid(db, bill.id, association_id)),
        "balance": str(_bill_balance(db, bill, association_id)),
        "items": [{
            "penalty_id": str(item.id), "amount": str(item.amount),
            "penalty_type": item.penalty_type, "description": item.description,
            "days_overdue": item.days_overdue, "created_by_user_id": str(item.created_by_user_id) if item.created_by_user_id else None,
            "created_at": item.created_at,
        } for item in rows],
    }
