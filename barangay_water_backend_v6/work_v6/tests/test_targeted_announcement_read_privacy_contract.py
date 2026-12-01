from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010041_phase41_targeted_announcement_read_privacy.sql"
BASELINE = ROOT / "supabase" / "migrations" / "202611300011_phase11_announcements_notifications.sql"


def test_consumer_announcement_reads_are_limited_to_explicit_recipients():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "drop policy if exists announcements_tenant_read" in sql
    assert "recipient.recipient_user_id=consumer_profile.id" in sql
    assert "recipient.announcement_id=announcements.id" in sql
    assert "consumer_profile.account_type='consumer'" in sql
    assert "consumer_profile.is_active" in sql


def test_staff_keep_association_visibility_and_platform_admin_access():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "public.has_platform_role()" in sql
    assert "staff_profile.account_type='staff'" in sql
    assert "public.is_association_member(announcements.association_id)" in sql
