package com.example.core

import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Pure deterministic calculation engine for Abbasi Data Studio.
 * All numbers are computed strictly in Kotlin — NEVER guessed by AI.
 * Blanks and non-numeric values are explicitly counted and reported.
 */
object StudioMath {

    private val monthShortNames = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    fun parseNumeric(raw: String): Double? = ValueParsers.parseNumber(raw)

    fun parseDateIso(raw: String, preferMonthFirst: Boolean = false): String? =
        ValueParsers.parseDateToIso(raw, preferMonthFirst = preferMonthFirst, allowExcelSerial = false)

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val n = sorted.size
        return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0
    }

    fun iqrBounds(values: List<Double>): Pair<Double, Double>? {
        if (values.size < 4) return null
        val sorted = values.sorted()
        val q1 = percentile(sorted, 25.0)
        val q3 = percentile(sorted, 75.0)
        val iqr = q3 - q1
        if (iqr <= 1e-12) return null
        return (q1 - 1.5 * iqr) to (q3 + 1.5 * iqr)
    }

    fun percentile(sorted: List<Double>, pct: Double): Double {
        if (sorted.isEmpty()) return 0.0
        if (sorted.size == 1) return sorted[0]
        val pos = (pct / 100.0) * (sorted.size - 1)
        val lo = pos.toInt()
        val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
        val frac = pos - lo
        return sorted[lo] + frac * (sorted[hi] - sorted[lo])
    }

    fun computeColumnTotal(frame: DataFrame, colIndex: Int): NumericTotalSnapshot {
        val colName = frame.columns.getOrNull(colIndex).orEmpty()
        val nums = ArrayList<Double>()
        var blanks = 0
        var excludedText = 0
        for (row in frame.rows) {
            val raw = row.getOrNull(colIndex)?.trim().orEmpty()
            if (raw.isEmpty()) {
                blanks++
            } else {
                val n = parseNumeric(raw)
                if (n != null && n.isFinite()) nums.add(n) else excludedText++
            }
        }
        val sum = nums.sum()
        val mean = if (nums.isNotEmpty()) sum / nums.size else 0.0
        val med = median(nums)
        return NumericTotalSnapshot(
            column = colName,
            validCount = nums.size,
            blankCount = blanks,
            excludedTextCount = excludedText,
            sum = sum,
            mean = mean,
            median = med
        )
    }

    fun groupBySum(frame: DataFrame, categoryCol: String, valueCol: String): LinkedHashMap<String, Double> {
        val catIdx = frame.columns.indexOf(categoryCol)
        val valIdx = frame.columns.indexOf(valueCol)
        val out = linkedMapOf<String, Double>()
        if (catIdx < 0 || valIdx < 0) return out
        for (row in frame.rows) {
            val rawVal = row.getOrNull(valIdx)?.trim().orEmpty()
            val v = parseNumeric(rawVal) ?: continue // skip blanks/non-numeric explicitly
            val key = row.getOrNull(catIdx)?.trim().orEmpty().ifEmpty { "(Blank)" }
            out[key] = (out[key] ?: 0.0) + v
        }
        return out
    }

    fun groupByMonthSum(frame: DataFrame, dateCol: String, valueCol: String): LinkedHashMap<String, Double> {
        val dIdx = frame.columns.indexOf(dateCol)
        val vIdx = frame.columns.indexOf(valueCol)
        val tmp = sortedMapOf<String, Double>()
        if (dIdx < 0 || vIdx < 0) return linkedMapOf()
        for (row in frame.rows) {
            val iso = parseDateIso(row.getOrNull(dIdx).orEmpty()) ?: continue
            val v = parseNumeric(row.getOrNull(vIdx).orEmpty()) ?: continue
            val ym = iso.take(7)
            tmp[ym] = (tmp[ym] ?: 0.0) + v
        }
        return LinkedHashMap(tmp)
    }

    fun computeDatasetStats(frame: DataFrame): DatasetSummaryStats {
        if (frame.columns.isEmpty()) {
            return DatasetSummaryStats(0, 0, 0, 0, emptyList())
        }
        var blanks = 0
        val seen = HashSet<String>()
        var dupCount = 0
        for (row in frame.rows) {
            val nonBlank = row.any { it.isNotBlank() }
            if (nonBlank) {
                val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
                if (!seen.add(sig)) dupCount++
            }
            for (c in frame.columns.indices) {
                if (row.getOrNull(c).isNullOrBlank()) blanks++
            }
        }
        val types = ValueParsers.inferColumnTypes(frame)
        val numericTotals = frame.columns.indices.mapNotNull { cIdx ->
            val col = frame.columns[cIdx]
            val t = types[col]
            if (t == ColumnType.NUMBER || t == ColumnType.CURRENCY) {
                if (ValueParsers.isIdentifierColumn(col)) null
                else computeColumnTotal(frame, cIdx)
            } else null
        }
        return DatasetSummaryStats(
            rowCount = frame.rowCount,
            colCount = frame.colCount,
            blankCellCount = blanks,
            exactDuplicateRowCount = dupCount,
            numericTotals = numericTotals
        )
    }

    fun computeTotalsLine(frame: DataFrame): String {
        val stats = computeDatasetStats(frame)
        val parts = stats.numericTotals.take(3).map {
            "${it.column}: ${formatCleanNumber(it.sum)} (n=${it.validCount})"
        }
        return if (parts.isEmpty()) "${stats.rowCount} rows" else "${stats.rowCount} rows | " + parts.joinToString(", ")
    }

    fun buildCellDiffs(before: DataFrame, after: DataFrame, limit: Int = 12): Pair<Int, List<CellDiffSample>> {
        val maxRows = minOf(before.rowCount, after.rowCount)
        val sharedCols = before.columns.filter { it in after.columns }
        val diffs = mutableListOf<CellDiffSample>()
        var changedCount = 0
        for (col in sharedCols) {
            val bIdx = before.columns.indexOf(col)
            val aIdx = after.columns.indexOf(col)
            for (r in 0 until maxRows) {
                val bv = before.rows[r].getOrNull(bIdx).orEmpty()
                val av = after.rows[r].getOrNull(aIdx).orEmpty()
                if (bv != av) {
                    changedCount++
                    if (diffs.size < limit) {
                        diffs.add(CellDiffSample(rowNumber = r + 1, column = col, before = bv.ifEmpty { "(blank)" }, after = av.ifEmpty { "(blank)" }))
                    }
                }
            }
        }
        return changedCount to diffs
    }

    fun inferFieldType(colName: String, colType: ColumnType): FieldType = when (colType) {
        ColumnType.CURRENCY -> FieldType.CURRENCY
        ColumnType.NUMBER -> FieldType.NUMBER
        ColumnType.DATE -> FieldType.DATE
        ColumnType.BOOLEAN -> FieldType.BOOLEAN
        else -> {
            val lower = colName.lowercase(Locale.ROOT)
            if (lower.contains("pct") || lower.contains("percent") || lower.contains("%")) FieldType.PERCENT
            else FieldType.TEXT
        }
    }

    fun formatCleanNumber(value: Double): String {
        if (!value.isFinite()) return "0"
        return if (abs(value - Math.rint(value)) < 1e-9 && abs(value) < 1e15) {
            DecimalFormat("#,##0").format(Math.rint(value))
        } else {
            DecimalFormat("#,##0.##").format(value)
        }
    }

    fun formatIsoDate(iso: String, choice: DateFormatChoice): String {
        if (choice == DateFormatChoice.KEEP || choice == DateFormatChoice.ISO) return iso
        val parts = iso.split("-")
        if (parts.size != 3) return iso
        val y = parts[0]
        val m = parts[1].toIntOrNull() ?: return iso
        val d = parts[2]
        return when (choice) {
            DateFormatChoice.DMY_SLASH -> "$d/${parts[1]}/$y"
            DateFormatChoice.MDY_SLASH -> "${parts[1]}/$d/$y"
            DateFormatChoice.DD_MON_YYYY -> {
                val mName = monthShortNames.getOrNull(m - 1) ?: return iso
                "$d $mName $y"
            }
            else -> iso
        }
    }

    fun applyTextFormat(raw: String, choice: TextFormatChoice): String {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        return when (choice) {
            TextFormatChoice.KEEP -> raw
            TextFormatChoice.TRIM -> trimmed
            TextFormatChoice.TITLE_CASE -> ValueParsers.toTitleCase(trimmed)
            TextFormatChoice.UPPER -> trimmed.uppercase(Locale.ROOT)
            TextFormatChoice.LOWER -> trimmed.lowercase(Locale.ROOT)
        }
    }
}
