package com.invoice.smartreceiptscanner.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invoice.smartreceiptscanner.data.model.ReceiptEntity
import com.invoice.smartreceiptscanner.util.CameraUtils
import com.invoice.smartreceiptscanner.viewmodel.ReceiptViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onExtractClicked: (Uri?) -> Unit,
    vm: ReceiptViewModel = viewModel()
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Pick from Gallery
    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) onExtractClicked(uri)
        }
    )

    // Take Picture
    val cameraCapture = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success) {
                onExtractClicked(pendingCameraUri)
            } else {
                Toast.makeText(context, "Camera cancelled", Toast.LENGTH_SHORT).show()
            }
        }
    )

    // Camera permission
    val requestCameraPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                pendingCameraUri?.let { cameraCapture.launch(it) }
            } else {
                Toast.makeText(context, "Camera permission is required", Toast.LENGTH_SHORT).show()
            }
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Smart Receipt Scanner", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = {
                        val uri = try {
                            CameraUtils.createImageUri(context)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Storage error: ${e.message}", Toast.LENGTH_LONG).show()
                            null
                        }
                        if (uri != null) {
                            pendingCameraUri = uri
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                cameraCapture.launch(uri)
                            } else {
                                requestCameraPermission.launch(Manifest.permission.CAMERA,)
                            }
                        }
                    }) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Camera",tint = Color.White
                        )
                    }

                    IconButton(onClick = {
                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) {
                        Icon(Icons.Default.Image, contentDescription = "Gallery"
                                ,tint = Color.White
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary)
            )
        },
        containerColor = Color.Transparent
    ) { padding ->

        if (vm.tid.isBlank() &&
            vm.amount.isBlank() &&
            vm.date.isBlank() &&
            vm.sender.isBlank() &&
            vm.receiver.isBlank()
        ) {
            // -------- EMPTY STATE (Before Scan) --------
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
            // -------- FILLED STATE (After OCR) --------
            Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MaybeField("Transaction ID (TID)", vm.tid)
                MaybeField("Amount", vm.amount)

                Row(Modifier.fillMaxWidth()) {
                    if (vm.date.isNotBlank()) {
                        OutlinedTextField(
                            value = vm.date, onValueChange = {},
                            label = { Text("Date") },
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 8.dp),
                            readOnly = true
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (vm.time.isNotBlank()) {
                        OutlinedTextField(
                            value = vm.time, onValueChange = {},
                            label = { Text("Time") },
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 8.dp),
                            readOnly = true
                        )
                    }
                }

                MaybeField("Bank", vm.bank)
                MaybeField("From (Sender)", vm.sender)
                MaybeField("From Account", vm.senderAcc)
                MaybeField("To (Receiver)", vm.receiver)
                MaybeField("To Account", vm.receiverAcc)

                Spacer(Modifier.height(20.dp))

                val context = LocalContext.current
                val vm: ReceiptViewModel = viewModel(
                    factory = ViewModelProvider.AndroidViewModelFactory.getInstance(context.applicationContext as Application)
                )

                Button(
                    onClick = {
                        vm.saveReceipt { success ->
                            if (success) {
                                Toast.makeText(context, "Receipt saved", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "This TID already exists", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text("Save Receipt") }
            }
        }
    }
}

@Composable
private fun MaybeField(label: String, value: String) {
    if (value.isNotBlank()) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            readOnly = true
        )
    }
}