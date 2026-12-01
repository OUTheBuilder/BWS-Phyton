from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010042_phase42_targeted_announcement_comment_privacy.sql"


def test_consumer_comment_rpc_requires_explicit_announcement_recipient_status():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "create or replace function public.post_announcement_comment" in sql
    assert "account_type='consumer'" in sql
    assert "recipient.announcement_id=a.id" in sql
    assert "recipient.association_id=a.association_id" in sql
    assert "recipient.recipient_user_id=v_actor" in sql
    assert "a.status='published'" in sql
    assert "a.expires_at>now()" in sql


def test_comment_rpc_is_not_publicly_executable():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "revoke all on function public.post_announcement_comment(uuid,text) from public,anon" in sql
    assert "grant execute on function public.post_announcement_comment(uuid,text) to authenticated" in sql
