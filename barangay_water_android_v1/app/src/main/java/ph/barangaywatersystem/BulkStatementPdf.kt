package ph.barangaywatersystem

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import ph.barangaywatersystem.network.BulkStatementBill
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Prints 9 (3x3) or 12 (3x4) association statements on long-bond paper (8.5 x 13 in). */
object BulkStatementPdf {
    fun render(
        associationName: String,
        periodCode: String,
        bills: List<BulkStatementBill>,
        statementsPerPage: Int
    ): ByteArray {
        require(statementsPerPage == 9 || statementsPerPage == 12)
        val document = PdfDocument()
        val pageWidth = 612
        val pageHeight = 936
        val columns = 3
        val rows = if (statementsPerPage == 9) 3 else 4
        val cellWidth = pageWidth.toFloat() / columns
        val cellHeight = pageHeight.toFloat() / rows
        val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (rows == 3) 8f else 7f
        }
        val bold = Paint(normal).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val muted = Paint(normal).apply { color = Color.DKGRAY; textSize = 6f }

        fun money(value: BigDecimal) = "PHP " + value.setScale(2, RoundingMode.HALF_UP).toPlainString()
        fun amount(value: String) = value.toBigDecimalOrNull() ?: BigDecimal.ZERO

        try {
            val pages = bills.chunked(statementsPerPage).ifEmpty { listOf(emptyList()) }
            pages.forEachIndexed { pageIndex, pageBills ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create())
                val canvas = page.canvas
                pageBills.forEachIndexed { index, bill ->
                    val col = index % columns
                    val row = index / columns
                    val left = col * cellWidth
                    val top = row * cellHeight
                    val x = left + 8f
                    var y = top + 15f
                    val right = left + cellWidth - 8f
                    canvas.drawRect(left + 3f, top + 3f, left + cellWidth - 3f, top + cellHeight - 3f, Paint().apply {
                        color = Color.BLACK
                        style = Paint.Style.STROKE
                        strokeWidth = 0.45f
                    })
                    fun line(text: String, paint: Paint = normal, step: Float = 11f) {
                        canvas.drawText(text.take(58), x, y, paint)
                        y += step
                    }
                    line(associationName, bold, 12f)
                    line("WATER SERVICE BILL · $periodCode", bold, 12f)
                    line("Account: ${bill.consumer.account_number}", bold)
                    line("Name: ${bill.consumer.first_name} ${bill.consumer.middle_name.orEmpty()} ${bill.consumer.last_name}".replace(Regex("\\s+"), " ").trim())
                    line("Address: ${bill.consumer.address}")
                    if (!bill.consumer.sitio_purok.isNullOrBlank()) line("Sitio/Purok: ${bill.consumer.sitio_purok}")
                    y += 3f
                    canvas.drawLine(x, y, right, y, muted)
                    y += 10f
                    val charges = bill.items.fold(BigDecimal.ZERO) { total, item -> total + amount(item.amount) }
                    val penalties = bill.penalties.fold(BigDecimal.ZERO) { total, item -> total + amount(item.amount) }
                    val paid = bill.allocations.fold(BigDecimal.ZERO) { total, item -> total + amount(item.amount_applied) }
                    val baseAmount = amount(bill.total_amount)
                    val total = baseAmount + penalties
                    val balance = (total - paid).max(BigDecimal.ZERO)
                    line("Water/service charges: ${money(baseAmount)}")
                    if (charges.compareTo(BigDecimal.ZERO) > 0 && charges.compareTo(baseAmount) != 0) {
                        line("Itemized charges: ${money(charges)}")
                    }
                    line("Penalties: ${money(penalties)}")
                    line("TOTAL DUE: ${money(total)}", bold, 12f)
                    line("Payments credited: ${money(paid)}")
                    line("BALANCE: ${money(balance)}", bold, 12f)
                    line("Due: ${bill.due_at ?: "Not specified"}")
                    line("Status: ${bill.status}")
                    y += 5f
                    canvas.drawLine(x, y, right, y, muted)
                    y += 10f
                    line("Please present this statement when paying.")
                    line("Keep this copy for your records.", muted)
                    canvas.drawText("Printed ${SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())}", x, top + cellHeight - 10f, muted)
                }
                document.finishPage(page)
            }
            val output = ByteArrayOutputStream()
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
        }
    }
}
