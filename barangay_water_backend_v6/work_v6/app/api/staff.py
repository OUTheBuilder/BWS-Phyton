from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session
from app.api.deps import get_current_user
from app.core.permissions import require_permission
from app.core.security import hash_password, verify_password
from app.db.session import get_db
from app.models.identity import User, Role, UserRole
from app.models.organization import Association
from app.models.operations import AuditLog

router = APIRouter(prefix="/staff", tags=["staff"])

class StaffCreate(BaseModel):
    username: str = Field(min_length=4, max_length=80)
    temporary_password: str = Field(min_length=12, max_length=128)
    first_name: str = Field(min_length=1, max_length=100)
    middle_name: str | None = Field(default=None, max_length=100)
    last_name: str = Field(min_length=1, max_length=100)
    role_id: UUID

class PasswordChange(BaseModel):
    current_password: str
    new_password: str = Field(min_length=12, max_length=128)

@router.post("", status_code=201)
def create_staff(data: StaffCreate, actor: User = Depends(require_permission("staff.create")),
                 db: Session = Depends(get_db)):
    if actor.account_type != "association_admin" or not actor.association_id:
        raise HTTPException(403, "Only an Association Admin can create staff for an association.")
    role = db.query(Role).filter(Role.id == data.role_id, Role.scope == "association",
                                 Role.association_id == actor.association_id).first()
    if not role:
        raise HTTPException(404, "Role does not belong to your association.")
    association = db.query(Association).filter(Association.id == actor.association_id,
                                               Association.is_active.is_(True)).first()
    if not association: raise HTTPException(403, "Your association is inactive.")
    if db.query(User).filter(User.username == data.username).first():
        raise HTTPException(409, "Username already exists.")
    user = User(username=data.username, password_hash=hash_password(data.temporary_password),
        first_name=data.first_name, middle_name=data.middle_name, last_name=data.last_name,
        account_type="staff", barangay_id=association.barangay_id,
        association_id=association.id, must_change_password=True, is_active=True)
    db.add(user); db.flush(); db.add(UserRole(user_id=user.id, role_id=role.id))
    db.add(AuditLog(association_id=association.id, actor_user_id=actor.id,
        action="staff.create", entity_type="user", entity_id=str(user.id),
        change_summary=f"Created {user.username} with role {role.name}"))
    db.commit(); db.refresh(user)
    return {"id": str(user.id), "username": user.username, "role": role.name,
            "must_change_password": True}


@router.get("")
def list_staff(actor: User = Depends(require_permission("staff.create")),
               db: Session = Depends(get_db)):
    if actor.account_type != "association_admin" or not actor.association_id:
        raise HTTPException(403, "Only an Association Admin can view association staff.")
    rows = (db.query(User, Role.name)
            .join(UserRole, UserRole.user_id == User.id)
            .join(Role, Role.id == UserRole.role_id)
            .filter(User.association_id == actor.association_id,
                    User.account_type == "staff")
            .order_by(User.last_name, User.first_name, User.username).all())
    return [{
        "id": str(user.id), "username": user.username,
        "first_name": user.first_name, "middle_name": user.middle_name,
        "last_name": user.last_name, "role": role_name,
        "is_active": user.is_active, "must_change_password": user.must_change_password
    } for user, role_name in rows]

@router.post("/change-password", status_code=204)
def change_password(data: PasswordChange, user: User = Depends(get_current_user),
                    db: Session = Depends(get_db)):
    if not verify_password(data.current_password, user.password_hash):
        raise HTTPException(400, "Current password is incorrect.")
    if data.current_password == data.new_password:
        raise HTTPException(400, "New password must be different.")
    user.password_hash = hash_password(data.new_password)
    user.must_change_password = False
    db.commit()

@router.patch("/{user_id}/deactivate")
def deactivate_staff(user_id: UUID, actor: User = Depends(require_permission("staff.deactivate")),
                     db: Session = Depends(get_db)):
    if actor.account_type != "association_admin" or not actor.association_id:
        raise HTTPException(403, "Only an Association Admin can deactivate association staff.")
    target = db.query(User).filter(User.id == user_id, User.association_id == actor.association_id).first()
    if not target: raise HTTPException(404, "Staff account not found in your association.")
    if target.id == actor.id:
        raise HTTPException(400, "You cannot deactivate your own account.")
    if target.account_type != "staff":
        raise HTTPException(403, "Association Admin accounts cannot be deactivated through staff management.")
    target.is_active = False
    db.add(AuditLog(association_id=actor.association_id, actor_user_id=actor.id,
        action="staff.deactivate", entity_type="user", entity_id=str(target.id),
        change_summary=f"Deactivated {target.username}"))
    db.commit()
    return {"id": str(target.id), "is_active": False}
