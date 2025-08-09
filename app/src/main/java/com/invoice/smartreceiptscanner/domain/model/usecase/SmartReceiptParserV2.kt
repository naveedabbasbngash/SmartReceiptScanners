package com.invoice.smartreceiptscanner.domain.usecase

import android.util.Log
import com.invoice.smartreceiptscanner.domain.model.Transaction

class SmartReceiptParserV2(
    private val logger: (String) -> Unit = { Log.d("SmartReceiptParser", it) }
) {
    // ========== Public API ==========
    sealed class ParseResult {
        data class Success(val transaction: Transaction) : ParseResult()
        data class PartialSuccess(val transaction: Transaction, val missingFields: List<String>) : ParseResult()
        data class Failure(val error: String) : ParseResult()
    }

    /** CALL THIS ONE from MainActivity */
    fun parseLines(linesIn: List<String>): ParseResult = try {
        logger("🔎 V2: parseLines() called with size=${linesIn.size}")
        val lines = normalize(linesIn)
        logger("🔍 V2: Parsing ${lines.size} lines")
        val joined = lines.joinToString("\n")

        val tid = extractTid(lines, joined)
        val (date, time) = extractDateTime(joined)
        val amount = extractAmount(joined, tid)
        val bank = detectBank(lines)
        val p = extractParties(lines, tid)

        val tx = Transaction(
            transactionId = tid,
            amount = amount,
            date = date,
            time = time,
            receiver = p.receiver.orEmpty(),
            receiverAccount = p.receiverAcc.orEmpty(),
            sender = p.sender.orEmpty(),
            senderAccount = p.senderAcc.orEmpty(),
            bank = bank,
            format = when {
                bank.equals("JazzCash", true) -> "jazzcash"
                bank.equals("Easypaisa", true) -> "easypaisa"
                else -> "generic"
            }
        ).also { logParsed(it) }

        val missing = mutableListOf<String>().apply {
            if (tx.transactionId.isBlank()) add("Transaction ID")
            if (tx.amount.isBlank()) add("Amount")
            if (tx.date.isBlank()) add("Date")
        }

        when {
            missing.isEmpty() -> ParseResult.Success(tx)
            missing.size < 3 -> ParseResult.PartialSuccess(tx, missing)
            else -> ParseResult.Failure("Critical fields missing: ${missing.joinToString()}")
        }
    } catch (e: Exception) {
        ParseResult.Failure("Parsing failed: ${e.message}")
    }

    // ========== Regex & helpers ==========
    private val tidRegex = Regex("""\bTID[:=\s]*([0-9]{8,12})\b""", RegexOption.IGNORE_CASE)
    private val amountRegex = Regex("""\b(?:rs|pkr|₨)[\s.:_-]*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\b""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex("""\b(\d{1,2}[-/]\d{1,2}[-/]\d{4}|[A-Za-z]{3,9}\s+\d{1,2},\s*\d{4})\b""")
    private val timeRegex = Regex("""\b([0-1]?\d|2[0-3]):[0-5]\d(?:\s?[APap][mM])?\b""")
    private val accountRegex = Regex("""\b\d{8,15}\b""")
    private val likelyNameRegex = Regex("""^(?=.{3,40}$)(?!.*\d)[A-Za-z][A-Za-z .'-]+$""")
    private val nonNameKeywords = listOf(
        "transaction successful", "purpose of payment", "add to favourite",
        "securely paid", "share", "fee", "charge", "rs", "pkr",
        "bank name", "from", "from acc", "to", "to acc", "tid", "on "
    )
    private val bankWords = listOf(
        "jazzcash", "mobilinkbank", "mobilink bank", "easypaisa",
        "easypaisa bank limited", "telenor microfinance", "hbl", "habib bank", "ubl"
    )

    // Pakistani mobile number (11 digits starting with 03…)
    private val phoneRegex = Regex("""\b03\d{9}\b""")

    private fun firstAccountForward(
        lines: List<String>,
        startIndex: Int,
        look: Int = 15,
        allowPhone: Boolean
    ): String? {
        for (j in (startIndex + 1)..(startIndex + look)) {
            val v = lines.getOrNull(j) ?: break
            val acc = accountRegex.find(v)?.value
            if (acc != null) {
                // TID must be excluded always
                if (acc == "") continue
                // If phones not allowed here, skip them
                if (!allowPhone && phoneRegex.matches(acc)) continue
                return acc
            }
        }
        return null
    }

    private fun normalize(lines: List<String>) =
        lines.mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() } }

    private fun extractTid(lines: List<String>, joined: String): String {
        tidRegex.find(joined)?.groupValues?.getOrNull(1)?.let {
            logger("✅ TID (labeled): $it"); return it
        }
        lines.forEachIndexed { i, s ->
            if (s.equals("tid", true)) {
                val next = lines.getOrNull(i + 1)?.trim().orEmpty()
                if (next.matches(Regex("""\d{8,12}"""))) {
                    logger("✅ TID (next line): $next"); return next
                }
            }
        }
        logger("❌ TID not found"); return ""
    }

    private fun extractAmount(joined: String, tid: String): String {
        amountRegex.find(joined)?.groupValues?.getOrNull(1)?.let { raw ->
            val clean = raw.replace(",", "")
            if (clean != tid && !(clean.length in 8..12 && clean.all { it.isDigit() })) {
                logger("✅ Amount: $clean"); return clean
            }
        }
        val candidates = Regex("""\b\d{1,6}(?:\.\d{1,2})?\b""")
            .findAll(joined).map { it.value }
            .filter { it != tid }
            .sortedByDescending { it.length }
            .toList()
        val picked = candidates.firstOrNull().orEmpty()
        if (picked.isNotBlank()) logger("⚠️ Amount fallback: $picked") else logger("❌ Amount not found")
        return picked
    }

    private fun extractDateTime(joined: String): Pair<String, String> {
        val date = dateRegex.find(joined)?.value.orEmpty()
        val time = timeRegex.find(joined)?.value.orEmpty()
        if (date.isNotBlank()) logger("✅ Date: $date") else logger("❌ Date not found")
        if (time.isNotBlank()) logger("✅ Time: $time") else logger("❌ Time not found")
        return date to time
    }

    private fun detectBank(lines: List<String>): String {
        var labelPick: String? = null
        lines.forEachIndexed { i, s ->
            if (s.contains("bank name", true)) {
                val next = lines.drop(i + 1).firstOrNull { t ->
                    t.isNotBlank() && !t.matches(Regex("""[\d\s:./-]+""")) && !t.contains("TID", true)
                }?.lowercase()
                if (!next.isNullOrBlank()) labelPick = next
            }
        }

        val flat = lines.joinToString(" ").lowercase()
        val scores = mutableMapOf(
            "JazzCash" to 0, "Easypaisa" to 0, "Mobilink Bank" to 0, "HBL" to 0, "UBL" to 0
        )
        fun bump(name: String, w: Int) { scores[name] = (scores[name] ?: 0) + w }

        labelPick?.let { l ->
            if (l.contains("jazzcash")) bump("JazzCash", 4)
            if (l.contains("easypaisa")) bump("Easypaisa", 4)
            if (l.contains("mobilink")) bump("Mobilink Bank", 3)
            if (l.contains("hbl") || l.contains("habib bank")) bump("HBL", 3)
            if (l.contains("ubl")) bump("UBL", 3)
        }
        if (flat.contains("jazzcash")) bump("JazzCash", 3)
        if (flat.contains("easypaisa")) bump("Easypaisa", 3)
        if (flat.contains("mobilinkbank") || flat.contains("mobilink bank")) bump("Mobilink Bank", 1)
        if (flat.contains("telenor microfinance")) bump("Easypaisa", 2)
        if (flat.contains("habib bank")) bump("HBL", 1)
        if (flat.contains("hbl")) bump("HBL", 1)
        if (flat.contains("ubl")) bump("UBL", 1)

        val best = scores.maxByOrNull { it.value }
        if (best == null || best.value == 0) { logger("❌ Bank unknown"); return "Unknown Bank" }
        if (scores["Easypaisa"] == best.value) return "Easypaisa"
        if (scores["JazzCash"] == best.value) return "JazzCash"
        if (scores["Mobilink Bank"] == best.value) return "Mobilink Bank"
        if (scores["HBL"] == best.value) return "HBL"
        if (scores["UBL"] == best.value) return "UBL"
        return best.key
    }

    private data class Parties(
        val sender: String?, val senderAcc: String?,
        val receiver: String?, val receiverAcc: String?
    )

    private fun isName(s: String?): Boolean {
        if (s.isNullOrBlank()) return false
        val raw = s.trim()
        val t = raw.lowercase()
        if (nonNameKeywords.any { t.contains(it) }) return false
        if (bankWords.any { t.contains(it) }) return false     // exclude bank/product words
        if (phoneRegex.containsMatchIn(raw)) return false      // exclude pure phone
        return likelyNameRegex.matches(raw)
    }

    // Wider lookahead (8 lines) to find names/accounts after labels
    private fun extractParties(lines: List<String>, tid: String): Parties {
        var sender: String? = null
        var senderAcc: String? = null
        var receiver: String? = null
        var receiverAcc: String? = null

        fun isNameLocal(s: String?): Boolean = isName(s) // reuse stricter isName

        fun firstNameForward(start: Int, look: Int = 15): String? {
            for (j in (start + 1)..(start + look)) {
                val v = lines.getOrNull(j) ?: break
                if (isNameLocal(v)) return v.trim()
            }
            return null
        }

        // Find label indices
        val toIdx = lines.indexOfFirst { it.equals("to", true) }
        val toAccIdx = lines.indexOfFirst { it.startsWith("to acc", true) }
        val fromIdx = lines.indexOfFirst { it.equals("from", true) }
        val fromAccIdx = lines.indexOfFirst { it.startsWith("from acc", true) }

        // ---- Label-first mapping ----
        // TO → Receiver (allow phone for To Acc#)
        if (toIdx >= 0) {
            receiver = receiver ?: firstNameForward(toIdx)
            receiverAcc = receiverAcc ?: firstAccountForward(lines, if (toAccIdx >= 0) toAccIdx else toIdx, allowPhone = true)
        }

        // FROM → Sender (do NOT allow phone for From Acc#)
        if (fromIdx >= 0) {
            sender = sender ?: firstNameForward(fromIdx)
            senderAcc = senderAcc ?: firstAccountForward(lines, if (fromAccIdx >= 0) fromAccIdx else fromIdx, allowPhone = false)
        }

        // ---- Fallbacks if missing ----
        if (receiver.isNullOrBlank() || sender.isNullOrBlank()) {
            val names = lines.filter { isNameLocal(it) }
            if (receiver.isNullOrBlank()) receiver = names.getOrNull(0)
            if (sender.isNullOrBlank()) sender = names.getOrNull(1)
        }

        if (receiverAcc.isNullOrBlank() || senderAcc.isNullOrBlank()) {
            val accounts = lines.mapNotNull {
                val acc = accountRegex.find(it)?.value
                acc?.takeIf { a -> a != tid }
            }.distinct()
            if (receiverAcc.isNullOrBlank()) {
                // Prefer a phone first for receiver if present
                val phone = accounts.firstOrNull { phoneRegex.matches(it) }
                receiverAcc = phone ?: accounts.firstOrNull()
            }
            if (senderAcc.isNullOrBlank()) {
                // Prefer a non-phone for sender
                senderAcc = accounts.firstOrNull { !phoneRegex.matches(it) }
            }
        }

        // Avoid identical names
        if (!sender.isNullOrBlank() && sender.equals(receiver, true)) receiver = null

        logger("From: ${sender ?: "-"} (${senderAcc ?: "-"}) | To: ${receiver ?: "-"} (${receiverAcc ?: "-"})")
        return Parties(sender, senderAcc, receiver, receiverAcc)
    }

    private fun logParsed(t: Transaction) {
        logger(
            """
            🎯 PARSED:
            TID: ${t.transactionId}
            Amount: ${t.amount}
            Date/Time: ${t.date} ${t.time}
            Bank: ${t.bank}
            From: ${t.sender} (${t.senderAccount})
            To: ${t.receiver} (${t.receiverAccount})
            """.trimIndent()
        )
    }
}
