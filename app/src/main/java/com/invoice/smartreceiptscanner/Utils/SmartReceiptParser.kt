package com.invoice.smartreceiptscanner.domain.usecase

import android.util.Log
import com.invoice.smartreceiptscanner.domain.model.Transaction

class SmartReceiptParser(
    private val logger: (String) -> Unit = { Log.d("SmartReceiptParser", it) }
) {
    // ----- Result types -----
    sealed class ParseResult {
        data class Success(val transaction: Transaction) : ParseResult()
        data class PartialSuccess(val transaction: Transaction, val missingFields: List<String>) : ParseResult()
        data class Failure(val error: String) : ParseResult()
    }

    // ----- Regexes (compiled once) -----
    private val tidRegex = Regex("""\bTID[:=\s]*([0-9]{8,12})\b""", RegexOption.IGNORE_CASE)
    private val amountRegex = Regex("""\b(?:rs|pkr|₨)[\s.:_-]*([0-9]{1,3}(?:,[0-9]{3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)\b""", RegexOption.IGNORE_CASE)
    private val dateRegex = Regex("""\b(\d{1,2}[-/]\d{1,2}[-/]\d{4}|[A-Za-z]{3,9}\s+\d{1,2},\s*\d{4})\b""")
    private val timeRegex = Regex("""\b([0-1]?\d|2[0-3]):[0-5]\d(?:\s?[APap][mM])?\b""")
    private val accountRegex = Regex("""\b\d{8,15}\b""")
    // allow names like "MUHAMMAD IQBAL", "Sher Muhammad", "M. Iqbal"
// Names: allow mixed case, dots, apostrophes; min 2 letters total
    private val likelyNameRegex = Regex("""^(?=.{3,40}$)(?!.*\d)[A-Za-z][A-Za-z .'-]+$""")
    private val nonNameKeywords = listOf(
        "transaction successful", "purpose of payment", "add to favourite",
        "securely paid", "share", "fee", "charge", "rs", "pkr",
        "bank name", "from", "from acc", "to", "to acc", "tid", "on "
    )

    // Canonical bank mapping
    private val bankMap = listOf(
        "jazzcash" to "JazzCash",
        "mobilink" to "Mobilink Bank",
        "mobilinkbank" to "Mobilink Bank",
        "easypaisa" to "Easypaisa",
        "easypaisa bank limited" to "Easypaisa",
        "telenor microfinance" to "Easypaisa",
        "hbl" to "HBL",
        "habib bank" to "HBL",
        "ubl" to "UBL"
    )

    // Public entry
    fun parseSafely(linesIn: String): ParseResult = try {
        val lines = normalize(listOf(linesIn))
        logger("🔍 Parsing ${lines.size} lines")
        val joined = lines.joinToString("\n")

        val tid = extractTid(lines, joined)
        val (date, time) = extractDateTime(joined)
        val amount = extractAmount(joined, tid)
        val bank = detectBank(lines)

        val (sender, senderAcc, receiver, receiverAcc) = extractParties(lines, tid)

        val tx = Transaction(
            transactionId = tid,
            amount = amount,
            date = date,
            time = time,
            receiver = receiver.orEmpty(),
            receiverAccount = receiverAcc.orEmpty(),
            sender = sender.orEmpty(),
            senderAccount = senderAcc.orEmpty(),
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

    // ----- Helpers -----

    private fun normalize(lines: List<String>): List<String> =
        lines.mapNotNull { it.trim().takeIf { s -> s.isNotEmpty() } }

    private fun extractTid(lines: List<String>, joined: String): String {
        // Prefer labeled TID
        tidRegex.find(joined)?.groupValues?.getOrNull(1)?.let {
            logger("✅ TID (labeled): $it")
            return it
        }
        // Sometimes TID is on the next line after a label "TID" without colon
        lines.forEachIndexed { i, s ->
            if (s.equals("tid", true)) {
                val next = lines.getOrNull(i + 1)?.trim().orEmpty()
                if (next.matches(Regex("""\d{8,12}"""))) {
                    logger("✅ TID (next line): $next")
                    return next
                }
            }
        }
        logger("❌ TID not found")
        return ""
    }

    private fun extractAmount(joined: String, tid: String): String {
        amountRegex.find(joined)?.groupValues?.getOrNull(1)?.let { raw ->
            val clean = raw.replace(",", "")
            if (clean != tid && !(clean.length in 8..12 && clean.all { it.isDigit() })) {
                logger("✅ Amount: $clean")
                return clean
            }
        }
        // Fallback: choose the largest plausible money-like number not equal to TID
        val candidates = Regex("""\b\d{1,6}(?:\.\d{1,2})?\b""")
            .findAll(joined)
            .map { it.value }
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

    // Replace the entire detectBank(...) with this version
    private fun detectBank(lines: List<String>): String {
        // 1) If an explicit "Bank Name" label exists, prefer it with a higher weight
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

        // 2) Score keywords. Prioritize product brands > owner banks.
        //    Higher score = more likely.
        val scores = mutableMapOf(
            "JazzCash" to 0,
            "Easypaisa" to 0,
            "Mobilink Bank" to 0,
            "HBL" to 0,
            "UBL" to 0
        )

        fun bumpBank(name: String, w: Int) { scores[name] = (scores[name] ?: 0) + w }

        // Label pick gets extra weight
        labelPick?.let { l ->
            if (l.contains("jazzcash")) bumpBank("JazzCash", 4)
            if (l.contains("easypaisa")) bumpBank("Easypaisa", 4)
            if (l.contains("mobilink")) bumpBank("Mobilink Bank", 3) // owner name, slightly less
            if (l.contains("hbl") || l.contains("habib bank")) bumpBank("HBL", 3)
            if (l.contains("ubl")) bumpBank("UBL", 3)
        }

        // Keyword scan (whole text)
        if (flat.contains("jazzcash")) bumpBank("JazzCash", 3)
        if (flat.contains("easypaisa")) bumpBank("Easypaisa", 3)
        if (flat.contains("mobilinkbank") || flat.contains("mobilink bank")) bumpBank("Mobilink Bank", 1)
        if (flat.contains("telenor microfinance")) bumpBank("Easypaisa", 2) // owner → product
        if (flat.contains("habib bank")) bumpBank("HBL", 1)
        if (flat.contains("hbl")) bumpBank("HBL", 1)
        if (flat.contains("ubl")) bumpBank("UBL", 1)

        // Pick highest score; tie-break: JazzCash/Easypaisa > owner names
        val best = scores.maxByOrNull { it.value } ?: return "Unknown Bank"
        if (best.value == 0) return "Unknown Bank"

        // Tie-break: if product present at all, prefer it
        if (scores["Easypaisa"] == best.value) return "Easypaisa"
        if (scores["JazzCash"] == best.value) return "JazzCash"
        if (scores["Mobilink Bank"] == best.value) return "Mobilink Bank"
        if (scores["HBL"] == best.value) return "HBL"
        if (scores["UBL"] == best.value) return "UBL"
        return best.key
    }

    private fun canonicalBank(textLower: String): String {
        for ((k, v) in bankMap) if (textLower.contains(k)) return v
        return "Unknown Bank"
    }

    private data class Parties(
        val sender: String?, val senderAcc: String?,
        val receiver: String?, val receiverAcc: String?
    )

    // REPLACE your existing extractParties(...) with this version
    private fun extractParties(lines: List<String>, tid: String): Parties {
        var sender: String? = null
        var senderAcc: String? = null
        var receiver: String? = null
        var receiverAcc: String? = null

        fun isName(s: String?): Boolean {
            if (s.isNullOrBlank()) return false
            val t = s.trim().lowercase()
            if (nonNameKeywords.any { t.contains(it) }) return false
            return likelyNameRegex.matches(s.trim())
        }

        fun firstNameForward(startExclusive: Int, maxLookahead: Int = 8): String? {
            for (j in (startExclusive + 1)..(startExclusive + maxLookahead)) {
                val v = lines.getOrNull(j) ?: break
                if (isName(v)) return v.trim()
            }
            return null
        }

        fun firstAccountForward(startExclusive: Int, maxLookahead: Int = 8): String? {
            for (j in (startExclusive + 1)..(startExclusive + maxLookahead)) {
                val v = lines.getOrNull(j) ?: break
                val acc = accountRegex.find(v)?.value
                if (acc != null && acc != tid) return acc
            }
            return null
        }

        // 1) Try label-guided windows
        lines.forEachIndexed { i, s ->
            val t = s.trim()
            when {
                t.equals("from", true) -> {
                    sender = sender ?: firstNameForward(i)
                    // If "From Acc#" appears later, that will set account; else try generic
                    senderAcc = senderAcc ?: firstAccountForward(i)
                }
                t.startsWith("from acc", true) -> {
                    senderAcc = senderAcc ?: firstAccountForward(i)
                    // Sometimes name is after account too
                    sender = sender ?: firstNameForward(i)
                }
                t.equals("to", true) -> {
                    receiver = receiver ?: firstNameForward(i)
                    receiverAcc = receiverAcc ?: firstAccountForward(i)
                }
                t.startsWith("to acc", true) -> {
                    receiverAcc = receiverAcc ?: firstAccountForward(i)
                    receiver = receiver ?: firstNameForward(i)
                }
            }
        }

        // 2) Fallback if still missing: take the first two good names + accounts in order
        if (sender == null || receiver == null) {
            val names = lines.filter { isName(it) }
            if (receiver == null) receiver = names.getOrNull(0)
            if (sender == null) sender = names.getOrNull(1)
        }
        if (receiverAcc == null || senderAcc == null) {
            val accounts = lines.mapNotNull { accountRegex.find(it)?.value }.filter { it != tid }.distinct()
            if (receiverAcc == null) receiverAcc = accounts.getOrNull(0)
            if (senderAcc == null) senderAcc = accounts.getOrNull(1)
        }

        // 3) If sender/receiver ended up identical, blank receiver to avoid duplication
        if (!sender.isNullOrBlank() && sender.equals(receiver, true)) {
            receiver = null
        }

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
