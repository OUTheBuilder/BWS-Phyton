from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010039_phase39_announcement_acknowledgement_report.sql"
API = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseCommunityApi.kt"
PANEL = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabaseCommunityPanel.kt"


def test_acknowledgement_report_is_scoped_to_authorized_announcement_manager():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "list_announcement_acknowledgements(p_announcement_id uuid)" in sql
    assert "has_association_permission(v_association,'announcement.manage')" in sql
    assert "announcement_recipient_status" in sql
    assert "revoke all on function public.list_announcement_acknowledgements(uuid) from public,anon" in sql
    assert "grant execute on function public.list_announcement_acknowledgements(uuid) to authenticated" in sql


def test_staff_panel_can_view_recipient_acknowledgement_status():
    api = API.read_text(encoding="utf-8")
    panel = PANEL.read_text(encoding="utf-8")
    assert "list_announcement_acknowledgements" in api
    assert "getAnnouncementAcknowledgements" in api
    assert "View acknowledgements" in panel
    assert "Not yet acknowledged" in panel
