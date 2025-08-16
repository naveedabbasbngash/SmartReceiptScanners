import com.invoice.smartreceiptscanner.domain.model.Transaction
import com.invoice.smartreceiptscanner.layout.LabelMatcher
import com.invoice.smartreceiptscanner.layout.RowGrouper
import com.invoice.smartreceiptscanner.ocr.MlKitOcrEngine

class LayoutGridParser {

    data class Result(val tx: Transaction)

    fun parse(lines: List<MlKitOcrEngine.Line>): Result {
        val flatLower = joinText(lines).lowercase()

        val tx = when {
            // Easypaisa
            flatLower.contains("transaction id") &&
                    flatLower.contains("date & time") -> parseEasypaisa(lines)

            // BankIslami  (note the parentheses so && binds correctly)
            flatLower.contains("bankislami") ||
                    (flatLower.contains("transaction date & time") && flatLower.contains("fee charges")) ->
                parseBankIslami(lines)

            // JazzCash / Mobilink
            flatLower.contains("fee/charge") ||
                    flatLower.contains("purpose of payment") ||
                    flatLower.contains("from acc#") ||
                    flatLower.contains("to acc#") -> parseJazzCash(lines)

            // Fallback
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

        val amountFromRow = extractAmountFromRows(rows)
        val amountFallback = Regex("""(?:RS|PKR|₨)[\s.:_-]*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
            .find(flat)?.groupValues?.get(1)?.replace("\\s".toRegex(), "").orEmpty()
        val amount = formatWithCommas(amountFromRow ?: amountFallback)

        val receiver    = lm.valueFor("to")?.trim().orEmpty()
        val receiverAcc = lm.valueFor("to acc#")?.trim().orEmpty()
        val sender      = lm.valueFor("from")?.trim().orEmpty()
        val senderAcc   = lm.valueFor("from acc#")?.trim().orEmpty()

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

        val amountRaw = lm.valueFor("amount")?.trim()
            ?: Regex("""Amount[:\s]*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
                .find(flat)?.groupValues?.getOrNull(1)
        val amount = formatWithCommas(amountRaw?.replace("\\s".toRegex(), "").orEmpty())

        return Transaction(
            transactionId = tid.orEmpty(),
            amount = amount,
            date = date.orEmpty(),
            time = time.orEmpty(),
            receiver = receiver.orEmpty(),
            receiverAccount = "",
            sender = sender.orEmpty(),
            senderAccount = "",
            bank = if (bank.isNullOrBlank()) "Easypaisa" else bank,
            format = "easypaisa"
        )
    }

    // ---------------- Template C: BankIslami style ----------------
    private fun parseBankIslami(lines: List<MlKitOcrEngine.Line>): Transaction {
        val flat = joinText(lines)
        val flatLower = flat.lowercase()
        val textLines = lines.map { it.text.trim() }.filter { it.isNotEmpty() }

        // From / To blocks (BankIslami layout)
        val (fromAcc, fromName) = scanAccountBlock(lines, "from account")
        val (toAcc,   toName)   = scanAccountBlock(lines, "to account")

        // Amount (allow “pkr 185,500,00” style)
        val amountRaw = Regex("""amount\s+pkr?\s*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
            .find(flatLower)?.groupValues?.getOrNull(1)
            ?: Regex("""\bpkr?\s*([0-9][0-9,\.\s]{0,18}[0-9])""", RegexOption.IGNORE_CASE)
                .find(flatLower)?.groupValues?.getOrNull(1)
        val amount = formatWithCommas((amountRaw ?: "").replace("\\s".toRegex(), ""))

        // Date & time (e.g. 08-08-25 03:29 pm)
        val dt = Regex(
            """\b(\d{2}[-/]\d{2}[-/]\d{2,4})\s+([0-1]?\d:[0-5]\d(?:\s?[ap]m)?)""",
            RegexOption.IGNORE_CASE
        ).find(flatLower)
        val date = dt?.groupValues?.getOrNull(1).orEmpty()
        val timeRaw = dt?.groupValues?.getOrNull(2).orEmpty()
        val time = timeRaw
            .replace(".", ":")
            .trim()
            .replace("\\s+".toRegex(), " ")
            .let { t ->
                if (t.endsWith("am", true) || t.endsWith("pm", true))
                    t.dropLast(2) + t.takeLast(2).uppercase()
                else t
            }

        // Bank
        val bank = if ("bankislami" in flatLower) "BankIslami" else "Bank"

        // TID (often absent on this slip)
        val tid = regexFirst(flat, """\b(TID|Transaction\s*ID)[:=\s]*([A-Za-z0-9\-]{6,})\b""", 2)

        // ---- NEW: robust label-near extraction ----
        // - Transaction Type value is on the NEXT line after the label (e.g., "Raast")
        // - Fee Charges value is on the PREVIOUS line before the label (e.g., "Free") and
        //   the line after the label is "V Success", which we must ignore.
        val txnType = valueNearLabel(textLines, "transaction type", preferAbove = false)
            .uppercase()

        val feeCharges = valueNearLabel(textLines, "fee charges", preferAbove = true)

        return Transaction(
            transactionId   = tid,
            amount          = amount,
            date            = date,
            time            = time,
            receiver        = cleanLabelNoise(toName),
            receiverAccount = cleanLabelNoise(toAcc),
            sender          = cleanLabelNoise(fromName),
            senderAccount   = cleanLabelNoise(fromAcc),
            bank            = bank,
            format          = "bankislami",
            transactionType = txnType,
            feeCharges      = feeCharges
        )
    }

    /**
     * Finds a value that sits near a label in vertical layouts.
     * @param preferAbove true → prefer line ABOVE the label (e.g., "Free" above "Fee Charges")
     *                    false → prefer line BELOW the label (e.g., "Raast" below "Transaction Type")
     */
    private fun valueNearLabel(textLines: List<String>, label: String, preferAbove: Boolean): String {
        val idx = textLines.indexOfFirst { it.contains(label, ignoreCase = true) }
        if (idx == -1) return ""

        fun clean(s: String) = s.trim().replace(Regex("\\s+"), " ")
            .trim('–', '-', ':')
            .trim()

        fun isBadValue(s: String): Boolean {
            val t = s.lowercase()
            if (t.isBlank()) return true
            if (t == label.lowercase()) return true
            // obvious noise/status lines that appear around these labels
            if (t == "v success" || t.contains("success")) return true
            if (t == "transfer completed") return true
            if (t == "status") return true
            if (t == "amount") return true
            if (t == "purpose of payment") return true
            if (t == "transaction type") return true
            if (t == "fee charges") return true
            return false
        }

        // Try preferred side first
        val primary = if (preferAbove) idx - 1 else idx + 1
        if (primary in textLines.indices) {
            val candidate = clean(textLines[primary])
            if (!isBadValue(candidate)) return candidate
        }

        // Fallback to the other side
        val secondary = if (preferAbove) idx + 1 else idx - 1
        if (secondary in textLines.indices) {
            val candidate = clean(textLines[secondary])
            if (!isBadValue(candidate)) return candidate
        }

        return ""
    }    private fun joinText(lines: List<MlKitOcrEngine.Line>) =
        lines.joinToString(" ") { it.text }

    private fun regexFirst(text: String, pat: String, group: Int) =
        Regex(pat, RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(group).orEmpty()
}
// ===== Helpers (keep below the class) =========================================

// Grab amount from the same row as RS/PKR/₨, taking ALL cells to the right
private fun extractAmountFromRows(
    rows: List<com.invoice.smartreceiptscanner.layout.OcrRow>
): String? {
    val currency = listOf("rs", "pkr", "₨")
    for (row in rows) {
        val idx = row.cells.indexOfFirst { c ->
            val t = c.text.lowercase()
            currency.any { t.contains(it) }
        }
        if (idx >= 0) {
            // everything to the right of the currency cell
            val rightText = row.cells.drop(idx + 1).joinToString(" ") { it.text }
            val m = Regex("""([0-9][0-9,\.\s]{0,18}[0-9])""").find(rightText)
            if (m != null) {
                // remove spaces, keep commas; formatting is done next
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
    return noCommas.toLongOrNull()?.let { "%,d".format(it) }
        ?: noCommas.toDoubleOrNull()?.let { String.format("%,.2f", it) }
        ?: raw
}

// --- Helpers for BankIslami parsing -----------------------------------------

private fun isAccountNumber(s: String): Boolean =
    Regex("""\b\d{10,16}\b""").containsMatchIn(s.replace(" ", ""))

private fun cleanLabelNoise(s: String): String {
    val noise = listOf(
        "bankislami", "from account", "to account", "amount", "pkr",
        "transaction date & time", "purpose of payment", "transaction type",
        "fee charges", "status", "transfer completed", "raast", "success"
    )
    var out = s
    noise.forEach { w ->
        out = out.replace(Regex("""\b${Regex.escape(w)}\b""", RegexOption.IGNORE_CASE), "")
    }
    // collapse leftover extra spaces
    return out.replace("\\s+".toRegex(), " ").trim()
}

/** Returns Pair<Account, Name> by scanning label → account → name lines */
private fun scanAccountBlock(lines: List<MlKitOcrEngine.Line>, label: String): Pair<String,String> {
    val idx = lines.indexOfFirst { it.text.equals(label, ignoreCase = true) }
    if (idx < 0) return "" to ""

    // collect next 3–4 lines to find account then the name
    val tail = lines.drop(idx + 1).take(4)

    var acc = ""
    var name = ""
    for (i in tail.indices) {
        val t = tail[i].text.trim()
        if (acc.isEmpty() && isAccountNumber(t)) {
            acc = t.replace(" ", "")
            // try the very next non-empty line as the name
            val next = tail.drop(i + 1).firstOrNull { it.text.isNotBlank() }?.text ?: ""
            name = next
            break
        }
    }

    // fallback if OCR order is name first then account
    if (acc.isEmpty()) {
        val nameLine = tail.firstOrNull { it.text.any { ch -> ch.isLetter() } }?.text ?: ""
        val accLine  = tail.firstOrNull { isAccountNumber(it.text) }?.text ?: ""
        name = nameLine
        acc  = accLine.replace(" ", "")
    }

    return cleanLabelNoise(acc) to cleanLabelNoise(name)
}