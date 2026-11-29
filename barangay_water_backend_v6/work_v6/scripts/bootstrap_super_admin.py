import os
from app.db.session import SessionLocal
from app.core.security import hash_password
from app.models.identity import User, Role, Permission, RolePermission, UserRole

PERMISSIONS = [
    ("staff.create", "Create staff accounts"),
    ("staff.deactivate", "Deactivate staff accounts"),
    ("platform.organizations.manage", "Manage barangays and platform administrators"),
]

def main():
    username = os.environ.get("BOOTSTRAP_USERNAME")
    password = os.environ.get("BOOTSTRAP_PASSWORD")
    if not username or not password or len(password) < 12:
        raise SystemExit("Set BOOTSTRAP_USERNAME and BOOTSTRAP_PASSWORD (12+ characters).")
    db = SessionLocal()
    try:
        if db.query(User).filter(User.account_type == "system_super_admin").first():
            raise SystemExit("A platform administrator already exists; bootstrap stopped.")
        for code, description in PERMISSIONS:
            if not db.query(Permission).filter(Permission.code == code).first():
                db.add(Permission(code=code, description=description))
        db.flush()
        role = Role(scope="platform", barangay_id=None, association_id=None, name="System Super Admin")
        admin = User(username=username, password_hash=hash_password(password),
            first_name="System", last_name="Administrator",
            account_type="system_super_admin", association_id=None,
            is_active=True, must_change_password=True)
        db.add_all([role, admin])
        db.flush()
        db.add(UserRole(user_id=admin.id, role_id=role.id))
        for code, _ in PERMISSIONS:
            permission = db.query(Permission).filter(Permission.code == code).one()
            db.add(RolePermission(role_id=role.id, permission_id=permission.id))
        db.commit()
        print("Initial System Super Admin created. Change the temporary password at first login.")
    except Exception:
        db.rollback()
        raise
    finally:
        db.close()

if __name__ == "__main__":
    main()
