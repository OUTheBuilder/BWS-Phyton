from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010038_phase38_announcement_recipient_directory.sql"
API = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseCommunityApi.kt"
PANEL = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabaseCommunityPanel.kt"


def test_recipient_directory_is_association_scoped_and_permission_checked():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "list_announcement_recipients(p_association_id uuid)" in sql
    assert "has_association_permission(p_association_id,'announcement.manage')" in sql
    assert "c.association_id=p_association_id" in sql
    assert "c.status='active'" in sql and "p.is_active" in sql
    assert "revoke all on function public.list_announcement_recipients(uuid) from public,anon" in sql
    assert "grant execute on function public.list_announcement_recipients(uuid) to authenticated" in sql


def test_android_uses_picker_instead_of_manual_user_id_entry():
    api = API.read_text(encoding="utf-8")
    panel = PANEL.read_text(encoding="utf-8")
    assert "getAnnouncementRecipients" in api
    assert "AnnouncementRecipientDto" in api
    assert "Load consumer list" in panel
    assert "Checkbox(" in panel
    assert "Selected consumer user IDs (comma-separated)" not in panel
    assert "Publish to selected consumers" in panel
