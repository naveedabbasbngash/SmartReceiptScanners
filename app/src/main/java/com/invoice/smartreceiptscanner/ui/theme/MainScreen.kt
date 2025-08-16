package com.invoice.smartreceiptscanner.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invoice.smartreceiptscanner.ui.theme.viewmodel.ReceiptViewModel
import com.invoice.smartreceiptscanner.util.CameraUtils
import androidx.compose.ui.text.input.KeyboardType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onExtractClicked: (Uri?) -> Unit,
    vm: ReceiptViewModel = viewModel()
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Gallery picker
    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> if (uri != null) onExtractClicked(uri) }
    )

    // Camera capture
    val cameraCapture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success) onExtractClicked(pendingCameraUri)
            else Toast.makeText(context, "Camera cancelled", Toast.LENGTH_SHORT).show()
        }
    )

    // Camera permission
    val requestCameraPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) pendingCameraUri?.let { cameraCapture.launch(it) }
            else Toast.makeText(context, "Camera permission is required", Toast.LENGTH_SHORT).show()
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Smart Receipt Scanner", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = {
                        val uri = try { CameraUtils.createImageUri(context) }
                        catch (e: Exception) {
                            Toast.makeText(context, "Storage error: ${e.message}", Toast.LENGTH_LONG).show()
                            null
                        }
                        if (uri != null) {
                            pendingCameraUri = uri
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) cameraCapture.launch(uri)
                            else requestCameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    }) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Camera", tint = Color.White)
                    }
                    IconButton(onClick = {
                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.Image, contentDescription = "Gallery", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary)
            )
        },
        containerColor = Color.Transparent
    ) { padding ->

        val isEmpty = vm.run {
            tid.isBlank() && amount.isBlank() && date.isBlank() && sender.isBlank() && receiver.isBlank()
        }

        if (isEmpty) {
            // -------- EMPTY (before scan) --------
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.05f)
                            )
                        )
                    )
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(100.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("Scan your receipts instantly", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            // -------- FILLED (editable) --------
            Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Core fields


                // Core fields
                if (vm.date.isNotBlank() || vm.time.isNotBlank()) {
                    Row(Modifier.fillMaxWidth()) {
                        if (vm.date.isNotBlank()) {
                            EditableField(
                                label = "Date",
                                value = vm.date,
                                onValueChange = { vm.date = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (vm.time.isNotBlank()) {
                            Spacer(Modifier.width(8.dp))
                            EditableField(
                                label = "Time",
                                value = vm.time,
                                onValueChange = { vm.time = it },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (vm.tid.isNotBlank()) {
                    EditableField(
                        label = "Transaction ID (TID)",
                        value = vm.tid,
                        onValueChange = { vm.tid = it }
                    )
                }

                if (vm.amount.isNotBlank()) {
                    EditableField(
                        label = "Amount",
                        value = vm.amount,
                        onValueChange = { vm.amount = it },
                        keyboardType = KeyboardType.Number
                    )
                }

                if (vm.bank.isNotBlank()) {
                    EditableField(
                        label = "Bank",
                        value = vm.bank,
                        onValueChange = { vm.bank = it }
                    )
                }

                if (vm.sender.isNotBlank()) {
                    EditableField(
                        label = "From (Sender)",
                        value = vm.sender,
                        onValueChange = { vm.sender = it }
                    )
                }

                if (vm.senderAcc.isNotBlank()) {
                    EditableField(
                        label = "From Account",
                        value = vm.senderAcc,
                        onValueChange = { vm.senderAcc = it },
                        keyboardType = KeyboardType.Number
                    )
                }

                if (vm.receiver.isNotBlank()) {
                    EditableField(
                        label = "To (Receiver)",
                        value = vm.receiver,
                        onValueChange = { vm.receiver = it }
                    )
                }

                if (vm.receiverAcc.isNotBlank()) {
                    EditableField(
                        label = "To Account",
                        value = vm.receiverAcc,
                        onValueChange = { vm.receiverAcc = it },
                        keyboardType = KeyboardType.Number
                    )
                }

// --- BankIslami extras ---
                val isBankIslami =
                    vm.providerTag.equals("BANKISLAMI", true) || vm.bank.contains("islami", true)

                if (isBankIslami || vm.transactionType.isNotBlank() || vm.feeCharges.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    if (vm.transactionType.isNotBlank()) {
                        EditableField(
                            label = "Transaction Type",
                            value = vm.transactionType,
                            onValueChange = { vm.transactionType = it }
                        )
                    }
                    if (vm.feeCharges.isNotBlank()) {
                        EditableField(
                            label = "Fee Charges",
                            value = vm.feeCharges,
                            onValueChange = { vm.feeCharges = it }
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = {
                        vm.saveReceipt { success ->
                            Toast.makeText(
                                context,
                                if (success) "Receipt saved" else "This TID already exists",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) { Text("Save Receipt") }
            }
        }
    }
}

/** Reusable editable text field */
@Composable
fun EditableField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .padding(top = 8.dp)
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
    )
}
