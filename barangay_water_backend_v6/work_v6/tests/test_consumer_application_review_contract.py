from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATIONS = ROOT / "supabase" / "migrations"


def test_consumer_application_review_is_association_scoped_and_audited():
    sql = (MIGRATIONS / "202612210001_phase61_consumer_self_application_review.sql").read_text()
    assert "public.consumer_applications" in sql
    assert "public.has_association_permission(association_id,'consumer.application.review')" in sql
    assert "for update" in sql.lower()
    assert "where id=p_application_id and association_id=p_association_id" in sql
    assert "status<>'pending'" in sql
    assert "consumer.application.approved" in sql
    assert "consumer.application.rejected" in sql
    assert "public.audit_logs" in sql


def test_only_trusted_submission_path_can_create_applications():
    sql = (MIGRATIONS / "202612210001_phase61_consumer_self_application_review.sql").read_text()
    assert "revoke all on public.consumer_applications from anon,authenticated" in sql
    assert "grant select on public.consumer_applications to authenticated" in sql
    assert "consumer.application.review" in sql


def test_approval_requires_association_unique_account_number_and_creates_consumer():
    sql = (MIGRATIONS / "202612210001_phase61_consumer_self_application_review.sql").read_text()
    assert "p_decision='approve'" in sql
    assert "v_account is null" in sql
    assert "c.association_id=p_association_id and c.account_number=v_account" in sql
    assert "insert into public.consumers" in sql
    assert "consumer_id=v_consumer_id,account_number=v_account" in sql


def test_rejection_requires_reason_and_review_function_is_not_anonymous():
    sql = (MIGRATIONS / "202612210001_phase61_consumer_self_application_review.sql").read_text()
    assert "length(v_note)<3" in sql
    assert "revoke all on function public.review_consumer_application(uuid,uuid,text,text,text) from public,anon" in sql
    assert "grant execute on function public.review_consumer_application(uuid,uuid,text,text,text) to authenticated" in sql
