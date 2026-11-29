from fastapi import Depends, HTTPException
from sqlalchemy.orm import Session
from app.api.deps import get_current_user
from app.db.session import get_db
from app.models.identity import User, UserRole, Role, RolePermission, Permission


def require_permission(code: str):
    def check(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
        allowed = (db.query(Permission.id)
            .join(RolePermission, RolePermission.permission_id == Permission.id)
            .join(Role, Role.id == RolePermission.role_id)
            .join(UserRole, UserRole.role_id == Role.id)
            .filter(UserRole.user_id == user.id, Permission.code == code)
            .filter(
                (Role.scope == "platform") |
                ((Role.scope == "barangay") & (Role.barangay_id == user.barangay_id)) |
                ((Role.scope == "association") & (Role.association_id == user.association_id))
            ).first())
        if not allowed:
            raise HTTPException(status_code=403, detail="Permission denied.")
        return user
    return check
