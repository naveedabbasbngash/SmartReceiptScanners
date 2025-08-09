package com.invoice.smartreceiptscanner.layout

class LabelMatcher(private val rows: List<OcrRow>) {

    private val labels = setOf(
        // JazzCash / Mobilink
        "fee/charge","to","to acc#","from","from acc#","bank name","purpose of payment",
        // Easypaisa
        "transaction id","date & time","sender","receiver","amount"
    )

    private fun normalize(s: String) =
        s.trim().lowercase().trimEnd(':','：') // strip ascii & unicode colon

    private fun isLabelText(text: String): Boolean = normalize(text) in labels

    /** Find value by:
     *  1) same row → join all non-empty, non-label cells to the right
     *  2) else, look down until next label row, take first non-label text there */
    fun valueFor(label: String): String? {
        val target = normalize(label)

        fun isLabelRow(row: OcrRow): Boolean =
            row.cells.any { isLabelText(it.text) }

        rows.forEach { row ->
            val idx = row.cells.indexOfFirst { normalize(it.text) == target }
            if (idx >= 0) {
                // (1) same row: join right-hand cells that aren’t labels
                val rightJoined = row.cells.drop(idx + 1)
                    .map { it.text.trim() }
                    .filter { it.isNotEmpty() && !isLabelText(it) }
                    .joinToString(" ")
                    .trim()
                if (rightJoined.isNotEmpty()) return rightJoined

                // (2) scan downward until next label row
                var k = rows.indexOf(row) + 1
                while (k < rows.size && !isLabelRow(rows[k])) {
                    val txt = rows[k].cells.joinToString(" ") { it.text.trim() }
                        .trim()
                    if (txt.isNotEmpty() && !isLabelText(txt)) return txt
                    k++
                }
                return null
            }
        }
        return null
    }
}
