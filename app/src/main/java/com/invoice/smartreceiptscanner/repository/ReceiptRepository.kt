package com.invoice.smartreceiptscanner.repository

import com.invoice.smartreceiptscanner.data.db.ReceiptDao
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import kotlinx.coroutines.flow.Flow

class ReceiptRepository(private val dao: ReceiptDao) {

    suspend fun saveReceipt(receipt: ReceiptEntity): Boolean {
        return dao.insertReceipt(receipt) != -1L
    }

    fun getReceipts(): Flow<List<ReceiptEntity>> = dao.getAllReceipts()

    fun getEasyPaisaPayments(): Flow<List<ReceiptEntity>> = dao.getEasyPaisaPayments()

    fun getJazzCashPayments(): Flow<List<ReceiptEntity>> = dao.getJazzCashPayments()

    fun getPaymentsToAccount(account: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsToAccount(account)

    fun getPaymentsFromAccount(account: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsFromAccount(account)

    fun getPaymentsToReceiver(name: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsToReceiver(name)

    fun getPaymentsFromSender(name: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsFromSender(name)

    fun getPaymentsBetweenDates(startDate: String, endDate: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsBetweenDates(startDate, endDate)

    fun getPaymentsByDate(date: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByDate(date)

    fun getPaymentsByBank(bankName: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByBank(bankName)

    fun getPaymentsByAmountRange(min: Double, max: Double): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByAmountRange(min, max)

    fun search(query: String): Flow<List<ReceiptEntity>> = dao.searchReceipts(query)
}