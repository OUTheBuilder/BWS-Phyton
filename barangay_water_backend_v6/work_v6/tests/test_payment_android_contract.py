from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabasePaymentOperationsApi.kt"
PANEL = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabasePaymentStaffPanel.kt"
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_android_payment_rpc_contract_matches_backend():
    api = ANDROID.read_text(encoding="utf-8")
    sql = (MIGRATIONS / "202611300008_phase8_payments.sql").read_text(encoding="utf-8")
    for rpc in ("record_cash_payment", "submit_electronic_payment", "review_electronic_payment"):
        assert f"rest/v1/rpc/{rpc}" in api
        assert f"function public.{rpc}(" in sql
    for field in ("p_association_id", "p_consumer_id", "p_bill_id", "p_amount",
                  "p_method", "p_transaction_reference", "p_proof_storage_path",
                  "p_client_transaction_id", "p_payment_id", "p_approve",
                  "p_note", "p_amount_to_apply"):
        assert field in api
        assert field in sql


def test_payment_proof_is_optional_and_scoped_to_consumer_association():
    sql = (MIGRATIONS / "202611300008_phase8_payments.sql").read_text(encoding="utf-8")
    assert "p_proof_storage_path text" in sql
    assert "if p_proof_storage_path is not null" in sql
    assert "split_part(p_proof_storage_path,'/',1)<>p_association_id::text" in sql
    assert "split_part(p_proof_storage_path,'/',2)<>p_consumer_id::text" in sql
    panel = PANEL.read_text(encoding="utf-8")
    assert "payment.has_proof_image" in panel
    assert "No proof image attached." in panel


def test_payment_review_requires_verify_permission_and_writes_audit():
    sql = (MIGRATIONS / "202611300008_phase8_payments.sql").read_text(encoding="utf-8")
    body = sql.split("create or replace function public.review_electronic_payment(", 1)[1].split("$$;", 1)[0]
    assert "has_association_permission(v_payment.association_id,'payment.verify')" in body
    assert "v_payment.status<>'pending'" in body
    assert "insert into public.audit_logs" in body
    assert "verified_by_user_id=v_actor" in body
    assert "revoke all on function public.review_electronic_payment" in sql
    assert "grant execute on function public.review_electronic_payment" in sql


def test_pending_payment_view_is_tenant_scoped_and_verifier_gated():
    view = (MIGRATIONS / "202611300017_phase17_payment_operation_views.sql").read_text(encoding="utf-8")
    assert "p.status='pending' and p.method in ('gcash','maya')" in view
    assert "public.has_association_permission(p.association_id,'payment.verify')" in view
    assert "p.proof_storage_path as proof_reference" in view
    assert "(p.proof_storage_path is not null) as has_proof_image" in view
