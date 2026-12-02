from pathlib import Path


ROOT = Path(__file__).parents[1]


def test_assignment_target_must_be_active_association_reader():
    source = (ROOT / "app" / "api" / "readings.py").read_text(encoding="utf-8")
    endpoint = source.split('@router.post("/meter-readers/{reader_user_id}/assignments"', 1)[1].split(
        '@router.delete("/meter-readers/{reader_user_id}/assignments/', 1
    )[0]

    assert 'Permission.code == "reading.record"' in endpoint
    assert 'Role.scope == "association"' in endpoint
    assert "Role.association_id == association_id" in endpoint
    assert "User.is_active.is_(True)" in endpoint
