from uuid import uuid4

import pytest
from fastapi import HTTPException
from sqlalchemy.dialects import postgresql

from app.core.permissions import require_permission
from app.models.identity import Permission, Role, RolePermission, UserRole


class FakeUser:
    def __init__(self, association_id=None, barangay_id=None):
        self.id = uuid4()
        self.association_id = association_id
        self.barangay_id = barangay_id


class FakeQuery:
    def __init__(self, result):
        self.result = result
        self.joins = []
        self.filters = []

    def join(self, *args, **kwargs):
        self.joins.append((args, kwargs))
        return self

    def filter(self, *conditions):
        self.filters.extend(conditions)
        return self

    def first(self):
        return self.result


class FakeDB:
    def __init__(self, result):
        self.query_obj = FakeQuery(result)

    def query(self, *args, **kwargs):
        return self.query_obj


def _sql(expression):
    return str(expression.compile(dialect=postgresql.dialect(),
                                  compile_kwargs={"literal_binds": True}))


def test_permission_query_requires_user_assignment_and_matching_permission():
    user = FakeUser(association_id=uuid4(), barangay_id=uuid4())
    db = FakeDB((uuid4(),))

    assert require_permission("payment.verify")(user=user, db=db) is user

    query = db.query_obj
    assert len(query.joins) == 3
    sql = " ".join(_sql(condition) for condition in query.filters)
    assert "user_role_assignments.user_id" in sql
    assert str(user.id) in sql
    assert "permissions.code" in sql
    assert "payment.verify" in sql


def test_permission_query_limits_roles_to_users_tenant_scope():
    user = FakeUser(association_id=uuid4(), barangay_id=uuid4())
    db = FakeDB((uuid4(),))

    require_permission("reading.record")(user=user, db=db)

    sql = " ".join(_sql(condition) for condition in db.query_obj.filters)
    assert "roles.scope" in sql
    assert "roles.barangay_id" in sql
    assert "roles.association_id" in sql
    assert str(user.barangay_id) in sql
    assert str(user.association_id) in sql
    assert "platform" in sql
    assert "barangay" in sql
    assert "association" in sql


def test_permission_denied_when_no_matching_role_permission():
    user = FakeUser(association_id=uuid4(), barangay_id=uuid4())
    db = FakeDB(None)

    with pytest.raises(HTTPException) as exc:
        require_permission("payment.verify")(user=user, db=db)

    assert exc.value.status_code == 403
    assert exc.value.detail == "Permission denied."
