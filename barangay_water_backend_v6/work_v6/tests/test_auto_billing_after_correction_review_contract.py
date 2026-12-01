from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010046_phase46_retry_auto_billing_after_correction_review.sql"


def test_reviewed_pending_correction_retries_automatic_billing():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "create trigger reading_corrections_retry_auto_billing" in sql
    assert "after update of status on public.reading_corrections" in sql
    assert "old.status='PENDING'" in sql
    assert "new.status in ('APPROVED','REJECTED')" in sql
    assert "public.try_auto_generate_bills_for_period" in sql


def test_retry_uses_the_correction_reading_association_and_period():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "where mr.id=new.reading_id" in sql
    assert "and mr.association_id=new.association_id" in sql
    assert "new.association_id,v_billing_period_id" in sql


def test_trigger_function_is_not_an_exposed_rpc():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "security definer" in sql
    assert "set search_path=''" in sql
    assert "revoke all on function public.retry_auto_billing_after_correction_review()" in sql
