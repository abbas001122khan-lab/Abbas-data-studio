package com.example.workers

import com.example.model.ColumnType
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.WarningSeverity
import com.example.model.WorkerName
import com.example.model.WorkerOptions
import com.example.model.WorkerResult
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/**
 * 1. ENTRY WORKER — pure function, never mutates input.
 * Trims whitespace, normalizes headers, removes blank leading/trailing rows, realigns ragged rows.
 */
object EntryWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Entry: started (${input.rowCount} rows, ${input.colCount} cols)")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()

        if (input.columns.isEmpty()) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.ENTRY,
                    severity = WarningSeverity.HIGH,
                    message = "No column headers found in input data."
                )
            )
            return WorkerResult(input.deepCopy(), changes, logs, warnings)
        }

        // Normalize headers (lowercase, spaces -> _, unique)
        val used = mutableMapOf<String, Int>()
        val newHeaders = mutableListOf<String>()
        var renamedCount = 0
        input.columns.forEachIndexed { idx, rawHeader ->
            val trimmed = rawHeader.trim()
            val base = ValueParsers.normalizeHeader(trimmed, idx)
            val seen = used.getOrDefault(base, 0)
            used[base] = seen + 1
            val finalName = if (seen == 0) base else "${base}_${seen + 1}"
            if (finalName != rawHeader) renamedCount++
            newHeaders.add(finalName)
        }
        if (renamedCount > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.ENTRY,
                    type = "normalize_headers",
                    description = if (isUrdu) "$renamedCount کالم کے نام درست کیے گئے" else "Normalized $renamedCount column names",
                    descriptionEn = "Normalized $renamedCount column names (lowercase, underscores)",
                    before = input.columns.take(5).joinToString(", "),
                    after = newHeaders.take(5).joinToString(", ")
                )
            )
            logs.add("Entry: $renamedCount headers normalized")
        }

        // Trim blank leading/trailing rows & realign width
        val targetCols = newHeaders.size
        var trimmedCells = 0
        var realignedRows = 0
        val mappedRows = input.rows.map { row ->
            if (row.size != targetCols) realignedRows++
            (0 until targetCols).map { cIdx ->
                val raw = row.getOrNull(cIdx).orEmpty()
                val trimmed = raw.trim()
                if (trimmed != raw) trimmedCells++
                trimmed
            }
        }.dropWhile { r -> r.all { it.isEmpty() } }
            .dropLastWhile { r -> r.all { it.isEmpty() } }

        val removedEdgeBlankRows = (input.rows.size - mappedRows.size).coerceAtLeast(0)
        if (removedEdgeBlankRows > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.ENTRY,
                    type = "trim_edge_rows",
                    description = if (isUrdu) "$removedEdgeBlankRows خالی شروع/آخر کی قطاریں ہٹائی گئیں" else "Removed $removedEdgeBlankRows blank leading/trailing rows",
                    descriptionEn = "Removed $removedEdgeBlankRows blank leading/trailing rows",
                    before = "${input.rows.size} rows",
                    after = "${mappedRows.size} rows"
                )
            )
        }
        if (trimmedCells > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.ENTRY,
                    type = "trim_cells",
                    description = if (isUrdu) "$trimmedCells سیلز سے اضافی اسپیس ختم کی گئی" else "Trimmed extra whitespace in $trimmedCells cells",
                    descriptionEn = "Trimmed extra whitespace in $trimmedCells cells"
                )
            )
            logs.add("Entry: trimmed whitespace in $trimmedCells cells")
        }
        if (realignedRows > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.ENTRY,
                    type = "realign_rows",
                    description = if (isUrdu) "$realignedRows بے ترتیب قطاروں کو برابر کیا گیا" else "Realigned $realignedRows misaligned rows",
                    descriptionEn = "Realigned $realignedRows misaligned rows to $targetCols columns"
                )
            )
            logs.add("Entry: realigned $realignedRows rows")
        }

        val outFrame = DataFrame(
            columns = newHeaders,
            rows = mappedRows,
            sheetName = input.sheetName
        )
        val inferred = ValueParsers.inferColumnTypes(outFrame)
        logs.add("Entry: completed (${outFrame.rowCount} rows)")
        return WorkerResult(
            output = outFrame.copy(columnTypes = inferred),
            changes = changes,
            logs = logs,
            warnings = warnings
        )
    }
}

/**
 * 2. CLEANING WORKER — pure function, never mutates input.
 * Removes empty rows/columns, exact duplicate rows, fills missing values (mean/mode/nearest/Unknown),
 * and emits warnings for negative prices, future dates (> today + 1 year), and >100x median outliers.
 */
object CleaningWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Cleaning: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()

        // 1. Remove fully empty rows
        val nonEmptyRows = input.rows.filter { r -> r.any { it.isNotBlank() } }
        val emptyRowCount = input.rows.size - nonEmptyRows.size
        if (emptyRowCount > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.CLEANING,
                    type = "remove_empty_rows",
                    description = if (isUrdu) "$emptyRowCount مکمل خالی قطاریں ہٹائی گئیں" else "Removed $emptyRowCount fully empty rows",
                    descriptionEn = "Removed $emptyRowCount fully empty rows"
                )
            )
            logs.add("Cleaning: removed $emptyRowCount empty rows")
        }

        val colsAfterDrop: List<String>
        var rowsAfterDrop: List<List<String>>
        if (options.dropEmptyRowsCols) {
            val keepColIndices = input.columns.indices.filter { cIdx ->
                nonEmptyRows.any { row -> row.getOrNull(cIdx)?.isNotBlank() == true }
            }
            val removedColNames = input.columns.indices.filterNot { it in keepColIndices }.map { input.columns[it] }
            colsAfterDrop = keepColIndices.map { input.columns[it] }
            rowsAfterDrop = nonEmptyRows.map { row -> keepColIndices.map { row.getOrNull(it).orEmpty() } }
            if (removedColNames.isNotEmpty()) {
                changes.add(
                    DataChange(
                        worker = WorkerName.CLEANING,
                        type = "remove_empty_cols",
                        description = if (isUrdu) "${removedColNames.size} خالی کالم ہٹائے گئے" else "Removed ${removedColNames.size} empty columns",
                        descriptionEn = "Removed ${removedColNames.size} empty columns: ${removedColNames.joinToString(", ")}"
                    )
                )
                logs.add("Cleaning: removed ${removedColNames.size} empty columns")
            }
        } else {
            colsAfterDrop = input.columns.toList()
            rowsAfterDrop = nonEmptyRows
        }

        // 3. Remove exact duplicate rows
        if (options.removeDuplicates) {
            val seen = mutableSetOf<String>()
            val deduped = mutableListOf<List<String>>()
            var dupCount = 0
            for (row in rowsAfterDrop) {
                val key = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
                if (seen.add(key)) deduped.add(row) else dupCount++
            }
            if (dupCount > 0) {
                changes.add(
                    DataChange(
                        worker = WorkerName.CLEANING,
                        type = "remove_duplicates",
                        description = if (isUrdu) "$dupCount ڈپلیکیٹ قطاریں ہٹائی گئیں" else "Removed $dupCount exact duplicate rows",
                        descriptionEn = "Removed $dupCount exact duplicate rows",
                        before = "${rowsAfterDrop.size} rows",
                        after = "${deduped.size} rows"
                    )
                )
                logs.add("Cleaning: removed $dupCount duplicates")
                rowsAfterDrop = deduped
            }
        }

        // 4. Algorithmic Problem Fixer (Excel formula errors, junk placeholders, verified formulas/lookups, spelling typos)
        val pfResult = ProblemFixer.run(
            input = DataFrame(colsAfterDrop, rowsAfterDrop, input.sheetName),
            isUrdu = isUrdu
        )
        changes.addAll(pfResult.changes)
        logs.addAll(pfResult.logs)
        warnings.addAll(pfResult.warnings)
        rowsAfterDrop = pfResult.frame.rows

        // 5. Infer column types & respect explicit fillEmptyCells option (default: false — never invent data silently)
        val interim = DataFrame(colsAfterDrop, rowsAfterDrop, input.sheetName)
        val types = ValueParsers.inferColumnTypes(interim)
        val mutableRows = rowsAfterDrop.map { it.toMutableList() }.toMutableList()
        var totalBlankCells = 0
        for (rIdx in mutableRows.indices) {
            for (cIdx in colsAfterDrop.indices) {
                if (mutableRows[rIdx][cIdx].isBlank()) totalBlankCells++
            }
        }

        if (options.fillEmptyCells && totalBlankCells > 0) {
            val colFillValues = mutableMapOf<Int, String>()
            colsAfterDrop.forEachIndexed { cIdx, colName ->
                if (ValueParsers.isIdentifierColumn(colName)) return@forEachIndexed
                val colValues = rowsAfterDrop.map { it.getOrNull(cIdx).orEmpty().trim() }
                val nonBlank = colValues.filter { it.isNotEmpty() }
                when (types[colName]) {
                    ColumnType.NUMBER, ColumnType.CURRENCY -> {
                        val nums = nonBlank.mapNotNull { ValueParsers.parseNumber(it) }
                        if (nums.isNotEmpty()) {
                            val mean = nums.average()
                            colFillValues[cIdx] = String.format(Locale.ROOT, "%.2f", mean).removeSuffix(".00")
                        }
                    }
                    ColumnType.DATE -> {
                        nonBlank.firstOrNull()?.let { colFillValues[cIdx] = it }
                    }
                    else -> {
                        nonBlank.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key?.let {
                            colFillValues[cIdx] = it
                        }
                    }
                }
            }

            var filledCells = 0
            for (rIdx in mutableRows.indices) {
                for (cIdx in colsAfterDrop.indices) {
                    if (mutableRows[rIdx][cIdx].isBlank()) {
                        val colName = colsAfterDrop[cIdx]
                        if (ValueParsers.isIdentifierColumn(colName)) continue
                        val fill = if (types[colName] == ColumnType.DATE) {
                            findNearestNonBlank(mutableRows, rIdx, cIdx) ?: colFillValues[cIdx]
                        } else {
                            colFillValues[cIdx]
                        }
                        if (fill != null) {
                            mutableRows[rIdx][cIdx] = fill
                            filledCells++
                        }
                    }
                }
            }
            if (filledCells > 0) {
                changes.add(
                    DataChange(
                        worker = WorkerName.CLEANING,
                        type = "fill_empty_cells",
                        description = if (isUrdu) "$filledCells خالی سیل پر کیے گئے (اوسط / موڈ / قریبی تاریخ)" else "Filled $filledCells empty cells (mean/mode/nearest date)",
                        descriptionEn = "Filled $filledCells empty cells using mean/mode/nearest date"
                    )
                )
                logs.add("Cleaning: filled $filledCells empty cells")
            }
        } else if (totalBlankCells > 0) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CLEANING,
                    severity = WarningSeverity.INFO,
                    message = "Kept $totalBlankCells blank cell(s) unchanged (no silent imputation).",
                    fixable = false
                )
            )
            logs.add("Cleaning: preserved $totalBlankCells blank cells unchanged")
        }

        // 6. Warnings: negative prices, future dates (> today + 1 year), outliers (> 100x median)
        val oneYearAheadDay = (Calendar.getInstance().apply { add(Calendar.YEAR, 1) }.timeInMillis) / 86_400_000L
        colsAfterDrop.forEachIndexed { cIdx, colName ->
            val colType = types[colName]
            if (colType == ColumnType.CURRENCY || colType == ColumnType.NUMBER) {
                val nums = mutableRows.mapNotNull { ValueParsers.parseNumber(it[cIdx]) }
                if (colType == ColumnType.CURRENCY) {
                    val negCount = nums.count { it < 0 }
                    if (negCount > 0) {
                        warnings.add(
                            DataWarning(
                                worker = WorkerName.CLEANING,
                                severity = WarningSeverity.HIGH,
                                message = "Found $negCount negative price/amount values in '$colName'.",
                                fixable = true,
                                fixKey = "abs_neg:$colName"
                            )
                        )
                    }
                }
                if (nums.size >= 4) {
                    val sorted = nums.map { abs(it) }.sorted()
                    val median = sorted[sorted.size / 2]
                    if (median > 0.0) {
                        val outliers = sorted.count { it > median * 100.0 }
                        if (outliers > 0) {
                            warnings.add(
                                DataWarning(
                                    worker = WorkerName.CLEANING,
                                    severity = WarningSeverity.MEDIUM,
                                    message = "Found $outliers extreme outlier(s) (>100x median) in '$colName'.",
                                    fixable = false
                                )
                            )
                        }
                    }
                }
            }
            if (colType == ColumnType.DATE) {
                val futureCount = mutableRows.count { row ->
                    val iso = ValueParsers.parseDateToIso(row[cIdx]) ?: return@count false
                    val day = ValueParsers.isoToEpochDay(iso) ?: return@count false
                    day > oneYearAheadDay
                }
                if (futureCount > 0) {
                    warnings.add(
                        DataWarning(
                            worker = WorkerName.CLEANING,
                            severity = WarningSeverity.MEDIUM,
                            message = "Found $futureCount future date(s) (>1 year ahead) in '$colName'.",
                            fixable = false
                        )
                    )
                }
            }
        }

        val cleanedFrame = DataFrame(
            columns = colsAfterDrop,
            rows = mutableRows.map { it.toList() },
            sheetName = input.sheetName,
            columnTypes = types
        )
        logs.add("Cleaning: completed (${cleanedFrame.rowCount} rows, ${warnings.size} warnings)")
        return WorkerResult(cleanedFrame, changes, logs, warnings)
    }

    private fun findNearestNonBlank(rows: List<MutableList<String>>, rowIdx: Int, colIdx: Int): String? {
        for (offset in 1..rows.size) {
            val prev = rowIdx - offset
            if (prev >= 0 && rows[prev][colIdx].isNotBlank()) return rows[prev][colIdx]
            val next = rowIdx + offset
            if (next < rows.size && rows[next][colIdx].isNotBlank()) return rows[next][colIdx]
        }
        return null
    }
}

/**
 * 3. FORMATTING WORKER — pure function, never mutates input.
 * Converts dates to ISO 8601, strips currency symbols/commas/parentheses, formats text casing.
 */
object FormattingWorker {
    fun run(input: DataFrame, options: WorkerOptions): WorkerResult {
        val isUrdu = options.languageCode == "ur"
        val logs = mutableListOf("Formatting: started")
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()

        if (!options.fixPricesAndDates) {
            logs.add("Formatting: skipped price/date conversion by user choice")
            return WorkerResult(input.deepCopy(), changes, logs, warnings)
        }

        val types = input.columnTypes.ifEmpty { ValueParsers.inferColumnTypes(input) }
        val rows = input.rows.map { it.toMutableList() }
        var fixedDates = 0
        var fixedNumbers = 0
        var formattedTexts = 0

        input.columns.forEachIndexed { cIdx, colName ->
            val colType = types[colName] ?: ColumnType.TEXT
            val colValues = rows.map { it.getOrNull(cIdx).orEmpty() }
            val preferMonthFirst = ValueParsers.detectPreferMonthFirst(colValues)
            if (colType == ColumnType.DATE && ValueParsers.isAmbiguousDateFormat(colValues)) {
                warnings.add(
                    DataWarning(
                        worker = WorkerName.FORMATTING,
                        severity = WarningSeverity.INFO,
                        message = "Column '$colName' has ambiguous DD/MM vs MM/DD dates (defaulted to DD/MM).",
                        fixable = false
                    )
                )
            }
            val isNameCol = listOf("name", "customer", "client", "city", "country", "product", "category", "channel").any {
                colName.lowercase(Locale.ROOT).contains(it)
            }

            rows.forEach { row ->
                val raw = row.getOrNull(cIdx).orEmpty()
                when (colType) {
                    ColumnType.DATE -> {
                        val iso = ValueParsers.parseDateToIso(raw, preferMonthFirst, allowExcelSerial = false)
                        if (iso != null && iso != raw) {
                            row[cIdx] = iso
                            fixedDates++
                        }
                    }
                    ColumnType.CURRENCY, ColumnType.NUMBER -> {
                        val trimmedRaw = raw.trim()
                        val num = ValueParsers.parseNumber(trimmedRaw)
                        if (num != null) {
                            val formatted = if (trimmedRaw.endsWith("%")) {
                                val pctDisplay = ValueParsers.formatPlainNumber(num * 100.0, maxDecimals = 4)
                                "$pctDisplay%"
                            } else {
                                ValueParsers.formatPlainNumber(num, maxDecimals = 6)
                            }
                            if (formatted != raw) {
                                row[cIdx] = formatted
                                fixedNumbers++
                            }
                        }
                    }
                    ColumnType.TEXT -> {
                        val collapsed = raw.trim().replace(Regex("\\s+"), " ")
                        val cased = if (isNameCol && collapsed.isNotEmpty() && !collapsed.all { it.isUpperCase() && it.lengthCode() <= 3 }) {
                            ValueParsers.toTitleCase(collapsed)
                        } else {
                            collapsed
                        }
                        if (cased != raw) {
                            row[cIdx] = cased
                            formattedTexts++
                        }
                    }
                    else -> Unit
                }
            }
        }

        if (fixedDates > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.FORMATTING,
                    type = "format_dates",
                    description = if (isUrdu) "$fixedDates تاریخیں ISO فارمیٹ میں تبدیل ہوئیں" else "Fixed $fixedDates dates to ISO 8601 (YYYY-MM-DD)",
                    descriptionEn = "Fixed $fixedDates dates to ISO 8601 format"
                )
            )
            logs.add("Formatting: $fixedDates dates standardized to ISO")
        }
        if (fixedNumbers > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.FORMATTING,
                    type = "format_numbers",
                    description = if (isUrdu) "$fixedNumbers قیمتیں/نمبر صاف کیے گئے ($ اور کامے ہٹائے گئے)" else "Cleaned $fixedNumbers prices/numbers (stripped symbols & commas)",
                    descriptionEn = "Cleaned $fixedNumbers prices/numbers (currency symbols and commas removed)"
                )
            )
            logs.add("Formatting: $fixedNumbers prices/numbers normalized")
        }
        if (formattedTexts > 0) {
            changes.add(
                DataChange(
                    worker = WorkerName.FORMATTING,
                    type = "format_text",
                    description = if (isUrdu) "$formattedTexts ٹیکسٹ سیلز کی فارمیٹنگ بہتر ہوئی" else "Standardized casing/spacing in $formattedTexts text cells",
                    descriptionEn = "Standardized casing and spacing in $formattedTexts text cells"
                )
            )
            logs.add("Formatting: $formattedTexts text values cleaned")
        }

        val outFrame = DataFrame(
            columns = input.columns.toList(),
            rows = rows.map { it.toList() },
            sheetName = input.sheetName,
            columnTypes = types
        )
        logs.add("Formatting: completed")
        return WorkerResult(outFrame, changes, logs, warnings)
    }

    private fun Char.lengthCode(): Int = 1
}
