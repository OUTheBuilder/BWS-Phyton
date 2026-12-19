from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_recurring_reading_schedule_creates_idempotent_daily_tasks_and_notifications():
    sql = (
        MIGRATIONS / "202612190007_phase59_generate_scheduled_reading_tasks.sql"
    ).read_text(encoding="utf-8")
    assert "association_reading_schedule_runs" in sql
    assert "unique(schedule_id,scheduled_for)" in sql
    assert "session_user not in ('postgres','supabase_admin')" in sql
    assert "mod((current_date - s.starts_on),s.interval_days) = 0" in sql
    assert "least(s.day_of_month,v_last_day)" in sql
    assert "'Scheduled meter reading: '||v_schedule.schedule_name" in sql
    assert "perm.code='meter.reading.submit'" in sql
    assert "bws-reading-schedule-task-generation" in sql
    assert "'5 16 * * *'" in sql
