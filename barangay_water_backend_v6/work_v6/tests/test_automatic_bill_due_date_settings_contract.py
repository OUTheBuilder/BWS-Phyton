from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010045_phase45_automatic_bill_due_date_settings.sql"


def test_due_date_setting_requires_association_billing_settings_permission():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "public.has_association_permission(p_association_id,'billing.settings.manage')" in sql
    assert "Authentication required" in sql


def test_due_date_setting_is_validated_and_audited():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "p_due_days not between 1 and 90" in sql
    assert "bill_due_days_after_issue=excluded.bill_due_days_after_issue" in sql
    assert "'billing.due_days.updated'" in sql


def test_due_date_rpc_is_only_available_to_authenticated_users():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "revoke all on function public.save_bill_due_days_after_issue(uuid,integer)" in sql
    assert "grant execute on function public.save_bill_due_days_after_issue(uuid,integer)" in sql
