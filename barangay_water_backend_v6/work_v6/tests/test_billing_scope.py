import pytest
from fastapi import HTTPException
from uuid import uuid4

from app.api.billing import _association


class FakeActor:
    association_id = None


def test_billing_scope_requires_association():
    with pytest.raises(HTTPException) as exc:
        _association(FakeActor())

    assert exc.value.status_code == 403
    assert exc.value.detail == "This account is not assigned to an association."


def test_billing_scope_returns_actor_association():
    association_id = uuid4()
    actor = FakeActor()
    actor.association_id = association_id

    assert _association(actor) == association_id
