package com.invoice.smartreceiptscanner.domain.model

data class Transaction(
    val transactionId: String = "",
    val amount: String = "",
    val date: String = "",
    val time: String = "",
    val bank: String = "",
    val sender: String = "",
    val senderAccount: String = "",
    val receiver: String = "",
    val receiverAccount: String = "",
    val format: String = "",
    val transactionType: String? = null, // ✅ Add this
    val feeCharges: String? = null      // ✅ Add this
)