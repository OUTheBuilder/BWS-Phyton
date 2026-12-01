from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010048_phase48_restrict_announcement_recipient_seed_trigger.sql"


def test_announcement_recipient_seed_is_trigger_only_and_search_path_is_pinned():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "create or replace function public.seed_announcement_recipient_status()" in sql
    assert "security definer" in sql
    assert "set search_path = ''" in sql
    assert "public.announcement_recipient_status" in sql
    assert "public.consumers" in sql
    assert "public.user_profiles" in sql
    assert "revoke all on function public.seed_announcement_recipient_status()" in sql
    assert "from public, anon, authenticated" in sql
    assert "grant execute" not in sql


def test_migration_does_not_remove_or_recreate_the_announcement_trigger():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "drop trigger" not in sql
    assert "create trigger" not in sql
