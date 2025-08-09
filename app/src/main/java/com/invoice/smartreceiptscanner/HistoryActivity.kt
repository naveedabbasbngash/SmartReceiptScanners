package com.invoice.smartreceiptscanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.export.PdfInvoiceGenerator
import com.invoice.smartreceiptscanner.export.ShareUtils
import com.invoice.smartreceiptscanner.ui.theme.SmartReceiptScannerTheme
import com.invoice.smartreceiptscanner.viewmodel.HistoryViewModel

class HistoryActivity : ComponentActivity() {
    private val vm: HistoryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SmartReceiptScannerTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    HistoryScreen(vm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: HistoryViewModel) {
    val context = LocalContext.current
    val receipts by vm.receipts.collectAsState()

    // filter dialog state
    var showDialog by remember { mutableStateOf(false) }
    var dialogType by remember { mutableStateOf("") }
    var input1 by remember { mutableStateOf("") }
    var input2 by remember { mutableStateOf("") }

    // top selected filter text
    var selectedFilter by remember { mutableStateOf("All Payments") }

    LaunchedEffect(Unit) { vm.loadAllReceipts() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("History", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            // Filter dropdown
            FilterDropdown(
                selectedFilter = selectedFilter,
                onFilterSelected = { filter ->
                    selectedFilter = filter
                    when (filter) {
                        "All Payments" -> vm.loadAllReceipts()
                        "EasyPaisa Payments" -> vm.loadEasyPaisa()
                        "JazzCash Payments" -> vm.loadJazzCash()

                        "Payments to Account",
                        "Payments from Account",
                        "Payments to Receiver",
                        "Payments from Sender",
                        "Payments by Date",
                        "Payments by Bank",
                        "Payments Between Dates",
                        "Payments by Amount Range" -> {
                            dialogType = filter
                            showDialog = true
                        }
                    }
                }
            )

            Spacer(Modifier.height(8.dp))

            if (receipts.isEmpty()) {
                // empty state
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "No receipts found",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 10.dp)
                ) {
                    items(receipts, key = { it.tid }) { receipt ->
                        ReceiptCard(
                            receipt = receipt,
                            onShare = { r ->
                                val uri = PdfInvoiceGenerator.createReceiptPdf(context, r)
                                ShareUtils.sharePdf(context, uri)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        FilterInputDialog(
            type = dialogType,
            onDismiss = { showDialog = false; input1 = ""; input2 = "" },
            onApply = { a, b ->
                when (dialogType) {
                    "Payments to Account" -> vm.getPaymentsToAccount(a)
                    "Payments from Account" -> vm.getPaymentsFromAccount(a)
                    "Payments to Receiver" -> vm.getPaymentsToReceiver("%$a%")
                    "Payments from Sender" -> vm.getPaymentsFromSender("%$a%")
                    "Payments by Date" -> vm.getPaymentsByDate(a)
                    "Payments by Bank" -> vm.getPaymentsByBank("%$a%")
                    "Payments Between Dates" -> vm.getPaymentsBetweenDates(a, b)
                    "Payments by Amount Range" -> vm.getPaymentsByAmountRange(a.toDoubleOrNull() ?: 0.0, b.toDoubleOrNull() ?: 0.0)
                }
                showDialog = false
                input1 = ""; input2 = ""
            }
        )
    }
}

@Composable
private fun FilterInputDialog(
    type: String,
    onDismiss: () -> Unit,
    onApply: (String, String) -> Unit
) {
    var input1 by remember { mutableStateOf("") }
    var input2 by remember { mutableStateOf("") }

    val needsTwo =
        type == "Payments Between Dates" || type == "Payments by Amount Range"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter details • $type") },
        text = {
            Column {
                OutlinedTextField(
                    value = input1,
                    onValueChange = { input1 = it },
                    label = {
                        Text(
                            when (type) {
                                "Payments to Account" -> "Account #"
                                "Payments from Account" -> "Account #"
                                "Payments to Receiver" -> "Receiver name (e.g. Ali)"
                                "Payments from Sender" -> "Sender name (e.g. Ahmed)"
                                "Payments by Date" -> "Date (e.g. 2025-08-07)"
                                "Payments by Bank" -> "Bank (e.g. JazzCash)"
                                "Payments Between Dates" -> "Start date (YYYY-MM-DD)"
                                "Payments by Amount Range" -> "Min amount"
                                else -> "Value"
                            }
                        )
                    },
                    singleLine = true
                )
                if (needsTwo) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = input2,
                        onValueChange = { input2 = it },
                        label = {
                            Text(
                                if (type == "Payments Between Dates") "End date (YYYY-MM-DD)"
                                else "Max amount"
                            )
                        },
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(input1, input2) }) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun FilterDropdown(
    selectedFilter: String,
    onFilterSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val filters = listOf(
        "All Payments",
        "EasyPaisa Payments",
        "JazzCash Payments",
        "Payments to Account",
        "Payments from Account",
        "Payments to Receiver",
        "Payments from Sender",
        "Payments Between Dates",
        "Payments by Date",
        "Payments by Bank",
        "Payments by Amount Range"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 26.dp, start = 16.dp, end = 16.dp)
    ) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(selectedFilter, maxLines = 1, overflow = TextOverflow.Ellipsis) }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            filters.forEach { filter ->
                DropdownMenuItem(
                    text = { Text(filter) },
                    onClick = {
                        expanded = false
                        onFilterSelected(filter)
                    }
                )
            }
        }
    }
}

@Composable
fun ReceiptCard(
    receipt: ReceiptEntity,
    onShare: (ReceiptEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outlineVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val tonal = MaterialTheme.colorScheme.surfaceVariant

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(Modifier.padding(16.dp)) {

            // Header: bank avatar + name + amount pill
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(primary.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = (receipt.bank.ifBlank { "—" }).first().uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = primary
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        text = receipt.bank.ifBlank { "Unknown Bank" },
                        style = MaterialTheme.typography.titleMedium,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "TID: ${receipt.tid}",
                        style = MaterialTheme.typography.labelMedium,
                        color = outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AmountPill(amount = receipt.amount)
            }

            Spacer(Modifier.height(12.dp))
            Divider(color = outline.copy(alpha = 0.25f))
            Spacer(Modifier.height(10.dp))

            // From / To columns
            Row(Modifier.fillMaxWidth()) {
                PartyColumn(
                    title = "From",
                    name = receipt.sender,
                    account = receipt.senderAcc,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                PartyColumn(
                    title = "To",
                    name = receipt.receiver,
                    account = receipt.receiverAcc,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            // Date & Time bubble
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tonal, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                    contentDescription = null,
                    tint = outline
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = listOf(receipt.date, receipt.time)
                        .filter { it.isNotBlank() }
                        .joinToString("  •  "),
                    style = MaterialTheme.typography.labelLarge,
                    color = onSurface
                )
            }

            // Share
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { onShare(receipt) }) {
                    Text("Share PDF")
                }
            }
        }
    }
}

@Composable
private fun AmountPill(amount: String) {
    val bg = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val fg = MaterialTheme.colorScheme.primary
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = if (amount.isBlank()) "—" else amount,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = fg
        )
    }
}

@Composable
private fun PartyColumn(
    title: String,
    name: String,
    account: String,
    modifier: Modifier = Modifier
) {
    val labelColor = MaterialTheme.colorScheme.outline
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = labelColor)
        Spacer(Modifier.height(4.dp))
        Text(
            text = name.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        AssistChipLike(label = "Acc#: ${account.ifBlank { "—" }}")
    }
}

@Composable
private fun AssistChipLike(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}