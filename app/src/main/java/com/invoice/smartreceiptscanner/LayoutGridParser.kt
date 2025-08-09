package com.invoice.smartreceiptscanner.domain.usecase

import com.invoice.smartreceiptscanner.domain.model.Transaction
import com.invoice.smartreceiptscanner.layout.LabelMatcher
import com.invoice.smartreceiptscanner.layout.RowGrouper
import com.invoice.smartreceiptscanner.ocr.MlKitOcrEngine

class LayoutGridParser {

    data class Result(val tx: Transaction)

    fun parse(lines: List<MlKitOcrEngine.Line>): Result {
        val flatLower = joinText(lines).lowercase()

        val tx = when {
            // Template B (Easypaisa-style cues)
            flatLower.contains("transaction id") && flatLower.contains("date & time") -> parseEasypaisa(lines)

            // Template A (JazzCash/Mobilink cues)
            flatLower.contains("fee/charge") || flatLower.contains("purpose of payment") ||
                    flatLower.contains("from acc#") || flatLower.contains("to acc#")          -> parseJazzCash(lines)

            // Fallback: try JazzCash first
            else -> parseJazzCash(lines)
        }

        return Result(tx)
    }

    // ---------------- Template A: JazzCash / Mobilink style ----------------
    private fun parseJazzCash(lines: List<MlKitOcrEngine.Line>): Transaction {
        val rows = RowGrouper.groupRows(lines)
        val lm = LabelMatcher(rows)
        val flat = joinText(lines)

        val tid  = regexFirst(flat, """\bTID[:=\s]*([0-9]{8,20})\b""", 1)
        val date = regexFirst(flat, """\b(\w{3,9}\s+\d{1,2},\s*\d{4}|\d{1,2}[/-]\d{1,2}[/-]\d{4})\b""", 1)
        val time = Regex("""\b((?:[0-1]?\d|2[0-3]):[0-5]\d(?:\s?[APap][mM])?)\b""")
            .find(flat)?.groupValues?.get(1).orEmpty()

        // Amount: row-aware first (currency cell → all cells to right), then greedy fallback
        val amountFromRow = extractAmountFromRows(rows)
        val amountFallback = Regex("""(?:RS|PKR|₨)[\s.:_-]*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
            .find(flat)?.groupValues?.get(1)?.replace("\\s".toRegex(), "").orEmpty()
        val amount = formatWithCommas(amountFromRow ?: amountFallback)

        // Label-based parties
        val receiver    = lm.valueFor("to")?.trim().orEmpty()
        val receiverAcc = lm.valueFor("to acc#")?.trim().orEmpty()
        val sender      = lm.valueFor("from")?.trim().orEmpty()
        val senderAcc   = lm.valueFor("from acc#")?.trim().orEmpty()

        // Bank
        val bankFromLabel = lm.valueFor("bank name")
        val bank = if (!bankFromLabel.isNullOrBlank()) {
            bankFromLabel
        } else {
            val lower = flat.lowercase()
            when {
                "jazzcash" in lower -> "JazzCash"
                "mobilink bank" in lower || "mobilinkbank" in lower -> "Mobilink Bank"
                "easypaisa" in lower -> "Easypaisa"
                "hbl" in lower -> "HBL/Konnect"
                else -> ""
            }
        }

        return Transaction(
            transactionId = tid,
            amount = amount,
            date = date,
            time = time,
            receiver = receiver,
            receiverAccount = receiverAcc,
            sender = sender,
            senderAccount = senderAcc,
            bank = bank,
            format = "jazzcash"
        )
    }

    // ---------------- Template B: Easypaisa style ----------------
    private fun parseEasypaisa(lines: List<MlKitOcrEngine.Line>): Transaction {
        val rows = RowGrouper.groupRows(lines)
        val lm = LabelMatcher(rows)
        val flat = joinText(lines)

        val tid  = lm.valueFor("transaction id")?.trim()
            ?: regexFirst(flat, """Transaction\s*ID[:\s]*([0-9]{8,20})""", 1)

        val dtStr = lm.valueFor("date & time")?.trim().orEmpty()
        val date = Regex("""([0-9]{2}/[0-9]{2}/[0-9]{4})""").find(dtStr)?.groupValues?.getOrNull(1)
            ?: regexFirst(flat, """Date\s*&\s*Time[:\s]*([0-9]{2}/[0-9]{2}/[0-9]{4})""", 1)
        val time = Regex("""([0-1]?\d:[0-5]\d(?:\s?(?:AM|PM|am|pm))?)""").find(dtStr)?.groupValues?.getOrNull(1)
            ?: regexFirst(flat, """([0-1]?\d:[0-5]\d(?:\s?(?:AM|PM|am|pm))?)""", 1)

        val sender   = lm.valueFor("sender")?.trim()
            ?: regexFirst(flat, """Sender[:\s]*([A-Za-z][A-Za-z\s.'-]{1,40})""", 1)
        val receiver = lm.valueFor("receiver")?.trim()
            ?: regexFirst(flat, """Receiver[:\s]*([0-9]{8,16}|[A-Za-z][A-Za-z\s.'-]{1,40})""", 1)

        val bankRaw = lm.valueFor("bank name")?.trim()
            ?: regexFirst(flat, """Bank\s*name[:\s]*([A-Za-z\s]+)""", 1)
        val bank = when {
            !bankRaw.isNullOrBlank() -> bankRaw
            flat.lowercase().contains("easypaisa") -> "Easypaisa"
            else -> ""
        }

        // Amount: label value first; fallback to regex; format nicely
        val amountRaw = lm.valueFor("amount")?.trim()
            ?: Regex("""Amount[:\s]*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
                .find(flat)?.groupValues?.getOrNull(1)
        val amount = formatWithCommas(amountRaw?.replace("\\s".toRegex(), "").orEmpty())

        return Transaction(
            transactionId = tid.orEmpty(),
            amount = amount,
            date = date.orEmpty(),
            time = time.orEmpty(),
            receiver = receiver.orEmpty(),   // Easypaisa shows number here in your sample
            receiverAccount = "",
            sender = sender.orEmpty(),
            senderAccount = "",
            bank = if (bank.isNullOrBlank()) "Easypaisa" else bank,
            format = "easypaisa"
        )
    }

    // ---------------- Utilities ----------------
    private fun joinText(lines: List<MlKitOcrEngine.Line>) =
        lines.joinToString(" ") { it.text }

    private fun regexFirst(text: String, pat: String, group: Int) =
        Regex(pat, RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(group).orEmpty()
}

// ===== Helpers (keep in same file) =============================================

// Grab amount from the same row as RS/PKR/₨, taking ALL cells to the right
private fun extractAmountFromRows(rows: List<com.invoice.smartreceiptscanner.layout.OcrRow>): String? {
    val currency = listOf("rs", "pkr", "₨")
    for (row in rows) {
        val idx = row.cells.indexOfFirst { c ->
            val t = c.text.lowercase()
            currency.any { t.contains(it) }
        }
        if (idx >= 0) {
            // everything to the right of the currency cell
            val rightText = row.cells.drop(idx + 1).joinToString(" ") { it.text }
            // match a long numeric span that may include commas, dots, or spaces
            val m = Regex("""([0-9][0-9,\.\s]{0,18}[0-9])""").find(rightText)
            if (m != null) {
                // remove internal spaces only; keep commas
                return m.groupValues[1].replace("\\s".toRegex(), "")
            }
        }
    }
    return null
}

private fun formatWithCommas(raw: String): String {
    if (raw.isBlank()) return ""
    val noSpaces = raw.replace("\\s".toRegex(), "")
    val noCommas = noSpaces.replace(",", "")
    // if integer → add thousands separators; if decimal → keep and format to 2 dp with commas
    return noCommas.toLongOrNull()?.let { "%,d".format(it) }
        ?: noCommas.toDoubleOrNull()?.let { String.format("%,.2f", it) }
        ?: raw
}
