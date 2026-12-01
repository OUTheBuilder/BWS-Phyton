from pathlib import Path

ROOT = Path(__file__).parents[1]
MIGRATION = ROOT / "supabase" / "migrations" / "202612010040_phase40_announcement_sitio_group_targeting.sql"
API = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "network" / "SupabaseCommunityApi.kt"
PANEL = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem" / "SupabaseCommunityPanel.kt"


def test_recipient_directory_exposes_sitio_purok_only_to_announcement_managers():
    sql = MIGRATION.read_text(encoding="utf-8")
    assert "returns table(user_id uuid, account_number text, full_name text, sitio_purok text)" in sql
    assert "has_association_permission(p_association_id,'announcement.manage')" in sql
    assert "nullif(trim(c.sitio_purok),'')" in sql
    assert "c.association_id=p_association_id" in sql
    assert "c.status='active'" in sql and "p.is_active" in sql
    assert "revoke all on function public.list_announcement_recipients(uuid) from public,anon" in sql
    assert "grant execute on function public.list_announcement_recipients(uuid) to authenticated" in sql


def test_android_picker_can_filter_and_select_a_sitio_purok_group():
    api = API.read_text(encoding="utf-8")
    panel = PANEL.read_text(encoding="utf-8")
    assert "val sitio_purok: String?" in api
    assert "Filter by sitio / purok" in panel
    assert "Select filtered group" in panel
    assert "Clear filtered group" in panel
    assert "Publish to selected consumers" in panel
