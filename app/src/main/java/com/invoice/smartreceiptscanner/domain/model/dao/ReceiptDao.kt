package com.invoice.smartreceiptscanner.data.db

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

    /** Returns all receipts sorted by date (newest first) */
    @Query("SELECT * FROM receipts ORDER BY date DESC")
    fun getAllReceipts(): Flow<List<ReceiptEntity>>

    // ---- Filters ----

    /** All EasyPaisa payments */
    @Query("SELECT * FROM receipts WHERE LOWER(bank) LIKE LOWER('%Easypaisa%') ORDER BY date DESC")
    fun getEasyPaisaPayments(): Flow<List<ReceiptEntity>>

    /** All JazzCash payments */
    @Query("SELECT * FROM receipts WHERE LOWER(bank) LIKE LOWER('%JazzCash%') ORDER BY date DESC")
    fun getJazzCashPayments(): Flow<List<ReceiptEntity>>

    /** Payments made TO a specific account number */
    @Query("SELECT * FROM receipts WHERE receiverAcc = :account ORDER BY date DESC")
    fun getPaymentsToAccount(account: String): Flow<List<ReceiptEntity>>

    /** Payments made FROM a specific account number */
    @Query("SELECT * FROM receipts WHERE senderAcc = :account ORDER BY date DESC")
    fun getPaymentsFromAccount(account: String): Flow<List<ReceiptEntity>>

    /** Payments made TO a specific receiver name */
    @Query("SELECT * FROM receipts WHERE receiver LIKE :name ORDER BY date DESC")
    fun getPaymentsToReceiver(name: String): Flow<List<ReceiptEntity>>

    /** Payments made FROM a specific sender name */
    @Query("SELECT * FROM receipts WHERE sender LIKE :name ORDER BY date DESC")
    fun getPaymentsFromSender(name: String): Flow<List<ReceiptEntity>>

    /** Payments within a date range */
    @Query("SELECT * FROM receipts WHERE date BETWEEN :startDate AND :endDate ORDER BY date DESC")
    fun getPaymentsBetweenDates(startDate: String, endDate: String): Flow<List<ReceiptEntity>>

    /** Payments made on a specific date */
    @Query("SELECT * FROM receipts WHERE date = :date ORDER BY time DESC")
    fun getPaymentsByDate(date: String): Flow<List<ReceiptEntity>>

    /** Payments filtered by bank name */
    @Query("SELECT * FROM receipts WHERE bank LIKE :bankName ORDER BY date DESC")
    fun getPaymentsByBank(bankName: String): Flow<List<ReceiptEntity>>

    /** Payments in a specific amount range */
    @Query("SELECT * FROM receipts WHERE amount BETWEEN :minAmount AND :maxAmount ORDER BY amount DESC")
    fun getPaymentsByAmountRange(minAmount: Double, maxAmount: Double): Flow<List<ReceiptEntity>>

    /** Search by TID, bank, sender, receiver, account numbers, or amount */
    @Query("""
        SELECT * FROM receipts
        WHERE tid LIKE '%' || :query || '%'
           OR bank LIKE '%' || :query || '%'
           OR sender LIKE '%' || :query || '%'
           OR receiver LIKE '%' || :query || '%'
           OR senderAcc LIKE '%' || :query || '%'
           OR receiverAcc LIKE '%' || :query || '%'
           OR amount LIKE '%' || :query || '%'
        ORDER BY date DESC
    """)
    fun searchReceipts(query: String): Flow<List<ReceiptEntity>>
}