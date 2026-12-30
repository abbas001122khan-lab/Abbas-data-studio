package com.example.feature.formatting

import com.example.core.ChangePreview
import com.example.core.ColumnFormatRule
import com.example.core.CurrencyFormatChoice
import com.example.core.DateFormatChoice
import com.example.core.FormattingTemplate
import com.example.core.MergeColumnsOp
import com.example.core.NumberFormatChoice
import com.example.core.SplitColumnOp
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.core.TextFormatChoice
import com.example.model.DataFrame
import java.text.DecimalFormat
import java.util.Locale

/**
 * Pure Kotlin logic for Module 3: Formatting.
 * Applies date, number, currency, and text formats, plus split, merge, rename,
 * and reusable FormattingTemplate presets — always via Preview -> Approve -> Apply -> Undo.
 */
object FormattingEngine {

    fun buildPreview(
        frame: DataFrame,
        columnRules: List<ColumnFormatRule>,
        renames: Map<String, String> = emptyMap(),
        splitOp: SplitColumnOp? = null,
        mergeOp: MergeColumnsOp? = null,
        actionTitle: String = "Apply Formatting"
    ): ChangePreview {
        val beforeStats = StudioMath.computeDatasetStats(frame)
        val rulesByCol = columnRules.associateBy { it.columnName }

        // 1. Format cell values in place
        var cols = frame.columns.toMutableList()
        var rows = frame.rows.map { r ->
            cols.indices.map { cIdx ->
                val colName = cols[cIdx]
                val raw = r.getOrNull(cIdx).orEmpty()
                val rule = rulesByCol[colName]
                if (rule == null || raw.isBlank()) raw else formatCell(raw, rule)
            }.toMutableList()
        }.toMutableList()

        val notes = mutableListOf<String>()
        val formattedCount = columnRules.count {
            it.dateFormat != DateFormatChoice.KEEP ||
                it.numberFormat != NumberFormatChoice.KEEP ||
                it.currencyFormat != CurrencyFormatChoice.NONE ||
                it.textFormat != TextFormatChoice.KEEP
        }
        if (formattedCount > 0) notes.add("formatted $formattedCount column(s)")

        // 2. Optional Split Column
        if (splitOp != null && splitOp.sourceColumn in cols && splitOp.delimiter.isNotEmpty() &&
            splitOp.firstName.isNotBlank() && splitOp.secondName.isNotBlank()
        ) {
            val sIdx = cols.indexOf(splitOp.sourceColumn)
            cols.add(sIdx + 1, splitOp.firstName.trim())
            cols.add(sIdx + 2, splitOp.secondName.trim())
            rows.forEach { row ->
                val src = row.getOrNull(sIdx).orEmpty()
                val parts = src.split(splitOp.delimiter, limit = 2)
                row.add(sIdx + 1, parts.getOrNull(0)?.trim().orEmpty())
                row.add(sIdx + 2, parts.getOrNull(1)?.trim().orEmpty())
            }
            notes.add("split '${splitOp.sourceColumn}' into '${splitOp.firstName}' & '${splitOp.secondName}'")
        }

        // 3. Optional Merge Columns
        if (mergeOp != null && mergeOp.firstColumn in cols && mergeOp.secondColumn in cols &&
            mergeOp.targetName.isNotBlank()
        ) {
            val aIdx = cols.indexOf(mergeOp.firstColumn)
            val bIdx = cols.indexOf(mergeOp.secondColumn)
            cols.add(mergeOp.targetName.trim())
            rows.forEach { row ->
                val a = row.getOrNull(aIdx).orEmpty().trim()
                val b = row.getOrNull(bIdx).orEmpty().trim()
                val merged = when {
                    a.isEmpty() -> b
                    b.isEmpty() -> a
                    else -> "$a${mergeOp.separator}$b"
                }
                row.add(merged)
            }
            if (mergeOp.dropOriginals && aIdx != bIdx) {
                val dropIndices = listOf(aIdx, bIdx).sortedDescending()
                dropIndices.forEach { dIdx ->
                    cols.removeAt(dIdx)
                    rows.forEach { it.removeAt(dIdx) }
                }
            }
            notes.add("merged '${mergeOp.firstColumn}' + '${mergeOp.secondColumn}' → '${mergeOp.targetName}'")
        }

        // 4. Optional Renames
        val activeRenames = renames.filter { (k, v) -> k in cols && v.isNotBlank() && v.trim() != k }
        if (activeRenames.isNotEmpty()) {
            cols = cols.map { c -> activeRenames[c]?.trim() ?: c }.toMutableList()
            notes.add("renamed ${activeRenames.size} column(s)")
        }

        val candidate = DataFrame(
            columns = cols,
            rows = rows.map { it.toList() },
            sheetName = frame.sheetName
        )
        val afterStats = StudioMath.computeDatasetStats(candidate)
        val (cellsChanged, sampleDiffs) = StudioMath.buildCellDiffs(frame, candidate)

        return ChangePreview(
            module = StudioModule.FORMATTING,
            actionTitle = actionTitle,
            description = notes.joinToString(", ").ifBlank { "No formatting changes configured yet." },
            beforeStats = beforeStats,
            afterStats = afterStats,
            sampleDiffs = sampleDiffs,
            rowsAdded = 0,
            rowsRemoved = 0,
            cellsChanged = cellsChanged,
            treatmentNote = notes.joinToString(" · ").ifBlank { "Blanks preserved unchanged" },
            candidateFrame = candidate
        )
    }

    fun applyTemplate(frame: DataFrame, template: FormattingTemplate): ChangePreview = buildPreview(
        frame = frame,
        columnRules = template.columnRules,
        renames = template.renames,
        splitOp = template.splitOp,
        mergeOp = template.mergeOp,
        actionTitle = "Apply Template: ${template.name}"
    )

    private fun formatCell(raw: String, rule: ColumnFormatRule): String {
        var value = raw
        if (rule.textFormat != TextFormatChoice.KEEP) {
            value = StudioMath.applyTextFormat(value, rule.textFormat)
        }
        if (rule.dateFormat != DateFormatChoice.KEEP) {
            val iso = StudioMath.parseDateIso(value)
            if (iso != null) value = StudioMath.formatIsoDate(iso, rule.dateFormat)
        }
        if (rule.numberFormat != NumberFormatChoice.KEEP || rule.currencyFormat != CurrencyFormatChoice.NONE) {
            val num = StudioMath.parseNumeric(value)
            if (num != null && num.isFinite()) {
                val formattedNum = when (rule.numberFormat) {
                    NumberFormatChoice.INTEGER -> DecimalFormat("#,##0").format(Math.rint(num))
                    NumberFormatChoice.TWO_DECIMALS -> DecimalFormat("#,##0.00").format(num)
                    NumberFormatChoice.NO_COMMAS_2DEC -> String.format(Locale.ROOT, "%.2f", num)
                    NumberFormatChoice.KEEP -> if (rule.currencyFormat != CurrencyFormatChoice.NONE) {
                        DecimalFormat("#,##0.##").format(num)
                    } else value
                }
                value = if (rule.currencyFormat != CurrencyFormatChoice.NONE) {
                    if (num < 0) "-${rule.currencyFormat.prefix}${formattedNum.removePrefix("-")}"
                    else "${rule.currencyFormat.prefix}$formattedNum"
                } else formattedNum
            }
        }
        return value
    }
}
