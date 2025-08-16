package com.invoice.smartreceiptscanner.domain.model.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceiptDao {

    /** Inserts a new receipt, ignores if TID already exists */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReceipt(receipt: ReceiptEntity): Long

    /** Returns all receipts sorted by date/time (newest first) */
    @Query("SELECT * FROM receipts ORDER BY date DESC, time DESC, id DESC")
    fun getAllReceipts(): Flow<List<ReceiptEntity>>

    // ----------------------------------------------------------------
    // Provider-robust filters (prefer providerTag; fall back to names)
    // ----------------------------------------------------------------

    /** All Easypaisa-style receipts */
    @Query("""
        SELECT * FROM receipts
        WHERE providerTag = 'easypaisa'
           OR LOWER(normalizedBank) LIKE '%easypaisa%'
           OR LOWER(bank) LIKE '%easypaisa%'
        ORDER BY date DESC, time DESC, id DESC
    """)
    fun getEasyPaisaPayments(): Flow<List<ReceiptEntity>>

    /** All JazzCash-style receipts */
    @Query("""
        SELECT * FROM receipts
        WHERE providerTag = 'jazzcash'
           OR LOWER(normalizedBank) LIKE '%jazzcash%'
           OR LOWER(bank) LIKE '%jazzcash%'
        ORDER BY date DESC, time DESC, id DESC
    """)
    fun getJazzCashPayments(): Flow<List<ReceiptEntity>>

    /** Direct by providerTag if you ever need it */
    @Query("""
        SELECT * FROM receipts
        WHERE providerTag = :provider
        ORDER BY date DESC, time DESC, id DESC
    """)
    fun getByProvider(provider: String): Flow<List<ReceiptEntity>>

    // ---------------- Other filters ----------------

    @Query("SELECT * FROM receipts WHERE receiverAcc = :account ORDER BY date DESC, time DESC, id DESC")
    fun getPaymentsToAccount(account: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE senderAcc = :account ORDER BY date DESC, time DESC, id DESC")
    fun getPaymentsFromAccount(account: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE receiver LIKE :name ORDER BY date DESC, time DESC, id DESC")
    fun getPaymentsToReceiver(name: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE sender LIKE :name ORDER BY date DESC, time DESC, id DESC")
    fun getPaymentsFromSender(name: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE date BETWEEN :startDate AND :endDate ORDER BY date DESC, time DESC, id DESC")
    fun getPaymentsBetweenDates(startDate: String, endDate: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE date = :date ORDER BY time DESC, id DESC")
    fun getPaymentsByDate(date: String): Flow<List<ReceiptEntity>>

    /** Bank filter prefers normalizedBank but also matches original bank */
    @Query("""
        SELECT * FROM receipts
        WHERE normalizedBank LIKE :bankName
           OR bank LIKE :bankName
        ORDER BY date DESC, time DESC, id DESC
    """)
    fun getPaymentsByBank(bankName: String): Flow<List<ReceiptEntity>>

    @Query("""
        SELECT * FROM receipts
        WHERE CAST(REPLACE(REPLACE(amount, ',', ''), ' ', '') AS REAL)
              BETWEEN :minAmount AND :maxAmount
        ORDER BY CAST(REPLACE(REPLACE(amount, ',', ''), ' ', '') AS REAL) DESC, id DESC
    """)
    fun getPaymentsByAmountRange(minAmount: Double, maxAmount: Double): Flow<List<ReceiptEntity>>

    /** Search across everything, including providerTag & normalizedBank */
    @Query("""
        SELECT * FROM receipts
        WHERE tid LIKE '%' || :query || '%'
           OR bank LIKE '%' || :query || '%'
           OR normalizedBank LIKE '%' || :query || '%'
           OR providerTag LIKE '%' || :query || '%'
           OR sender LIKE '%' || :query || '%'
           OR receiver LIKE '%' || :query || '%'
           OR senderAcc LIKE '%' || :query || '%'
           OR receiverAcc LIKE '%' || :query || '%'
           OR amount LIKE '%' || :query || '%'
        ORDER BY date DESC, time DESC, id DESC
    """)
    fun searchReceipts(query: String): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipts WHERE LOWER(normalizedBank) LIKE LOWER('%' || :norm || '%') ORDER BY date DESC")
    fun getByNormalizedBank(norm: String): Flow<List<ReceiptEntity>>


    // ReceiptDao.kt
    @Query("DELETE FROM receipts WHERE tid = :tid")
    suspend fun deleteByTid(tid: String): Int
}