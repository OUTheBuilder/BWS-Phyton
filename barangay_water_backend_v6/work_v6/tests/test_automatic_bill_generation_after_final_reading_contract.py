from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010044_phase44_automatic_bill_generation_after_final_reading.sql"


def test_final_synced_reading_triggers_automatic_bill_generation():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "create trigger meter_readings_auto_generate_bills" in sql
    assert "after insert or update of current_reading,sync_status" in sql
    assert "new.sync_status='synced'" in sql
    assert "public.try_auto_generate_bills_for_period" in sql


def test_automatic_generation_waits_for_every_active_consumer_and_pending_corrections():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "if v_read<>v_expected then" in sql
    assert "c.status='active'" in sql
    assert "rc.status='PENDING'" in sql
    assert "'waiting_for_correction'" in sql


def test_automatic_bills_are_idempotent_and_use_association_rate_plan():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "on conflict(association_id,consumer_id,billing_period_id) do nothing" in sql
    assert "where association_id=p_association_id and is_active" in sql
    assert "bill_due_days_after_issue" in sql
    assert "between 1 and 90" in sql


def test_each_issued_bill_creates_consumer_notification_and_audit_event():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "insert into public.user_notifications" in sql
    assert "'bill_issued','bill',v_bill_id" in sql
    assert "'billing.period.auto_generated'" in sql
