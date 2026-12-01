from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"


def test_announcement_acknowledgement_is_recipient_scoped_and_auditable():
    sql = (MIGRATIONS / "202612010035_phase35_announcement_acknowledgements.sql").read_text(encoding="utf-8")
    assert "announcement_recipient_status" in sql
    assert "recipient_user_id=auth.uid()" in sql
    assert "acknowledge_association_announcement" in sql
    assert "announcement_id=p_announcement_id and recipient_user_id=v_actor" in sql
    assert "acknowledged_at=coalesce(acknowledged_at,now())" in sql
    assert "announcement_recipient_status_seed" in sql
    assert "c.status='active'" in sql and "p.is_active" in sql


def test_announcement_reminder_queue_excludes_acknowledged_and_enforces_12_hours():
    sql = (MIGRATIONS / "202612010035_phase35_announcement_acknowledgements.sql").read_text(encoding="utf-8")
    assert "prepare_announcement_reminders()" in sql
    assert "r.acknowledged_at is null" in sql
    assert "interval '12 hours'" in sql
    assert "current_user not in ('postgres','supabase_admin')" in sql
    assert "revoke all on function public.prepare_announcement_reminders() from public,anon,authenticated" in sql


def test_consumer_announcement_ui_exposes_acknowledgement_action():
    panel = (ANDROID / "SupabaseCommunityPanel.kt").read_text(encoding="utf-8")
    api = (ANDROID / "network" / "SupabaseCommunityApi.kt").read_text(encoding="utf-8")
    assert "acknowledge_association_announcement" in api
    assert "Acknowledge" in panel
