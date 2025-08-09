package com.invoice.smartreceiptscanner.domain.model

data class Transaction(
    val transactionId: String = "",
    val amount: String = "",
    val date: String = "",
    val time: String = "",
    val receiver: String = "",
    val receiverAccount: String = "",
    val sender: String = "",
    val senderAccount: String = "",
    val bank: String = "",
    val format: String = "generic"
)
