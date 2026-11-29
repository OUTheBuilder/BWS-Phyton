import re
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session
from app.core.permissions import require_permission
from app.db.session import get_db
from app.models.identity import User
from app.models.organization import Association
from app.models.operations import AssociationPaymentSettings, AuditLog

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
