package com.invoice.smartreceiptscanner

import LayoutGridParser
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.invoice.smartreceiptscanner.domain.usecase.SmartReceiptParserV2
import com.invoice.smartreceiptscanner.ocr.MlKitOcrEngine
import com.invoice.smartreceiptscanner.ui.MainScreen
import com.invoice.smartreceiptscanner.ui.theme.SmartReceiptScannerTheme
import com.invoice.smartreceiptscanner.util.ImageUtils
import com.invoice.smartreceiptscanner.ui.theme.viewmodel.ReceiptViewModel
import kotlinx.coroutines.launch

class AddInvoiceActivity : ComponentActivity() {

    private val ocr by lazy { MlKitOcrEngine() }
    private val vm: ReceiptViewModel by viewModels()

    private val smart by lazy { SmartReceiptParserV2() }
    private val gridParser by lazy { LayoutGridParser() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SmartReceiptScannerTheme {
                androidx.compose.material3.Surface(
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) {
                    MainScreen(
                        onExtractClicked = { uri: Uri? ->
                            if (uri == null) {
                                Toast.makeText(this, "Pick a photo first", Toast.LENGTH_SHORT).show()
                                return@MainScreen
                            }
                            lifecycleScope.launch {
                                // 1) Load bitmap (handles EXIF)
                                val bmp = ImageUtils.loadBitmapFromUri(this@AddInvoiceActivity, uri)
                                if (bmp == null) {
                                    Toast.makeText(this@AddInvoiceActivity, "Could not load image", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }

                                // 2) OCR (lines + plain text)
                                val ocrLines = ocr.extractLines(bmp)
                                if (ocrLines.isEmpty()) {
                                    Toast.makeText(this@AddInvoiceActivity, "No text found", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                val plainLines = ocrLines.map { it.text.trim() }.filter { it.isNotEmpty() }
                                android.util.Log.d("OCR", "Feeding ${plainLines.size} lines to parsers")

                                // 3) Try layout-aware grid parser first
                                val grid = gridParser.parse(ocrLines)
                                val gridOk = grid.tx.sender.isNotBlank() || grid.tx.receiver.isNotBlank()

                                // 4) Fallback to line-based parser
                                val finalTx = if (gridOk) {
                                    android.util.Log.d("PARSER", "Using LayoutGridParser")
                                    grid.tx
                                } else {
                                    android.util.Log.d("PARSER", "Using SmartReceiptParserV2 fallback")
                                    when (val res = smart.parseLines(plainLines)) {
                                        is SmartReceiptParserV2.ParseResult.Success -> res.transaction
                                        is SmartReceiptParserV2.ParseResult.PartialSuccess -> res.transaction
                                        is SmartReceiptParserV2.ParseResult.Failure -> grid.tx
                                    }
                                }

                                // 5) Decide provider (TEMPLATE-FIRST), then OCR keywords as backup
                                val providerFromFormat = when (finalTx.format.lowercase()) {
                                    "jazzcash" -> "JAZZCASH"
                                    "easypaisa" -> "EASYPAISA"
                                    else -> null
                                }
                                val providerFromOcr = detectProviderFromOcr(plainLines) // JAZZCASH/EASYPAISA/UNKNOWN

                                // 6) Normalize bank name (for consistent filters)

                                // 7) Fill UI (kept same so your screen keeps working)
                                val providerTag = providerFromFormat ?: providerFromOcr
                                val normalizedBank = normalizeBank(finalTx.bank)

// EITHER set separately…
                                val provider = detectProviderFromOcr(plainLines)
                                vm.setProviderAndBank(provider, finalTx.bank)
                                vm.fillFromTransaction(finalTx)
// …and then fill UI
                                Toast.makeText(this@AddInvoiceActivity, "Extracted", Toast.LENGTH_SHORT).show()

                                // 8) Debug log everything
                                android.util.Log.d(
                                    "RESULT",
                                    """
                                    TID=${finalTx.transactionId}
                                    Amount=${finalTx.amount}
                                    Date=${finalTx.date}  Time=${finalTx.time}
                                    Bank(raw)=${finalTx.bank}  -> Bank(normalized)=$normalizedBank
                                    From=${finalTx.sender} (${finalTx.senderAccount})
                                    To=${finalTx.receiver} (${finalTx.receiverAccount})
                                    format=${finalTx.format}  providerTag=$providerTag  providerFromOcr=$providerFromOcr
                                    """.trimIndent()
                                )

                                // NOTE: next step we can persist providerTag/normalizedBank via VM when you're ready
                                // e.g. vm.setProviderAndBank(providerTag, normalizedBank)
                            }
                        }
                    )
                }
            }
        }
    }

    /**
     * OCR keyword detector (used only as a backup if format is unknown).
     */
    private fun detectProviderFromOcr(plainLines: List<String>): String {
        val blobLower = plainLines.joinToString("\n").lowercase()
        val linesLower = plainLines.map { it.lowercase() }

        val jazzKeywords = listOf(
            "jazzcash", "mobilink", "mobilinkbank", "mobilink bank",
            "mobilink microfinance bank", "mmbl", "dost"
        )
        val easyKeywords = listOf(
            "easypaisa", "easy paisa",
            "telenor microfinance bank", "tmfb", "easypaisa bank limited"
        )
        val islamiKeywords = listOf(
            "bankislami", "bank islami",
            "transaction date & time",
            "fee charges",
            "raast"
        )

        val jazzHits   = jazzKeywords.count { it in blobLower }
        val easyHits   = easyKeywords.count { it in blobLower }
        val islamiHits = islamiKeywords.count { it in blobLower }

        // Helper to get next non-empty line after a label
        fun nextNonEmptyAfter(labelLower: String): String {
            val idx = linesLower.indexOfFirst { it.trim() == labelLower.trim() }
            if (idx >= 0) {
                for (j in idx + 1 until linesLower.size) {
                    val raw = plainLines[j].trim()
                    if (raw.isNotBlank()) return raw
                }
            }
            // fallback: same-line format
            val oneLine = plainLines.firstOrNull { it.lowercase().contains("$labelLower:") }
            if (oneLine != null) {
                return oneLine.substringAfter(':', "").trim()
            }
            return ""
        }

        // Extract extra details for logging
        val txnTypeRaw = nextNonEmptyAfter("transaction type").ifBlank {
            val hit = plainLines.firstOrNull { it.lowercase().contains("transaction type") } ?: ""
            hit.substringAfter(":", "").trim()
        }
        val feeChargesRaw = nextNonEmptyAfter("fee charges").ifBlank {
            val hit = plainLines.firstOrNull { it.lowercase().contains("fee charges") } ?: ""
            hit.substringAfter(":", "").trim()
        }

        // Logging
        android.util.Log.d("PROVIDER_DEBUG", "Full OCR Text:\n${plainLines.joinToString("\n")}")
        android.util.Log.d(
            "PROVIDER_DEBUG",
            "Hits → Jazz=$jazzHits, Easy=$easyHits, BankIslami=$islamiHits"
        )
        if (txnTypeRaw.isNotBlank()) {
            android.util.Log.d("PROVIDER_DEBUG", "Transaction Type (OCR) = ${txnTypeRaw.uppercase()}")
        }
        if (feeChargesRaw.isNotBlank()) {
            android.util.Log.d("PROVIDER_DEBUG", "Fee Charges (OCR) = ${feeChargesRaw.uppercase()}")
        }

        // Decide provider
        val decision = when {
            islamiHits > jazzHits && islamiHits > easyHits -> "BANKISLAMI"
            jazzHits   > easyHits  && jazzHits   > islamiHits -> "JAZZCASH"
            easyHits   > jazzHits  && easyHits   > islamiHits -> "EASYPAISA"

            "bankislami" in blobLower || "bank islami" in blobLower -> "BANKISLAMI"
            "jazzcash" in blobLower || "mobilink" in blobLower || "mmbl" in blobLower -> "JAZZCASH"
            "easypaisa" in blobLower || "tmfb" in blobLower -> "EASYPAISA"

            else -> "UNKNOWN"
        }

        android.util.Log.d("PROVIDER_DEBUG", "Final detected provider (OCR fallback) = $decision")

        return decision
    }
    /**
     * Normalize any messy bank text into a stable value for filtering.
     */
    private fun normalizeBank(raw: String): String {
        val s = raw.lowercase()
        return when {
            "jazzcash" in s -> "JazzCash"
            "mobilink" in s -> "JazzCash" // treat Mobilink Bank slips as JazzCash provider
            "easypaisa" in s -> "Easypaisa"
            "telenor microfinance bank" in s || "tmfb" in s -> "Easypaisa"
            else -> raw // leave as-is if unknown; you can map more later
        }
    }
}