package com.invoice.smartreceiptscanner.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity

@Database(entities = [ReceiptEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun receiptDao(): ReceiptDao
}