from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010043_phase43_announcement_comment_thread_read_privacy.sql"


def test_consumer_comment_read_requires_announcement_recipient_assignment():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "drop policy if exists announcement_comments_tenant_read" in sql
    assert "recipient.recipient_user_id=p.id" in sql
    assert "recipient.announcement_id=announcement_comments.announcement_id" in sql
    assert "recipient.association_id=announcement_comments.association_id" in sql
    assert "p.account_type='consumer'" in sql
    assert "a.status='published'" in sql


def test_consumer_reply_read_requires_same_recipient_assignment():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "drop policy if exists announcement_replies_tenant_read" in sql
    assert "recipient.announcement_id=c.announcement_id" in sql
    assert "recipient.association_id=c.association_id" in sql
    assert "recipient.recipient_user_id=p.id" in sql
    assert "c.id=announcement_comment_replies.comment_id" in sql


def test_staff_and_platform_access_are_preserved():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert sql.count("public.has_platform_role()") == 2
    assert sql.count("public.has_association_permission(association_id,'announcement.reply')") == 2
