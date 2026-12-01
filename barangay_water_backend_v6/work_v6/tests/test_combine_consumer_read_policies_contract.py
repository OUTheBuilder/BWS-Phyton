from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010050_phase50_combine_consumer_read_policies.sql"


def test_consumer_read_policy_merges_existing_permissive_access_paths():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "drop policy if exists consumers_consumer_self_read on public.consumers" in sql
    assert "drop policy if exists consumers_tenant_read on public.consumers" in sql
    assert "create policy consumers_read_access" in sql
    assert "p.id=(select auth.uid())" in sql
    assert "p.consumer_id=consumers.id" in sql
    assert "p.is_active" in sql
    assert "public.is_association_member(association_id)" in sql
    assert "public.has_platform_role()" in sql


def test_combined_consumer_policy_is_select_only_for_authenticated_users():
    sql = MIGRATION.read_text(encoding="utf-8").lower()
    assert "for select" in sql
    assert "to authenticated" in sql
    assert "for all" not in sql
    assert "with check" not in sql
