package com.invoice.smartreceiptscanner.viewmodel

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
    ).fallbackToDestructiveMigration() // 🚀 wipe old DB on schema change

        .build()

    private val repository = ReceiptRepository(db.receiptDao())

    var tid by mutableStateOf("")
        private set
    var amount by mutableStateOf("")
        private set
    var date by mutableStateOf("")
        private set
    var time by mutableStateOf("")
        private set
    var bank by mutableStateOf("")
        private set
    var sender by mutableStateOf("")
        private set
    var senderAcc by mutableStateOf("")
        private set
    var receiver by mutableStateOf("")
        private set
    var receiverAcc by mutableStateOf("")
        private set

    fun clear() {
        tid = ""; amount = ""; date = ""; time = ""
        bank = ""; sender = ""; senderAcc = ""
        receiver = ""; receiverAcc = ""
    }

    fun fillFromTransaction(tx: Transaction) {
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
    }

    fun saveReceipt(onResult: (Boolean) -> Unit) {
        if (tid.isBlank()) {
            Log.e("ReceiptSave", "TID is blank. Cannot save.")
            onResult(false)
            return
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
                    receiverAcc = receiverAcc
                )

                val success = repository.saveReceipt(receipt)
                onResult(success)

            } catch (e: Exception) {
                Log.e("ReceiptSave", "Error saving receipt: ${e.message}", e)
                onResult(false)
            }
        }
    }
    // Expose filters to UI
    fun getEasyPaisaPayments() = repository.getEasyPaisaPayments()
    fun getJazzCashPayments() = repository.getJazzCashPayments()
    fun getPaymentsToAccount(account: String) = repository.getPaymentsToAccount(account)
    fun getPaymentsFromAccount(account: String) = repository.getPaymentsFromAccount(account)
    fun getPaymentsToReceiver(name: String) = repository.getPaymentsToReceiver(name)
    fun getPaymentsFromSender(name: String) = repository.getPaymentsFromSender(name)
    fun getPaymentsBetweenDates(startDate: String, endDate: String) = repository.getPaymentsBetweenDates(startDate, endDate)
    fun getPaymentsByDate(date: String) = repository.getPaymentsByDate(date)
    fun getPaymentsByBank(bankName: String) = repository.getPaymentsByBank(bankName)
    fun getPaymentsByAmountRange(min: Double, max: Double) = repository.getPaymentsByAmountRange(min, max)
    fun search(query: String) = repository.search(query)
}