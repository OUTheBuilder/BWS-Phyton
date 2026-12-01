from pathlib import Path

ROOT = Path(__file__).parents[1]
API = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseCommunityApi.kt"
PANEL = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabaseCommunityPanel.kt"
MIGRATION = ROOT / "supabase" / "migrations" / "202612010035_phase35_announcement_acknowledgements.sql"


def test_consumer_reads_only_own_acknowledgement_rows_under_rls():
    api = API.read_text(encoding="utf-8")
    migration = MIGRATION.read_text(encoding="utf-8")
    assert 'rest/v1/announcement_recipient_status' in api
    assert "getMyAnnouncementStatuses" in api
    assert "recipient_user_id=auth.uid()" in migration


def test_consumer_panel_displays_acknowledged_state_and_hides_repeat_action():
    panel = PANEL.read_text(encoding="utf-8")
    assert "acknowledgedAnnouncementIds" in panel
    assert "✓ Acknowledged" in panel
    assert 'Text("Acknowledge")' in panel
    assert "acknowledgedAnnouncementIds = acknowledgedAnnouncementIds + item.id" in panel
