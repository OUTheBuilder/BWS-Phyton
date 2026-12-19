from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"


def test_long_bond_bulk_statement_layout_supports_nine_and_twelve_per_sheet():
    renderer = (ANDROID / "BulkStatementPdf.kt").read_text(encoding="utf-8")
    panel = (ANDROID / "SupabaseBillingAdminPanel.kt").read_text(encoding="utf-8")
    api = (ANDROID / "network" / "SupabaseBillingManagementApi.kt").read_text(encoding="utf-8")
    main = (ANDROID / "MainActivity.kt").read_text(encoding="utf-8")

    assert "612" in renderer and "936" in renderer
    assert "statementsPerPage == 9 || statementsPerPage == 12" in renderer
    assert "val rows = if (statementsPerPage == 9) 3 else 4" in renderer
    assert "statementsPerPage" in panel
    assert "Prepare bulk statement PDF" in panel
    assert "application/pdf" in panel
    assert "bills_association_id_consumer_id_fkey" in api
    assert "payment_allocations" in api
    assert "bill_penalties" in api
    assert "associationName = availableAssociations.firstOrNull" in main
