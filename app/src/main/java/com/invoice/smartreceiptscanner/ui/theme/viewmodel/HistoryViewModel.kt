package com.invoice.smartreceiptscanner.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.invoice.smartreceiptscanner.data.db.AppDatabase
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.repository.ReceiptRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    private val db = Room.databaseBuilder(
        app, AppDatabase::class.java, "receipts_db"
    ).fallbackToDestructiveMigration().build()

    private val repository = ReceiptRepository(db.receiptDao())

    private val _receipts = MutableStateFlow<List<ReceiptEntity>>(emptyList())
    val receipts: StateFlow<List<ReceiptEntity>> = _receipts

    private fun logResults(tag: String, list: List<ReceiptEntity>) {
        Log.d("HistoryVM", "$tag → ${list.size} items found")
        list.take(5).forEachIndexed { index, r ->
            Log.d("HistoryVM", "[$index] TID=${r.tid}, Amount=${r.amount}, Bank=${r.bank}")
        }
    }

    fun loadAllReceipts() {
        viewModelScope.launch {
            repository.getReceipts().collect { list ->
                logResults("All Payments", list)
                _receipts.value = list
            }
        }
    }

    fun loadEasyPaisa() {
        viewModelScope.launch {
            repository.getEasyPaisaPayments().collect { list ->
                logResults("EasyPaisa Payments", list)
                _receipts.value = list
            }
        }
    }

    fun loadJazzCash() {
        viewModelScope.launch {
            repository.getJazzCashPayments().collect { list ->
                logResults("JazzCash Payments", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsToAccount(account: String) {
        viewModelScope.launch {
            repository.getPaymentsToAccount(account).collect { list ->
                logResults("Payments to Account: $account", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsFromAccount(account: String) {
        viewModelScope.launch {
            repository.getPaymentsFromAccount(account).collect { list ->
                logResults("Payments from Account: $account", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsToReceiver(name: String) {
        viewModelScope.launch {
            repository.getPaymentsToReceiver(name).collect { list ->
                logResults("Payments to Receiver: $name", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsFromSender(name: String) {
        viewModelScope.launch {
            repository.getPaymentsFromSender(name).collect { list ->
                logResults("Payments from Sender: $name", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsBetweenDates(startDate: String, endDate: String) {
        viewModelScope.launch {
            repository.getPaymentsBetweenDates(startDate, endDate).collect { list ->
                logResults("Payments between $startDate and $endDate", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsByDate(date: String) {
        viewModelScope.launch {
            repository.getPaymentsByDate(date).collect { list ->
                logResults("Payments on Date: $date", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsByBank(bankName: String) {
        viewModelScope.launch {
            repository.getPaymentsByBank(bankName).collect { list ->
                logResults("Payments by Bank: $bankName", list)
                _receipts.value = list
            }
        }
    }

    fun getPaymentsByAmountRange(min: Double, max: Double) {
        viewModelScope.launch {
            repository.getPaymentsByAmountRange(min, max).collect { list ->
                logResults("Payments in Amount Range $min - $max", list)
                _receipts.value = list
            }
        }
    }

    fun searchReceipts(query: String) {
        viewModelScope.launch {
            repository.search(query).collect { list ->
                logResults("Search for: $query", list)
                _receipts.value = list
            }
        }
    }
}