package com.invoice.smartreceiptscanner.ui.theme.viewmodel

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.invoice.smartreceiptscanner.data.db.AppDatabase
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.domain.model.Transaction
import com.invoice.smartreceiptscanner.repository.ReceiptRepository
import kotlinx.coroutines.launch

class ReceiptViewModel(app: Application) : AndroidViewModel(app) {

    private val db = Room.databaseBuilder(
        app, AppDatabase::class.java, "receipts_db"
    ).fallbackToDestructiveMigration().build()

    private val repository = ReceiptRepository(db.receiptDao())

    // -------- UI State (now EDITABLE) --------
    var tid by mutableStateOf("")
    var amount by mutableStateOf("")
    var date by mutableStateOf("")
    var time by mutableStateOf("")
    var bank by mutableStateOf("")
    var sender by mutableStateOf("")
    var senderAcc by mutableStateOf("")
    var receiver by mutableStateOf("")
    var receiverAcc by mutableStateOf("")

    // Provider/normalized bank (used by filters)
    var providerTag by mutableStateOf("UNKNOWN")
    var normalizedBank by mutableStateOf("")

    // 🔹 New optional BankIslami extras (UI-only)
    var transactionType by mutableStateOf("")   // e.g., "RAAST"
    var feeCharges by mutableStateOf("")        // e.g., "Free"

    fun clear() {
        tid = ""; amount = ""; date = ""; time = ""
        bank = ""; sender = ""; senderAcc = ""
        receiver = ""; receiverAcc = ""
        providerTag = "UNKNOWN"
        normalizedBank = ""
        transactionType = ""
        feeCharges = ""
    }

    /**
     * Fill UI from parsed Transaction.
     * Optionally pass providerOverride detected from OCR AND BankIslami extras.
     */
    fun fillFromTransaction(
        tx: Transaction,
        providerOverride: String? = null,
        transactionType: String? = null,
        feeCharges: String? = null
    ) {
        // If OCR mis-parsed amount as TID-like digits, blank it
        val looksLikeTid = tx.amount.length in 8..12 && tx.amount.all { it.isDigit() }
        val fixedAmount = if (looksLikeTid) "" else tx.amount

        tid = tx.transactionId
        amount = fixedAmount
        date = tx.date
        time = tx.time
        bank = tx.bank
        sender = tx.sender
        senderAcc = tx.senderAccount
        receiver = tx.receiver
        receiverAcc = tx.receiverAccount

        // ✅ Always fill extras from either function params or Transaction model
        this.transactionType = transactionType ?: tx.transactionType ?: ""
        this.feeCharges = feeCharges ?: tx.feeCharges ?: ""

        // Decide provider: OCR override > tx.format > bank name
        val decidedProvider = when {
            !providerOverride.isNullOrBlank() -> providerOverride
            tx.format.equals("jazzcash", true) -> "JAZZCASH"
            tx.format.equals("easypaisa", true) -> "EASYPAISA"
            tx.format.equals("bankislami", true) -> "BANKISLAMI"
            bank.contains("jazz", true) || bank.contains("mobilink", true) -> "JAZZCASH"
            bank.contains("easypaisa", true) || bank.contains("telenor", true) -> "EASYPAISA"
            bank.contains("islami", true) -> "BANKISLAMI"
            else -> "UNKNOWN"
        }
        setDerivedProvider(decidedProvider)

        // Normalize bank for stable filtering (now recognizes BankIslami)
        normalizedBank = normalizeBankName(bank)
    }
    /** Allow explicit provider set (now supports BANKISLAMI too). */
    fun setDerivedProvider(provider: String) {
        providerTag = when {
            provider.equals("JAZZCASH", true) -> "JAZZCASH"
            provider.equals("EASYPAISA", true) -> "EASYPAISA"
            provider.equals("BANKISLAMI", true) -> "BANKISLAMI"
            else -> "UNKNOWN"
        }
    }

    /** Collapse variant bank strings to a consistent label. */
    private fun normalizeBankName(raw: String): String {
        val s = raw.trim().lowercase()
        return when {
            s.contains("jazzcash") -> "JazzCash"
            s.contains("mobilink") -> "JazzCash" // Mobilink MF Bank slips
            s.contains("easypaisa") -> "Easypaisa"
            s.contains("telenor microfinance bank") || s.contains("tmfb") -> "Easypaisa"
            s.contains("islami") -> "BankIslami"
            else -> raw.trim()
        }
    }

    fun saveReceipt(onResult: (Boolean) -> Unit) {
        if (tid.isBlank()) {
            Log.e("ReceiptSave", "TID is blank. Cannot save.")
            onResult(false); return
        }
        viewModelScope.launch {
            try {
                val receipt = ReceiptEntity(
                    tid = tid,
                    amount = amount,
                    date = date,
                    time = time,
                    bank = bank,
                    sender = sender,
                    senderAcc = senderAcc,
                    receiver = receiver,
                    receiverAcc = receiverAcc,
                    providerTag = providerTag,
                    normalizedBank = normalizedBank
                )
                val success = repository.saveReceipt(receipt)
                onResult(success)
            } catch (e: Exception) {
                Log.e("ReceiptSave", "Error saving receipt: ${e.message}", e)
                onResult(false)
            }
        }
    }

    /** Optional helper if you want to copy state into another VM before save. */
    fun copyFrom(other: ReceiptViewModel) {
        tid = other.tid
        amount = other.amount
        date = other.date
        time = other.time
        bank = other.bank
        sender = other.sender
        senderAcc = other.senderAcc
        receiver = other.receiver
        receiverAcc = other.receiverAcc
        providerTag = other.providerTag
        normalizedBank = other.normalizedBank
        transactionType = other.transactionType
        feeCharges = other.feeCharges
    }

    // Existing filters (unchanged)
    fun getEasyPaisaPayments() = repository.getEasyPaisaPayments()
    fun getJazzCashPayments() = repository.getJazzCashPayments()
    fun getPaymentsToAccount(account: String) = repository.getPaymentsToAccount(account)
    fun getPaymentsFromAccount(account: String) = repository.getPaymentsFromAccount(account)
    fun getPaymentsToReceiver(name: String) = repository.getPaymentsToReceiver(name)
    fun getPaymentsFromSender(name: String) = repository.getPaymentsFromSender(name)
    fun getPaymentsBetweenDates(startDate: String, endDate: String) =
        repository.getPaymentsBetweenDates(startDate, endDate)
    fun getPaymentsByDate(date: String) = repository.getPaymentsByDate(date)
    fun getPaymentsByBank(bankName: String) = repository.getPaymentsByBank(bankName)
    fun getPaymentsByAmountRange(min: Double, max: Double) = repository.getPaymentsByAmountRange(min, max)

    fun getByProvider(provider: String) = repository.getByProvider(provider)
    fun getByNormalizedBank(norm: String) = repository.getByNormalizedBank(norm)

    fun setProviderAndBank(provider: String, bankRaw: String) {
        setDerivedProvider(provider)
        normalizedBank = normalizeBankName(bankRaw)
        bank = bankRaw
    }
}