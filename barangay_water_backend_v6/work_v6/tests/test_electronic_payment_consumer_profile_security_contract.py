from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010049_phase49_require_consumer_profile_for_self_service_electronic_payment.sql"


def test_self_service_electronic_payment_requires_consumer_account_type():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "set search_path = ''" in sql
    assert "where id=v_actor and is_active and account_type='consumer'" in sql
    assert "v_profile_consumer is distinct from p_consumer_id" in sql
    assert "public.has_association_permission(p_association_id,'payment.electronic.submit')" in sql


def test_authorized_staff_payment_submission_and_existing_payment_rules_remain():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    for required in [
        "p_method not in ('gcash','maya')",
        "p_amount<=0",
        "p_client_transaction_id is null",
        "payment.electronic.submitted",
        "from public.payments where client_transaction_id=p_client_transaction_id",
        "payment proof must be stored under the matching association and consumer folders",
    ]:
        assert required in sql
