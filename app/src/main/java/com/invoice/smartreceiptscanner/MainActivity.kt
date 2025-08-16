package com.invoice.smartreceiptscanner

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.invoice.smartreceiptscanner.licensing.ActivationManager
import com.invoice.smartreceiptscanner.ui.theme.SmartReceiptScannerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SmartReceiptScannerTheme {
                LicenseGate(
                    onCheck = {
                        android.util.Log.d("LIC", "LicenseGate: calling ensureActivated()…")
                        val ok = ActivationManager.ensureActivated(this@MainActivity)
                        android.util.Log.d("LIC", "LicenseGate: ensureActivated -> $ok")
                        ok
                    },
                    onFailure = {
                        Toast.makeText(
                            this@MainActivity,
                            "Activation failed: seat limit or no network on first run.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                ) {
                    MainMenuScreen(
                        onAddInvoiceClick = {
                            startActivity(Intent(this, AddInvoiceActivity::class.java))
                        },
                        onHistoryClick = {
                            startActivity(Intent(this, HistoryActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

/* ---------------- License gate UI ---------------- */

@Composable
private fun LicenseGate(
    onCheck: suspend () -> Boolean,           // suspending license check
    onFailure: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    // Run the suspending check exactly once
    val checkResult = produceState<Boolean?>(initialValue = null) {
        try {
            value = onCheck()
        } catch (e: Exception) {
            android.util.Log.e("LIC", "LicenseGate: exception during check", e)
            value = false
        }
    }

    when (checkResult.value) {
        null -> CheckingScreen()
        true -> content()
        false -> {
            // fire once
            LaunchedEffect(Unit) { onFailure?.invoke() }
            BlockedScreen()
        }
    }
}

@Composable
private fun CheckingScreen() {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Verifying license…")
            }
        }
    }
}

@Composable
private fun BlockedScreen() {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Activation required",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "No seats available or activation failed.\nContact support to enable your device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/* ---------------- Your existing UI ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainMenuScreen(
    onAddInvoiceClick: () -> Unit,
    onHistoryClick: () -> Unit
) {
    val grad = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
            Color.Transparent
        )
    )

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { /* empty, we show logo below */ },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(grad)
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.Top),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Logo
                LogoHeader()

                // Title + subtitle
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "NC MMBL Smart Scanner.",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Fast OCR for JazzCash & Easypaisa receipts",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Actions
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ActionCard(
                        title = "Add New Invoice",
                        subtitle = "Scan from camera or gallery",
                        startIcon = Icons.Outlined.AddCircle,
                        endIcon = Icons.Filled.ReceiptLong,
                        container = MaterialTheme.colorScheme.primary,
                        onClick = onAddInvoiceClick
                    )
                    ActionCard(
                        title = "History",
                        subtitle = "Search & filter saved receipts",
                        startIcon = Icons.Filled.History,
                        endIcon = Icons.Filled.ReceiptLong,
                        container = MaterialTheme.colorScheme.secondary,
                        onClick = onHistoryClick
                    )
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
fun LogoHeader() {
    Image(
        painter = painterResource(id = R.drawable.img_1),
        contentDescription = "App Logo",
        modifier = Modifier
            .size(100.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(10.dp)
    )
    Spacer(modifier = Modifier.height(10.dp))
}

@Composable
private fun ActionCard(
    title: String,
    subtitle: String,
    startIcon: androidx.compose.ui.graphics.vector.ImageVector,
    endIcon: androidx.compose.ui.graphics.vector.ImageVector,
    container: Color,
    onClick: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, label = "press-scale")
    val bg by animateColorAsState(targetValue = container.copy(alpha = 0.12f), label = "bg")

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .scale(scale)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    pressed = true
                    onClick()
                    pressed = false
                }
            ),
        color = bg,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(container.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = startIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(container),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = endIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}