package com.invoice.smartreceiptscanner.export

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.icu.text.NumberFormat
import android.net.Uri
import androidx.core.content.FileProvider
import com.invoice.smartreceiptscanner.R
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.min

object PdfInvoiceGenerator {

    // Entry point – decide strictly by providerTag first, then normalizedBank, then bank, then format
    fun createReceiptPdf(context: Context, r: ReceiptEntity): Uri {
        val tag = r.providerTag.trim().uppercase(Locale.ROOT)
        val norm = r.normalizedBank.trim()
        val bank = r.bank.trim()

        return when {
            // 1) Strongest signal: provider tag you set at capture time
            tag == "EASYPAISA" -> createEasypaisaPdf(context, r)
            tag == "JAZZCASH"  -> createJazzcashPdf(context, r)

            // 2) Next: normalized bank (what we derived & saved)
            norm.equals("Easypaisa", ignoreCase = true) -> createEasypaisaPdf(context, r)
            norm.equals("JazzCash",  ignoreCase = true) ||
                    norm.contains("Mobilink", ignoreCase = true) -> createJazzcashPdf(context, r)

            // 3) Fallback: raw bank string
            bank.contains("easy", ignoreCase = true) -> createEasypaisaPdf(context, r)
            bank.contains("jazz", ignoreCase = true) ||
                    bank.contains("mobilink", ignoreCase = true) -> createJazzcashPdf(context, r)

            // 4) Last resort: default to JazzCash layout
            else -> createJazzcashPdf(context, r)
        }
    }

    // -----------------------------
    // JAZZCASH (your exact style)
    // -----------------------------
    private fun createJazzcashPdf(context: Context, r: ReceiptEntity): Uri {
        val pageWidth = 1080
        val pageHeight = 1600
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        // Colors
        val bg = Color.parseColor("#F2F2F2")
        val textPrimary = Color.parseColor("#222222")
        val textSecondary = Color.parseColor("#555555")
        val accent = Color.parseColor("#000000")
        val divider = Color.parseColor("#DADADA")

        // Background
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(bg)

        // Scallops: top only (bottom drawn after footer)
        drawScallops(c, pageWidth, top = true, color = accent)

        // Title — bigger
        var y = 128f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.color = textPrimary
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 68f
        c.drawText("Transaction Successful", pageWidth / 2f, y, paint)

        // TID + Date — slightly larger gap before date
        y += 76f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        paint.textSize = 36f
        c.drawText("TID : ${r.tid}", pageWidth / 2f, y, paint)

        y += 64f
        val dateTime = if (r.date.isNotBlank() && r.time.isNotBlank())
            "on ${r.date} at ${r.time}" else r.date.ifBlank { r.time }
        c.drawText(dateTime, pageWidth / 2f, y, paint)

        // Dotted divider
        y += 36f
        drawDottedLine(c, 80f, y, pageWidth - 80f, y, divider)

        // Amount
        y += 96f
        paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        paint.textSize = 66f
        c.drawText("RS. ${formatAmount(r.amount)}", pageWidth / 2f, y, paint)

        // Dotted divider
        y += 44f
        drawDottedLine(c, 80f, y, pageWidth - 80f, y, divider)

        // Label/value columns (values aligned to a fixed left X)
        val labelX = 80f
        val valueStartX = 630f
        val rowGap = 94f

        y += 94f

        fun row(label: String, value: String) {
            // Label
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 42f
            paint.color = textPrimary
            c.drawText(label, labelX, y, paint)

            // Value (fixed left column)
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            paint.textAlign = Paint.Align.LEFT
            paint.textSize = 42f
            paint.color = textSecondary
            c.drawText(value.ifBlank { "-" }, valueStartX, y, paint)

            y += rowGap
        }

        row("Fee/Charge", "0")
        row("To", r.receiver.ifBlank { "-" })
        row("To Acc#", r.receiverAcc.ifBlank { "-" })
        row("From", r.sender.ifBlank { "-" })
        row("From Acc#", r.senderAcc.ifBlank { "-" })
        row("Bank Name", r.bank.ifBlank { "-" })
        row("Purpose Of Payment", "Others")

        // Footer strip — tight to content
        val footerTop = y + 40f
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ECECEC") }
        c.drawRect(0f, footerTop, pageWidth.toFloat(), (pageHeight - 40f), footerPaint)

        // Left: MobilinkBank logo
        run {
            val logo = BitmapFactory.decodeResource(context.resources, R.drawable.mobilinkdost_logo)
            logo?.let {
                val maxH = 56f
                val s = maxH / it.height
                val dw = it.width * s
                val dh = it.height * s
                val left = 40f
                val top = footerTop + 50f
                c.drawBitmap(it, null, RectF(left, top, left + dw, top + dh), null)
            }
        }

        // Right: "Securely paid via" + Dost logo
        run {
            val label = "Securely paid via"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 30f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                textAlign = Paint.Align.RIGHT
            }
            val dost = BitmapFactory.decodeResource(context.resources, R.drawable.mobilinkdost_logo)
            val maxH = 60f
            var logoW = 0f
            dost?.let {
                val s = maxH / it.height
                logoW = it.width * s
            }
            val gap = 12f
            val rightEdge = pageWidth - 40f
            val textRight = if (dost != null) rightEdge - logoW - gap else rightEdge
            val textBaseline = footerTop + 50f + maxH / 2f + 10f
            c.drawText(label, textRight, textBaseline, textPaint)

            dost?.let {
                val s = maxH / it.height
                val top = footerTop + 50f
                val dst = RectF(rightEdge - it.width * s, top, rightEdge, top + maxH)
                c.drawBitmap(it, null, dst, null)
            }
        }

        // Bottom scallops placed exactly under footer to end the page visually
        val pageBottomForScallops = (footerTop + 220f).toInt()
        drawScallops(c, pageWidth, top = false, color = Color.BLACK, pageHeight = pageBottomForScallops)

        // Finish
        doc.finishPage(page)
        return writeAndShare(context, doc, "receipt_${r.tid}.pdf")
    }

    // -----------------------------
    // EASYPAISA (matches your screenshot)
    // -----------------------------
    private fun createEasypaisaPdf(context: Context, r: ReceiptEntity): Uri {
        val pageWidth = 1080
        val pageHeight = 1600
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        // Colors
        val bg = Color.WHITE
        val primaryText = Color.parseColor("#111111")
        val secondaryText = Color.parseColor("#222222")
        val blueRule = Color.parseColor("#46B6E9")
        val checkGreen = Color.parseColor("#2CBC63")
        val grey = Color.parseColor("#666666")

        // Background
        c.drawColor(bg)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Card
        val margin = 48f
        val card = RectF(margin, margin, pageWidth - margin, pageHeight - margin)
        p.color = Color.WHITE
        c.drawRoundRect(card, 40f, 40f, p)

        // Checkmark
        val cx = pageWidth / 2f
        var y = card.top + 120f
        drawCheckmarkCircle(c, cx, y, 55f, checkGreen)

        // Title
        y += 120f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textSize = 64f
        p.color = primaryText
        p.textAlign = Paint.Align.CENTER
        c.drawText("Transaction Successful", cx, y, p)

        // TID
        y += 90f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        p.textSize = 44f
        p.color = secondaryText
        c.drawText("Transaction ID: ${r.tid}", cx, y, p)

        // First separator
        y += 40f
        drawBlueRule(c, card.left + 40f, y, card.right - 40f, blueRule)

        // ---------- Date & Time row ----------
        val labelX = card.left + 48f
        val valueX = card.right - 48f
        val rowGap = 90f

        y += rowGap

        // Label
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        p.textAlign = Paint.Align.LEFT
        p.textSize = 46f
        p.color = primaryText
        c.drawText("Date & Time:", labelX, y, p)

        // Date (middle-left)
        val dateX = valueX - 420f
        p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        p.textAlign = Paint.Align.LEFT
        p.textSize = 52f
        p.color = primaryText
        c.drawText(r.date.ifBlank { "—" }, dateX, y, p)

        // Time (right) + AM/PM underneath
        val timeBits = r.time.trim().split(" ")
        val timeMain = if (timeBits.isNotEmpty()) timeBits[0] else r.time
        val timeAmPm = if (timeBits.size >= 2) timeBits[1] else ""

        p.textAlign = Paint.Align.RIGHT
        p.textSize = 52f
        p.color = primaryText
        c.drawText(timeMain.ifBlank { "" }, valueX, y, p)

        val ampmY = y + 42f
        if (timeAmPm.isNotBlank()) {
            p.textAlign = Paint.Align.RIGHT
            p.textSize = 40f
            p.color = grey
            c.drawText(timeAmPm, valueX, ampmY, p)
        }

        val ruleY = ampmY + 26f
        drawBlueRule(c, card.left + 40f, ruleY, card.right - 40f, blueRule)
        y = ruleY

        // ---------- Standard rows ----------
        fun row(label: String, value: String) {
            y += rowGap
            p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            p.textAlign = Paint.Align.LEFT
            p.textSize = 46f
            p.color = primaryText
            c.drawText(label, labelX, y, p)

            p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            p.textAlign = Paint.Align.RIGHT
            p.textSize = 52f
            p.color = primaryText
            c.drawText(value.ifBlank { "—" }, valueX, y, p)

            y += 30f
            drawBlueRule(c, card.left + 40f, y, card.right - 40f, blueRule)
        }

        row("Sender:", r.sender)
        row("Receiver:", r.receiver)
        row("Bank name:", r.bank.uppercase(Locale.getDefault()))
        row("Amount:", formatAmount(r.amount))

        // Bottom logo (centered circle, aspect-correct)
        // Bottom logo (centered circle, aspect-correct)
        val logoY = min(card.bottom - 130f, y + 180f)
        val rawBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.rec_icon)
        rawBitmap?.let { logoBitmap ->
            val desiredDiameter = 300f
            val dest = RectF(
                cx - desiredDiameter / 2f,
                logoY - desiredDiameter / 2f,
                cx + desiredDiameter / 2f,
                logoY + desiredDiameter / 2f
            )

            val layerId = c.saveLayer(dest, null)
            val clipPath = Path().apply { addOval(dest, Path.Direction.CW) }
            c.clipPath(clipPath)

            val bmpRatio = logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
            val dw: Float
            val dh: Float
            if (bmpRatio >= 1f) {
                dw = dest.width()
                dh = dw / bmpRatio
            } else {
                dh = dest.height()
                dw = dh * bmpRatio
            }
            val left = dest.centerX() - dw / 2f
            val top = dest.centerY() - dh / 2f
            c.drawBitmap(logoBitmap, null, RectF(left, top, left + dw, top + dh), null)
            c.restoreToCount(layerId)

            // Optional: draw a blue border ring
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                color = blueRule
            }

            // --- NEW: Draw title below the logo ---
            p.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            p.textSize = 48f
            p.color = primaryText
            p.textAlign = Paint.Align.CENTER
            c.drawText("NC MMBL", cx, dest.bottom + 60f, p)
        }

        doc.finishPage(page)
        return writeAndShare(context, doc, "receipt_${r.tid}.pdf")
    }

    // -----------------------------
    // Helpers
    // -----------------------------
    private fun writeAndShare(context: Context, doc: PdfDocument, fileName: String): Uri {
        val outDir = File(context.cacheDir, "pdfs").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, outFile)
    }

    private fun drawDottedLine(
        c: Canvas, startX: Float, y: Float, endX: Float, y2: Float, color: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(16f, 12f), 0f)
        }
        val path = Path().apply { moveTo(startX, y); lineTo(endX, y2) }
        c.drawPath(path, p)
    }

    private fun drawScallops(
        c: Canvas,
        width: Int,
        top: Boolean,
        color: Int,
        pageHeight: Int = 0
    ) {
        val radius = 18f
        val gap = 36f
        val y = if (top) radius * 2 else (pageHeight - radius * 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        var x = 0f
        while (x < width) {
            c.drawCircle(x + radius, y, radius, p)
            x += gap
        }
    }

    private fun drawBlueRule(c: Canvas, startX: Float, y: Float, endX: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawLine(startX, y, endX, y, p)
    }

    private fun drawCheckmarkCircle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = color
        c.drawCircle(cx, cy, r, p)
        // white check
        p.color = Color.WHITE
        p.style = Paint.Style.STROKE
        p.strokeWidth = 10f
        p.strokeCap = Paint.Cap.ROUND
        val path = Path().apply {
            moveTo(cx - r * 0.35f, cy + r * 0.05f)
            lineTo(cx - r * 0.05f, cy + r * 0.35f)
            lineTo(cx + r * 0.40f, cy - r * 0.25f)
        }
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private fun formatAmount(raw: String): String {
        if (raw.contains(",")) return raw
        val nf = NumberFormat.getNumberInstance(Locale.US)
        raw.replace(",", "").toLongOrNull()?.let { return nf.format(it) }
        return raw
    }
}