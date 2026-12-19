from pathlib import Path

ROOT = Path(__file__).parents[1]
ANDROID = ROOT.parent.parent / "barangay_water_android_v1" / "app" / "src" / "main" / "java" / "ph" / "barangaywatersystem"


def test_consumer_can_save_own_bill_and_meter_details_as_pdf():
    renderer = (ANDROID / "ConsumerStatementPdf.kt").read_text(encoding="utf-8")
    activity = (ANDROID / "MainActivity.kt").read_text(encoding="utf-8")

    assert "PdfDocument()" in renderer
    assert "ConsumerPortalProfile" in renderer
    assert "ConsumerBillRecord" in renderer
    assert "ConsumerReadingRecord" in renderer
    for field in ("base_amount", "penalty_amount", "total_amount", "amount_paid", "balance"):
        assert f"bill.{field}" in renderer
    assert "ActivityResultContracts.CreateDocument(\"application/pdf\")" in activity
    assert "ConsumerStatementPdf.render(consumer, bill, reading)" in activity
    assert "Download PDF statement" in activity
