package com.invoice.smartreceiptscanner.repository

import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.domain.model.dao.ReceiptDao
import kotlinx.coroutines.flow.Flow

class ReceiptRepository(private val dao: ReceiptDao) {

    suspend fun saveReceipt(receipt: ReceiptEntity): Boolean {
        return dao.insertReceipt(receipt) != -1L
    }

    fun getReceipts(): Flow<List<ReceiptEntity>> = dao.getAllReceipts()

    // Provider-specific
    fun getEasyPaisaPayments(): Flow<List<ReceiptEntity>> = dao.getEasyPaisaPayments()
    fun getJazzCashPayments(): Flow<List<ReceiptEntity>> = dao.getJazzCashPayments()
    fun getByProvider(provider: String): Flow<List<ReceiptEntity>> = dao.getByProvider(provider)

    // Account-specific
    fun getPaymentsToAccount(account: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsToAccount(account)
    fun getPaymentsFromAccount(account: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsFromAccount(account)

    // Party-specific
    fun getPaymentsToReceiver(name: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsToReceiver(name)
    fun getPaymentsFromSender(name: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsFromSender(name)

    // Date-specific
    fun getPaymentsBetweenDates(startDate: String, endDate: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsBetweenDates(startDate, endDate)
    fun getPaymentsByDate(date: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByDate(date)

    // Bank-specific
    fun getPaymentsByBank(bankName: String): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByBank(bankName)

    // Amount-specific
    fun getPaymentsByAmountRange(min: Double, max: Double): Flow<List<ReceiptEntity>> =
        dao.getPaymentsByAmountRange(min, max)

    // Search
    fun search(query: String): Flow<List<ReceiptEntity>> = dao.searchReceipts(query)


    fun getByNormalizedBank(norm: String) = dao.getByNormalizedBank(norm)

    // ReceiptRepository.kt
    suspend fun deleteByTid(tid: String): Boolean = dao.deleteByTid(tid) > 0
}