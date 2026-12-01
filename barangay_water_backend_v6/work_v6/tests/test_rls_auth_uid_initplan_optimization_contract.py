from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010047_phase47_rls_auth_uid_initplan_optimization.sql"


def test_all_nine_rls_policies_use_statement_scoped_auth_uid():
    sql = MIGRATION.read_text(encoding="utf-8")
    expected = [
        "announcement_replies_tenant_read",
        "announcement_comments_tenant_read",
        "announcement_recipient_own_read",
        "announcements_tenant_read",
        "memberships_read_self",
        "consumers_consumer_self_read",
        "notifications_recipient_read",
        "profiles_read_self",
        "user_roles_read_self",
    ]
    for policy in expected:
        assert f"drop policy if exists {policy}" in sql
        assert f"create policy {policy}" in sql
    assert sql.count("(select auth.uid())") == 10
    sql_without_comments = "\\n".join(line for line in sql.splitlines() if not line.lstrip().startswith("--"))\n    assert "auth.uid()" not in sql_without_comments.replace("(select auth.uid())", "")


def test_existing_tenant_and_recipient_authorization_is_preserved():
    sql = MIGRATION.read_text(encoding="utf-8")
    for required in [
        "public.has_platform_role()",
        "public.has_association_permission(association_id,'announcement.reply')",
        "public.has_association_permission(association_id,'announcement.manage')",
        "public.is_association_member(announcements.association_id)",
        "recipient.announcement_id=announcement_comments.announcement_id",
        "recipient.association_id=announcement_comments.association_id",
        "recipient.recipient_user_id=p.id",
        "p.account_type='consumer'",
        "a.status='published'",
        "recipient_user_id=(select auth.uid())",
        "user_id=(select auth.uid())",
        "id=(select auth.uid())",
    ]:
        assert required in sql
