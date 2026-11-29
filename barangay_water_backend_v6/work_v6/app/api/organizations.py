from uuid import UUID
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session
from app.api.deps import get_current_user
from app.core.security import hash_password
from app.db.session import get_db
from app.models.identity import User, Role, Permission, RolePermission, UserRole
from app.models.organization import Barangay, Association
from app.models.operations import AuditLog

router = APIRouter(prefix="/organizations", tags=["organizations"])

from app.core.permission_catalog import PERMISSION_CATALOG

class BarangayCreate(BaseModel):
    name: str = Field(min_length=2, max_length=160)
    municipality: str = Field(min_length=2, max_length=160)
    province: str = Field(min_length=2, max_length=160)

class AssociationCreate(BaseModel):
    name: str = Field(min_length=2, max_length=180)
    address: str | None = Field(default=None, max_length=500)
    contact_number: str | None = Field(default=None, max_length=40)

class AdminCreate(BaseModel):
    username: str = Field(min_length=4, max_length=80)
    temporary_password: str = Field(min_length=12, max_length=128)
    first_name: str = Field(min_length=1, max_length=100)
    last_name: str = Field(min_length=1, max_length=100)

class RoleCreate(BaseModel):
    name: str = Field(min_length=2, max_length=80)

class PermissionUpdate(BaseModel):
    permission_codes: list[str] = Field(max_length=100)


def _require_type(user: User, *types: str):
    if user.account_type not in types:
        raise HTTPException(403, "Your account type cannot perform this organization-level action.")


def _audit(db: Session, actor: User, action: str, entity_type: str, entity_id: str,
           association_id: UUID | None = None, summary: str | None = None):
    db.add(AuditLog(association_id=association_id, actor_user_id=actor.id,
                    action=action, entity_type=entity_type, entity_id=entity_id,
                    change_summary=summary))


def _unique_username(db: Session, username: str):
    if db.query(User).filter(User.username == username).first():
        raise HTTPException(409, "Username is already in use.")


@router.post("/barangays", status_code=201)
def create_barangay(data: BarangayCreate, actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "system_super_admin")
    item = Barangay(name=data.name, municipality=data.municipality, province=data.province)
    db.add(item); db.flush()
    _audit(db, actor, "organization.barangay.create", "barangay", str(item.id), summary=data.name)
    db.commit()
    return {"id": str(item.id), "name": item.name}


@router.post("/barangays/{barangay_id}/admins", status_code=201)
def create_barangay_admin(barangay_id: UUID, data: AdminCreate,
                          actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "system_super_admin")
    barangay = db.query(Barangay).filter(Barangay.id == barangay_id, Barangay.is_active.is_(True)).first()
    if not barangay: raise HTTPException(404, "Barangay not found or inactive.")
    _unique_username(db, data.username)
    role = db.query(Role).filter(Role.scope == "barangay", Role.barangay_id == barangay.id,
                                 Role.name == "Barangay Admin").first()
    if not role:
        role = Role(scope="barangay", barangay_id=barangay.id, association_id=None, name="Barangay Admin")
        db.add(role); db.flush()
    admin = User(username=data.username, password_hash=hash_password(data.temporary_password),
                 first_name=data.first_name, last_name=data.last_name,
                 account_type="barangay_admin", barangay_id=barangay.id, association_id=None,
                 must_change_password=True, is_active=True)
    db.add(admin); db.flush(); db.add(UserRole(user_id=admin.id, role_id=role.id))
    _audit(db, actor, "organization.barangay_admin.create", "user", str(admin.id),
           summary=f"Barangay {barangay.name}; username {admin.username}")
    db.commit()
    return {"id": str(admin.id), "barangay_id": str(barangay.id), "username": admin.username,
            "must_change_password": True}


@router.post("/barangays/{barangay_id}/associations", status_code=201)
def create_association(barangay_id: UUID, data: AssociationCreate,
                       actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "barangay_admin", "system_super_admin")
    if actor.account_type == "barangay_admin" and actor.barangay_id != barangay_id:
        raise HTTPException(403, "You can manage associations only in your assigned barangay.")
    barangay = db.query(Barangay).filter(Barangay.id == barangay_id, Barangay.is_active.is_(True)).first()
    if not barangay: raise HTTPException(404, "Barangay not found or inactive.")
    association = Association(barangay_id=barangay.id, name=data.name,
                              address=data.address, contact_number=data.contact_number)
    db.add(association); db.flush()
    _audit(db, actor, "organization.association.create", "association", str(association.id),
           association_id=association.id, summary=data.name)
    db.commit()
    return {"id": str(association.id), "barangay_id": str(barangay.id), "name": association.name}


@router.post("/associations/{association_id}/admins", status_code=201)
def create_association_admin(association_id: UUID, data: AdminCreate,
                             actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "barangay_admin")
    association = db.query(Association).filter(Association.id == association_id,
                                               Association.is_active.is_(True)).first()
    if not association: raise HTTPException(404, "Association not found or inactive.")
    if actor.barangay_id != association.barangay_id:
        raise HTTPException(403, "You can appoint Association Admins only in your own barangay.")
    _unique_username(db, data.username)
    role = db.query(Role).filter(Role.scope == "association", Role.association_id == association.id,
                                 Role.name == "Association Admin").first()
    if not role:
        role = Role(scope="association", barangay_id=association.barangay_id,
                    association_id=association.id, name="Association Admin")
        db.add(role); db.flush()
    for code, description in PERMISSION_CATALOG.items():
        permission = db.query(Permission).filter(Permission.code == code).first()
        if not permission:
            permission = Permission(code=code, description=description); db.add(permission); db.flush()
        if not db.query(RolePermission).filter(RolePermission.role_id == role.id,
                                                RolePermission.permission_id == permission.id).first():
            db.add(RolePermission(role_id=role.id, permission_id=permission.id))
    admin = User(username=data.username, password_hash=hash_password(data.temporary_password),
                 first_name=data.first_name, last_name=data.last_name,
                 account_type="association_admin", barangay_id=association.barangay_id,
                 association_id=association.id, must_change_password=True, is_active=True)
    db.add(admin); db.flush(); db.add(UserRole(user_id=admin.id, role_id=role.id))
    _audit(db, actor, "organization.association_admin.create", "user", str(admin.id),
           association_id=association.id, summary=f"Created Association Admin {admin.username}")
    db.commit()
    return {"id": str(admin.id), "association_id": str(association.id),
            "username": admin.username, "must_change_password": True}


@router.post("/associations/{association_id}/roles", status_code=201)
def create_association_role(association_id: UUID, data: RoleCreate,
                           actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "association_admin")
    if actor.association_id != association_id:
        raise HTTPException(403, "You can create roles only inside your own association.")
    association = db.query(Association).filter(Association.id == association_id, Association.is_active.is_(True)).first()
    if not association: raise HTTPException(404, "Association not found or inactive.")
    if db.query(Role).filter(Role.association_id == association_id, Role.name == data.name).first():
        raise HTTPException(409, "A role with this name already exists in the association.")
    role = Role(scope="association", barangay_id=association.barangay_id,
                association_id=association_id, name=data.name)
    db.add(role); db.flush()
    _audit(db, actor, "permissions.role.create", "role", str(role.id), association_id, data.name)
    db.commit()
    return {"id": str(role.id), "name": role.name, "association_id": str(association_id)}



@router.get("/associations/{association_id}/roles")
def list_association_roles(association_id: UUID, actor: User = Depends(get_current_user),
                           db: Session = Depends(get_db)):
    _require_type(actor, "association_admin")
    if actor.association_id != association_id:
        raise HTTPException(403, "You can view roles only inside your own association.")
    roles = (db.query(Role)
             .filter(Role.scope == "association", Role.association_id == association_id)
             .order_by(Role.name).all())
    return [{"id": str(role.id), "name": role.name} for role in roles]


@router.get("/roles/{role_id}/permissions")
def get_role_permissions(role_id: UUID, actor: User = Depends(get_current_user),
                         db: Session = Depends(get_db)):
    _require_type(actor, "association_admin")
    role = db.query(Role).filter(Role.id == role_id, Role.scope == "association",
                                 Role.association_id == actor.association_id).first()
    if not role:
        raise HTTPException(404, "Role not found in your association.")
    codes = (db.query(Permission.code)
             .join(RolePermission, RolePermission.permission_id == Permission.id)
             .filter(RolePermission.role_id == role.id)
             .order_by(Permission.code).all())
    return {"role_id": str(role.id), "permission_codes": [row[0] for row in codes]}


@router.put("/roles/{role_id}/permissions")
def replace_role_permissions(role_id: UUID, data: PermissionUpdate,
                             actor: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _require_type(actor, "association_admin")
    role = db.query(Role).filter(Role.id == role_id, Role.scope == "association",
                                 Role.association_id == actor.association_id).first()
    if not role: raise HTTPException(404, "Role not found in your association.")
    if role.name == "Association Admin":
        raise HTTPException(403, "The Association Admin role is protected and cannot be edited here.")
    unknown = sorted(set(data.permission_codes) - set(PERMISSION_CATALOG))
    if unknown: raise HTTPException(400, f"Unknown or non-grantable permissions: {', '.join(unknown)}")
    for code, description in PERMISSION_CATALOG.items():
        permission = db.query(Permission).filter(Permission.code == code).first()
        if not permission:
            permission = Permission(code=code, description=description); db.add(permission); db.flush()
    selected = set(data.permission_codes)
    db.query(RolePermission).filter(RolePermission.role_id == role.id).delete(synchronize_session=False)
    permissions = db.query(Permission).filter(Permission.code.in_(selected)).all()
    for permission in permissions:
        db.add(RolePermission(role_id=role.id, permission_id=permission.id))
    _audit(db, actor, "permissions.role.replace", "role", str(role.id),
           role.association_id, "Granted: " + ", ".join(sorted(selected)))
    db.commit()
    return {"role_id": str(role.id), "permission_codes": sorted(selected)}


@router.get("/permissions/catalog")
def permission_catalog(actor: User = Depends(get_current_user)):
    _require_type(actor, "association_admin")
    return [{"code": code, "description": description} for code, description in PERMISSION_CATALOG.items()]
