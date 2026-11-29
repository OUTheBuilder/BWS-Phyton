from uuid import uuid4
import pytest
from fastapi import HTTPException
from app.api.consumers import _association_id, _consumer_in_scope


class FakeUser:
    association_id = None


def test_user_without_association_is_denied():
    with pytest.raises(HTTPException) as exc:
        _association_id(FakeUser())
    assert exc.value.status_code == 403


def test_missing_or_foreign_consumer_is_not_disclosed():
    class EmptyQuery:
        def filter(self, *args, **kwargs):
            return self
        def first(self):
            return None
    class FakeDB:
        def query(self, *args, **kwargs):
            return EmptyQuery()
    with pytest.raises(HTTPException) as exc:
        _consumer_in_scope(FakeDB(), uuid4(), uuid4())
    assert exc.value.status_code == 404
    assert exc.value.detail == "Consumer not found."
