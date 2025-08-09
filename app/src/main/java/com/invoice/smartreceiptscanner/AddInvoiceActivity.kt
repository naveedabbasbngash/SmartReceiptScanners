package com.invoice.smartreceiptscanner

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.invoice.smartreceiptscanner.domain.usecase.LayoutGridParser
import com.invoice.smartreceiptscanner.domain.usecase.SmartReceiptParserV2
import com.invoice.smartreceiptscanner.ocr.MlKitOcrEngine
import com.invoice.smartreceiptscanner.ui.MainScreen
import com.invoice.smartreceiptscanner.ui.theme.SmartReceiptScannerTheme
import com.invoice.smartreceiptscanner.util.ImageUtils
import com.invoice.smartreceiptscanner.viewmodel.ReceiptViewModel
import kotlinx.coroutines.launch

class AddInvoiceActivity : ComponentActivity() {

    private val ocr by lazy { MlKitOcrEngine() }
    private val vm: ReceiptViewModel by viewModels()

    // Line-based parser (label proximity) – fallback
    private val smart by lazy { SmartReceiptParserV2() }

    // Row-based grid parser (same-row/right)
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
                                // 1) Load bitmap (handles EXIF rotation)
                                val bmp = ImageUtils.loadBitmapFromUri(this@AddInvoiceActivity, uri)
                                if (bmp == null) {
                                    Toast.makeText(this@AddInvoiceActivity, "Could not load image", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }

                                // 2) OCR
                                val ocrLines = ocr.extractLines(bmp)
                                if (ocrLines.isEmpty()) {
                                    Toast.makeText(this@AddInvoiceActivity, "No text found", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }

                                val plainLines = ocrLines.map { it.text.trim() }.filter { it.isNotEmpty() }
                                android.util.Log.d("OCR", "Feeding ${plainLines.size} lines to parsers")

                                // 3) First try: layout-aware grid parser
                                val grid = gridParser.parse(ocrLines)
                                val gridOk = grid.tx.sender.isNotBlank() || grid.tx.receiver.isNotBlank()

                                // 4) Fallback: line-based parser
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

                                // 5) Fill UI
                                vm.fillFromTransaction(finalTx)
                                Toast.makeText(this@AddInvoiceActivity, "Extracted", Toast.LENGTH_SHORT).show()

                                // Debug log
                                android.util.Log.d(
                                    "RESULT",
                                    """
                                    TID=${finalTx.transactionId}
                                    Amount=${finalTx.amount}
                                    Date=${finalTx.date}  Time=${finalTx.time}
                                    Bank=${finalTx.bank}
                                    From=${finalTx.sender} (${finalTx.senderAccount})
                                    To=${finalTx.receiver} (${finalTx.receiverAccount})
                                    """.trimIndent()
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}