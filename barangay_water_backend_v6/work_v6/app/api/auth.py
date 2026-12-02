from fastapi import APIRouter, Depends, HTTPException, status
from fastapi.security import OAuth2PasswordRequestForm
from pydantic import BaseModel
from sqlalchemy import or_
from sqlalchemy.orm import Session
from app.api.deps import get_current_user
from app.core.security import verify_password, create_access_token
from app.db.session import get_db
from app.models.identity import User, UserRole, Role, RolePermission, Permission

router = APIRouter(prefix="/auth", tags=["authentication"])

class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    must_change_password: bool

class UserResponse(BaseModel):
    id: str
    username: str
    first_name: str
    middle_name: str | None
    last_name: str
    account_type: str
    association_id: str | None
    consumer_id: str | None
    must_change_password: bool

class EffectivePermissionsResponse(BaseModel):
    permissions: list[str]

@router.post("/login", response_model=TokenResponse)
def login(form: OAuth2PasswordRequestForm = Depends(), db: Session = Depends(get_db)):
    user = db.query(User).filter(User.username == form.username).first()
    if user is None or not user.is_active or not verify_password(form.password, user.password_hash):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Incorrect username or password.")
    return TokenResponse(access_token=create_access_token(str(user.id)),
                         must_change_password=user.must_change_password)

@router.get("/me", response_model=UserResponse)
def me(user: User = Depends(get_current_user)):
    return UserResponse(id=str(user.id), username=user.username, first_name=user.first_name,
                        middle_name=user.middle_name, last_name=user.last_name,
                        account_type=user.account_type,
                        association_id=str(user.association_id) if user.association_id else None,
                        consumer_id=str(user.consumer_id) if user.consumer_id else None,
                        must_change_password=user.must_change_password)

@router.get("/me/permissions", response_model=EffectivePermissionsResponse)
def my_permissions(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    """Return permission codes from the user's assigned roles in their own tenant scope."""
    scope_filter = or_(
        Role.scope == "platform",
        (Role.scope == "barangay") & (Role.barangay_id == user.barangay_id),
        (Role.scope == "association") & (Role.association_id == user.association_id),
    )
    rows = (
        db.query(Permission.code)
        .join(RolePermission, RolePermission.permission_id == Permission.id)
        .join(Role, Role.id == RolePermission.role_id)
        .join(UserRole, UserRole.role_id == Role.id)
        .filter(UserRole.user_id == user.id, scope_filter)
        .all()
    )
    return EffectivePermissionsResponse(permissions=sorted({row[0] for row in rows}))
