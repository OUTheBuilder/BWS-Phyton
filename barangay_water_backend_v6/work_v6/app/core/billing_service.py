from datetime import datetime, timedelta, timezone
from decimal import Decimal
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.core.billing_rules import calculate_overdue_penalty
from app.models.operations import (
    AssociationBillingSettings, AuditLog, Bill, BillPenalty, Consumer,
    PaymentAllocation,
)


def _utc(value: datetime) -> datetime:
    return value.replace(tzinfo=timezone.utc) if value.tzinfo is None else value.astimezone(timezone.utc)


def assess_overdue_for_association(db: Session, association_id, actor_user_id=None):
    settings = db.query(AssociationBillingSettings).filter(
        AssociationBillingSettings.association_id == association_id
    ).first()
    if settings is None or Decimal(settings.penalty_value) <= 0:
        return []
    now = datetime.now(timezone.utc)
    rows = db.query(Bill, Consumer).join(
        Consumer, Consumer.id == Bill.consumer_id
    ).filter(
        Bill.association_id == association_id,
        Bill.status.in_(["issued", "partially_paid", "overdue"]),
    ).order_by(Bill.due_at.asc()).all()
    assessed = []
    for bill, consumer in rows:
        due_at = _utc(bill.due_at)
        if now <= due_at + timedelta(days=settings.grace_period_days):
            continue
        existing = db.query(BillPenalty.id).filter(
            BillPenalty.bill_id == bill.id,
            BillPenalty.association_id == association_id,
            BillPenalty.penalty_type == "automatic",
        ).first()
        if existing:
            continue
        paid = db.query(func.coalesce(func.sum(PaymentAllocation.amount_applied), 0)).filter(
            PaymentAllocation.bill_id == bill.id,
            PaymentAllocation.association_id == association_id,
        ).scalar() or Decimal("0.00")
        penalties = db.query(func.coalesce(func.sum(BillPenalty.amount), 0)).filter(
            BillPenalty.bill_id == bill.id,
            BillPenalty.association_id == association_id,
        ).scalar() or Decimal("0.00")
        balance = Decimal(bill.total_amount) + Decimal(penalties) - Decimal(paid)
        amount = calculate_overdue_penalty(balance, settings.penalty_type, Decimal(settings.penalty_value))
        if amount <= 0:
            continue
        days_overdue = max((now.date() - due_at.date()).days - settings.grace_period_days, 0)
        penalty = BillPenalty(
            association_id=association_id, bill_id=bill.id, amount=amount,
            penalty_type="automatic",
            description=f"Automatic overdue penalty ({settings.penalty_type}: {settings.penalty_value})",
            days_overdue=days_overdue,
        )
        db.add(penalty)
        bill.status = "overdue"
        db.flush()
        db.add(AuditLog(
            association_id=association_id, actor_user_id=actor_user_id,
            action="billing.overdue.penalty.assess", entity_type="bill_penalty",
            entity_id=str(penalty.id),
            change_summary=f"Automatic penalty {amount:.2f} assessed for consumer {consumer.account_number}; {days_overdue} days beyond grace period.",
        ))
        assessed.append({
            "bill_id": str(bill.id), "penalty_id": str(penalty.id),
            "consumer_id": str(consumer.id), "account_number": consumer.account_number,
            "amount": str(amount), "days_overdue": days_overdue,
        })
    if assessed:
        db.commit()
    return assessed
