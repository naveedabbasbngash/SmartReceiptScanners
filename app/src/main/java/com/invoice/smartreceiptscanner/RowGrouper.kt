package com.invoice.smartreceiptscanner.layout

import android.graphics.Rect
import com.invoice.smartreceiptscanner.ocr.MlKitOcrEngine

data class OcrCell(val text: String, val box: Rect)
data class OcrRow(val cells: List<OcrCell>, val top: Int, val bottom: Int)

object RowGrouper {
    /** Group OCR lines into horizontal rows by Y overlap/proximity. */
    fun groupRows(lines: List<MlKitOcrEngine.Line>, yGapPx: Int = 18): List<OcrRow> {
        if (lines.isEmpty()) return emptyList()
        // sort by top y
        val sorted = lines.filter { it.bbox != null }
            .sortedBy { it.bbox!!.top }

        val rows = mutableListOf<MutableList<MlKitOcrEngine.Line>>()
        var current = mutableListOf<MlKitOcrEngine.Line>()
        var lastBottom = -1

        for (ln in sorted) {
            val r = ln.bbox!!
            if (current.isEmpty() || r.top <= lastBottom + yGapPx) {
                current.add(ln)
                lastBottom = maxOf(lastBottom, r.bottom)
            } else {
                rows.add(current)
                current = mutableListOf(ln)
                lastBottom = r.bottom
            }
        }
        if (current.isNotEmpty()) rows.add(current)

        // build OcrRow with cells sorted by x
        return rows.map { group ->
            val cells = group.sortedBy { it.bbox!!.left }
                .map { OcrCell(it.text.trim(), it.bbox!!) }
            val top = cells.minOf { it.box.top }
            val bottom = cells.maxOf { it.box.bottom }
            OcrRow(cells, top, bottom)
        }
    }
}
