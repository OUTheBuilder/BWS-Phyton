package ph.barangaywatersystem

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import ph.barangaywatersystem.network.ConsumerBillRecord
import ph.barangaywatersystem.network.ConsumerPortalProfile
import ph.barangaywatersystem.network.ConsumerReadingRecord
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Renders one consumer's own bill and meter-reading details as a shareable PDF statement. */
object ConsumerStatementPdf {
    fun render(
        consumer: ConsumerPortalProfile,
        bill: ConsumerBillRecord,
        reading: ConsumerReadingRecord?
    ): ByteArray {
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas

        val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val small = Paint(normal).apply { textSize = 9f }
        val bold = Paint(normal).apply {
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val heading = Paint(bold).apply { textSize = 18f }
        val muted = Paint(small).apply { color = Color.DKGRAY }
        var y = 52f

        fun line(value: String, paint: Paint = normal, gap: Float = 18f) {
            canvas.drawText(value, 44f, y, paint)
            y += gap
        }

        fun wrapped(value: String, paint: Paint = normal, width: Float = 507f) {
            var current = ""
            value.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) > width && current.isNotEmpty()) {
                    canvas.drawText(current, 44f, y, paint)
                    y += 16f
                    current = word
                } else current = candidate
            }
            if (current.isNotEmpty()) {
                canvas.drawText(current, 44f, y, paint)
                y += 16f
            }
        }

        fun section(title: String) {
            y += 10f
            line(title, bold, 20f)
            canvas.drawLine(44f, y - 5f, 551f, y - 5f, muted)
            y += 5f
        }

        try {
            val title = "BARANGAY WATER SYSTEM"
            canvas.drawText(title, (595f - heading.measureText(title)) / 2f, y, heading)
            y += 25f
            val subtitle = "CONSUMER BILL STATEMENT"
            canvas.drawText(subtitle, (595f - bold.measureText(subtitle)) / 2f, y, bold)
            y += 16f
            val generated = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            canvas.drawText("Generated: $generated", 44f, y, muted)
            y += 18f

            section("CONSUMER INFORMATION")
            line("Consumer: ${consumer.first_name} ${consumer.middle_name.orEmpty()} ${consumer.last_name}".replace(Regex("\\s+"), " ").trim())
            line("Account number: ${consumer.account_number}")
            wrapped("Address: ${consumer.address}")
            if (!consumer.sitio_purok.isNullOrBlank()) wrapped("Sitio / Purok: ${consumer.sitio_purok}")
            if (!consumer.contact_number.isNullOrBlank()) line("Contact number: ${consumer.contact_number}")

            section("BILL DETAILS")
            line("Billing period: ${bill.period_code}")
            line("Statement reference: ${bill.bill_id}")
            line("Due date: ${bill.due_at ?: "Not specified"}")
            line("Status: ${bill.status}")

            section("METER READING")
            if (reading != null) {
                line("Previous reading: ${reading.previous_reading} m³")
                line("Current reading: ${reading.current_reading} m³")
                line("Consumption: ${reading.consumption} m³")
                line("Reading date: ${reading.captured_at ?: "Not available"}")
                if (!reading.comment.isNullOrBlank()) wrapped("Reader comment: ${reading.comment}", small)
            } else {
                line("Meter-reading details are not available for this statement.", small)
            }

            section("AMOUNT SUMMARY")
            line("Water and service charges: PHP ${bill.base_amount}")
            line("Overdue penalties: PHP ${bill.penalty_amount}")
            line("Total bill: PHP ${bill.total_amount}", bold, 20f)
            line("Payments credited: PHP ${bill.amount_paid}")
            line("Remaining balance: PHP ${bill.balance}", bold, 22f)

            y += 20f
            canvas.drawLine(44f, y, 551f, y, muted)
            y += 18f
            wrapped(
                "This statement is provided for the account holder's personal records. " +
                    "For corrections or payment concerns, contact your water association treasurer.",
                small
            )
            canvas.drawText("Barangay Water System · Computer-generated statement", 44f, 800f, muted)

            document.finishPage(page)
            val output = ByteArrayOutputStream()
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
        }
    }
}
