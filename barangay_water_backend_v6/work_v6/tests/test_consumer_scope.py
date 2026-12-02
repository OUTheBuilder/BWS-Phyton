from uuid import uuid4
import pytest
from fastapi import HTTPException
from app.api.consumers import _association_id, _consumer_in_scope, _current_meter_in_scope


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

def test_consumer_lookup_filters_both_consumer_and_association():
    consumer_id = uuid4()
    association_id = uuid4()

    class CapturingQuery:
        def __init__(self):
            self.criteria = []

        def filter(self, *criteria):
            self.criteria.extend(criteria)
            return self

        def first(self):
            return None

    class FakeDB:
        def __init__(self):
            self.query_result = CapturingQuery()

        def query(self, *args, **kwargs):
            return self.query_result

    db = FakeDB()
    with pytest.raises(HTTPException):
        _consumer_in_scope(db, consumer_id, association_id)

    # Both identifiers must be part of the SQL predicate. This prevents a
    # consumer ID from being used to cross an association boundary.
    assert len(db.query_result.criteria) == 2
    predicates = {
        criterion.left.name: criterion.right.value
        for criterion in db.query_result.criteria
    }
    assert predicates == {
        "id": consumer_id,
        "association_id": association_id,
    }

def test_current_meter_lookup_filters_by_consumer_and_association():
    consumer_id = uuid4()
    association_id = uuid4()

    class CapturingQuery:
        def __init__(self):
            self.criteria = []

        def filter(self, *criteria):
            self.criteria.extend(criteria)
            return self

        def first(self):
            return None

    class FakeDB:
        def __init__(self):
            self.query_result = CapturingQuery()

        def query(self, *args, **kwargs):
            return self.query_result

    db = FakeDB()
    assert _current_meter_in_scope(db, consumer_id, association_id) is None

    predicates = {
        criterion.left.name: criterion.right.value
        for criterion in db.query_result.criteria[:2]
    }
    assert predicates == {
        "association_id": association_id,
        "consumer_id": consumer_id,
    }
    assert len(db.query_result.criteria) == 3

