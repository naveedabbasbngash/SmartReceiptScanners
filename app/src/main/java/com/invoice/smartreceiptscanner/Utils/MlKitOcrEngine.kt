package com.invoice.smartreceiptscanner.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class MlKitOcrEngine {
    data class Line(val text: String, val bbox: Rect?)

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extractLines(bitmap: Bitmap): List<Line> =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val out = mutableListOf<Line>()
                    result.textBlocks.forEach { block ->
                        block.lines.forEach { line ->
                            out += Line(line.text.trim(), line.boundingBox)
                        }
                    }
                    cont.resume(out)
                }
                .addOnFailureListener { _ ->
                    cont.resume(emptyList())
                }
        }
}
