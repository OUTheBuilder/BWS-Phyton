from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_android_rate_and_penalty_settings_contract_matches_backend():
    api = (ANDROID / "network" / "SupabaseBillingManagementApi.kt").read_text(encoding="utf-8")
    panel = (ANDROID / "SupabaseBillingAdminPanel.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300024_phase24_billing_configuration.sql").read_text(encoding="utf-8")
    for rpc in ("save_association_rate_plan", "save_association_billing_settings"):
        assert f"rest/v1/rpc/{rpc}" in api
        assert f"function public.{rpc}(" in sql
    for field in ("p_association_id", "p_name", "p_rate_per_cubic_meter", "p_minimum_charge", "p_maintenance_fee"):
        assert field in api
        assert field in sql
    for field in ("p_grace_period_days", "p_penalty_type", "p_penalty_value"):
        assert field in api
        assert field in sql
    assert "billing.rate.manage" in sql
    assert "billing.settings.manage" in sql
    assert "billing.rate_plan.updated" in sql
    assert "billing.settings.updated" in sql
    assert "Existing bills keep their original rate snapshot" in panel


def test_android_bill_generation_contract_matches_backend_rpc():
    api = (ANDROID / "network" / "SupabaseBillingManagementApi.kt").read_text(encoding="utf-8")
    panel = (ANDROID / "SupabaseBillingAdminPanel.kt").read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300007_phase7_bill_generation.sql").read_text(encoding="utf-8")
    assert "rest/v1/rpc/generate_bills_for_period" in api
    assert "function public.generate_bills_for_period(" in sql
    for field in ("p_association_id", "p_billing_period_id", "p_due_at"):
        assert field in api
        assert field in sql
    assert "billing.manage" in sql
    assert "audit_logs" in sql
    assert "Generate bills for selected period" in panel
