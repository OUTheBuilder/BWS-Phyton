from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010037_phase37_announcement_reminder_delivery.sql"


def test_reminder_delivery_creates_inbox_notifications_for_prepared_recipients():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "deliver_announcement_reminders()" in sql
    assert "from public.prepare_announcement_reminders()" in sql
    assert "'announcement_reminder'" in sql
    assert "v_item.recipient_user_id" in sql
    assert "v_item.announcement_id" in sql


def test_reminders_are_scheduled_twice_daily_in_philippines_local_time():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "0 0,12 * * *" in sql
    assert "bws-announcement-reminders-twice-daily" in sql
    assert "08:00 and 20:00 in the Philippines" in sql


def test_reminder_delivery_is_scheduler_only():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "current_user not in ('postgres','supabase_admin')" in sql
    assert "revoke all on function public.deliver_announcement_reminders() from public,anon,authenticated" in sql
    assert "grant execute on function public.deliver_announcement_reminders() to postgres" in sql
