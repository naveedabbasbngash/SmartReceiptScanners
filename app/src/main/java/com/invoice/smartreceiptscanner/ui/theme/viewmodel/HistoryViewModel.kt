package com.invoice.smartreceiptscanner.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.invoice.smartreceiptscanner.data.db.AppDatabase
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.repository.ReceiptRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.*

class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    private val db = Room.databaseBuilder(
        app, AppDatabase::class.java, "receipts_db"
    ).fallbackToDestructiveMigration().build()

    private val repository = ReceiptRepository(db.receiptDao())

    private var loadJob: Job? = null

    private val _receipts = kotlinx.coroutines.flow.MutableStateFlow<List<ReceiptEntity>>(emptyList())
    val receipts: kotlinx.coroutines.flow.StateFlow<List<ReceiptEntity>> = _receipts

    // ---------- Helpers ----------
    private fun logResults(tag: String, list: List<ReceiptEntity>) {
        Log.d("HistoryVM", "$tag → ${list.size} items")
        list.take(5).forEachIndexed { i, r ->
            Log.d(
                "HistoryVM",
                "[$i] TID=${r.tid}, Amt=${r.amount}, Date=${r.date}, Time=${r.time}, Bank=${r.bank}, Provider=${r.providerTag}, NormBank=${r.normalizedBank}"
            )
        }
    }

    private fun collect(tag: String, flow: Flow<List<ReceiptEntity>>) {
        loadJob?.cancel()
        Log.d("HistoryVM", "⏹ Cancelling previous load…")
        loadJob = viewModelScope.launch {
            Log.d("HistoryVM", "▶️  Start load: $tag")
            flow.collectLatest { list ->
                Log.d("HistoryVM", "…loading: $tag")
                logResults("✅ $tag", list)
                if (list.isEmpty()) {
                    Log.w("HistoryVM", "⚠️  $tag returned 0 items")
                }
                _receipts.value = list
            }
        }
    }

    // ---------- Loads / Filters (unchanged) ----------
    fun loadAllReceipts() = collect("All Payments", repository.getReceipts())

    fun loadEasyPaisa() = collect("EasyPaisa Payments", repository.getEasyPaisaPayments())

    fun loadJazzCash() = collect("JazzCash Payments", repository.getJazzCashPayments())

    /** Flexible: load by provider tag directly, e.g. "EASYPAISA" or "JAZZCASH" */
    fun loadByProvider(providerTag: String) =
        collect("By Provider=$providerTag", repository.getByProvider(providerTag))

    /** Optional: load by normalized bank name (if you want to use normalizedBank) */
    fun loadByNormalizedBank(norm: String) =
        collect("By NormalizedBank=$norm", repository.getByNormalizedBank(norm))

    fun getPaymentsToAccount(account: String) =
        collect("To Account=$account", repository.getPaymentsToAccount(account))

    fun getPaymentsFromAccount(account: String) =
        collect("From Account=$account", repository.getPaymentsFromAccount(account))

    fun getPaymentsToReceiver(name: String) =
        collect("To Receiver=$name", repository.getPaymentsToReceiver(name))

    fun getPaymentsFromSender(name: String) =
        collect("From Sender=$name", repository.getPaymentsFromSender(name))

    fun getPaymentsBetweenDates(startDate: String, endDate: String) =
        collect("Between $startDate–$endDate", repository.getPaymentsBetweenDates(startDate, endDate))
    fun getPaymentsByBank(bankName: String) =
        collect("By Bank LIKE $bankName", repository.getPaymentsByBank(bankName))

    fun getPaymentsByAmountRange(min: Double, max: Double) =
        collect("By Amount $min..$max", repository.getPaymentsByAmountRange(min, max))

    fun searchReceipts(query: String) =
        collect("Search '$query'", repository.search(query))

    fun getByProvider(provider: String) {
        collect("By Provider=$provider", repository.getByProvider(provider))
    }

    fun getByNormalizedBank(norm: String) {
        collect("By NormalizedBank=$norm", repository.getByNormalizedBank(norm))
    }

    // ---------- Smart single‑date filter (handles mixed formats) ----------
    /**
     * Replaces the strict =date query with a smart in-memory filter that tries common date formats:
     * - ISO:            2025-07-28
     * - DMY slashes:    28/07/2025
     * - Month short:    Jul 28, 2025
     * - Month long:     July 28, 2025
     *
     * It pulls from getReceipts() so DAO stays unchanged.
     */
    fun getPaymentsByDate(dateInput: String) {
        Log.d("HistoryVM", "📅 Filter by single date (smart): '$dateInput'")
        val variants = buildDateVariants(dateInput)
        Log.d("HistoryVM", "📅 Date variants tried: $variants")

        loadJob?.cancel()
        Log.d("HistoryVM", "⏹ Cancelling previous load…")
        loadJob = viewModelScope.launch {
            Log.d("HistoryVM", "▶️  Start load: By Date (smart) = $dateInput")
            repository.getReceipts().collectLatest { all ->
                // Case-insensitive match if the stored date contains/equals any variant
                val filtered = all.filter { r ->
                    val stored = (r.date ?: "").trim()
                    variants.any { v ->
                        stored.equals(v, ignoreCase = true) || stored.contains(v, ignoreCase = true)
                    }
                }
                Log.d("HistoryVM", "…loading: By Date (smart) '$dateInput'")
                logResults("✅ By Date (smart) '$dateInput'", filtered)
                if (filtered.isEmpty()) {
                    Log.w("HistoryVM", "⚠️  No matches for '$dateInput' (variants=$variants)")
                    // Debug the first few stored dates to inspect formatting in DB
                    all.take(10).forEachIndexed { i, r ->
                        Log.d("HistoryVM", "   [dbg stored date $i] '${r.date}'")
                    }
                }
                _receipts.value = filtered
            }
        }
    }

    // ---------- Date utils ----------
    private val parsePatterns = listOf(
        "yyyy-MM-dd",
        "dd/MM/yyyy",
        "d/M/yyyy",
        "MMM d, yyyy",
        "MMMM d, yyyy"
    )

    private fun tryParse(input: String): Date? {
        val trimmed = input.trim()
        for (p in parsePatterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US)
                sdf.isLenient = false
                return sdf.parse(trimmed)
            } catch (_: ParseException) {}
        }
        return null
    }

    private fun buildDateVariants(input: String): Set<String> {
        val variants = mutableSetOf<String>()

        // Raw & simple swaps
        val raw = input.trim()
        variants += raw
        variants += raw.replace("-", "/")
        variants += raw.replace("/", "-")
        variants += raw.replace(",", "").replace("  ", " ")

        // Try parsing to canonical Date, then format into our known outputs
        val parsed = tryParse(raw)
        if (parsed != null) {
            variants += SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)      // ISO
            variants += SimpleDateFormat("dd/MM/yyyy", Locale.US).format(parsed)      // DMY slash
            variants += SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)     // Jul 28, 2025
            variants += SimpleDateFormat("MMMM d, yyyy", Locale.US).format(parsed)    // July 28, 2025
        }

        // Squash extra spaces and ensure uniqueness
        return variants.map { it.trim().replace(Regex("\\s+"), " ") }.toSet()
    }


    // ---- Suggestions state ----
    private val _suggestions = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())
    val suggestions: kotlinx.coroutines.flow.StateFlow<List<String>> = _suggestions

    /** Build suggestions from current DB based on the user's prefix. */
    fun updateSuggestions(prefix: String) {
        if (prefix.length < 2) { // only start suggesting after 2 chars
            _suggestions.value = emptyList()
            return
        }
        loadJob?.cancel() // don't fight with main loads; suggestions are lightweight
        loadJob = viewModelScope.launch {
            // Reuse your broad search; then distill unique strings for chips
            repository.search(prefix).collectLatest { list ->
                val lower = prefix.lowercase()
                val bag = linkedSetOf<String>()

                list.forEach { r ->
                    // pick from common fields
                    if (r.receiver.isNotBlank()) bag += r.receiver
                    if (r.sender.isNotBlank()) bag += r.sender
                    if (r.receiverAcc.isNotBlank()) bag += r.receiverAcc
                    if (r.senderAcc.isNotBlank()) bag += r.senderAcc
                    if (r.normalizedBank.isNotBlank()) bag += r.normalizedBank
                    if (r.bank.isNotBlank()) bag += r.bank
                    if (r.tid.isNotBlank()) bag += r.tid
                }

                val filtered = bag
                    .asSequence()
                    .filter { it.contains(lower, ignoreCase = true) }
                    .filter { it.isNotBlank() }
                    .take(8) // cap visible suggestions
                    .toList()

                Log.d("HistoryVM", "🔎 Suggestions for '$prefix' → $filtered")
                _suggestions.value = filtered
            }
        }
    }

    /** Call when dialog closes or field cleared. */
    fun clearSuggestions() {
        _suggestions.value = emptyList()
    }

    // HistoryViewModel.kt
    fun deleteReceipt(tid: String) {
        viewModelScope.launch {
            val ok = repository.deleteByTid(tid)
            Log.d("HistoryVM", if (ok) "🗑️ Deleted TID=$tid" else "⚠️ Failed to delete TID=$tid")
            // You don’t need to manually reload: your Flow list will auto-update.
        }
    }
}