package com.invoice.smartreceiptscanner.data.model
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receipts",
    indices = [
        Index(value = ["tid"], unique = true),
        Index(value = ["date"]),
        Index(value = ["bank"]),
        Index(value = ["sender"]),
        Index(value = ["receiver"]),
        Index(value = ["senderAcc"]),
        Index(value = ["receiverAcc"]),
        Index(value = ["amount"]),
        Index(value = ["providerTag"]),
        Index(value = ["normalizedBank"])
    ]
)
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tid: String,
    val amount: String,
    val date: String,
    val time: String,
    val bank: String,
    val sender: String,
    val senderAcc: String,
    val receiver: String,
    val receiverAcc: String,
    // NEW ↓↓↓
    val providerTag: String = "generic",     // "jazzcash" | "easypaisa" | "generic"
    val normalizedBank: String = ""          // "JazzCash", "Easypaisa", etc.
)