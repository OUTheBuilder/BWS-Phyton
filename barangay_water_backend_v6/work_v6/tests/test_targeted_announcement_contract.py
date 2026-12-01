from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010036_phase36_targeted_announcement_recipients.sql"


def test_targeted_announcement_requires_permission_and_valid_same_association_consumers():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "publish_targeted_association_announcement" in sql
    assert "has_association_permission(p_association_id,'announcement.manage')" in sql
    assert "p.is_active" in sql and "c.status='active'" in sql
    assert "c.association_id=p_association_id" in sql
    assert "Every recipient must be an active consumer in this association" in sql
    assert "Recipient list contains duplicates" in sql


def test_targeted_audience_is_seeded_before_publish_and_notification_is_limited_to_it():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "values(p_association_id,trim(p_title),trim(p_body),v_actor,null,p_expires_at,'draft')" in sql
    assert "insert into public.announcement_recipient_status" in sql
    assert "update public.announcements set status='published',published_at=now()" in sql
    assert "from unnest(p_recipient_user_ids) requested(recipient_id)" in sql
    assert "'announcement.published.targeted'" in sql
    assert "not exists(" in sql and "announcement_recipient_status r where r.announcement_id=new.id" in sql


def test_targeted_rpc_is_not_executable_by_anonymous_users():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "revoke all on function public.publish_targeted_association_announcement(uuid,text,text,uuid[],timestamptz) from public,anon" in sql
    assert "grant execute on function public.publish_targeted_association_announcement(uuid,text,text,uuid[],timestamptz) to authenticated" in sql


def test_android_panel_exposes_targeted_announcement_publish():
    api = (ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseCommunityApi.kt").read_text(encoding="utf-8")
    panel = (ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabaseCommunityPanel.kt").read_text(encoding="utf-8")
    assert "publish_targeted_association_announcement" in api
    assert "PublishTargetedAnnouncementRequest" in api
    assert "Publish to selected consumers" in panel
    assert "p_recipient_user_ids" in api
