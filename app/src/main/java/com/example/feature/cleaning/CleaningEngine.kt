package com.example.feature.cleaning

import com.example.core.BlankHandling
import com.example.core.ChangePreview
import com.example.core.CleaningPlan
import com.example.core.ColumnProfile
import com.example.core.DatasetProfileReport
import com.example.core.DuplicateHandling
import com.example.core.OutlierHandling
import com.example.core.PlainError
import com.example.core.SpaceCaseHandling
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.data.parsers.CsvParser
import com.example.data.parsers.XlsxParser
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.io.File
import java.util.Locale
import kotlin.math.abs

sealed class RawImportResult {
    data class Success(
        val sheets: List<String>,
        val selectedSheet: String,
        val rawRows: List<List<String>> // includes header row + data rows
    ) : RawImportResult()

    data class Cancelled(val message: String) : RawImportResult()
    data class Failure(val error: PlainError) : RawImportResult()
}

/**
 * Pure Kotlin logic for Module 2: Cleaning.
 * Handles CSV/XLSX import (encoding, delimiters, multi-sheet, cancel support, plain errors),
 * header selection, profiling, blanks, exact duplicates, spaces/casing, wrong types, outliers,
 * and exact preview/apply/undo diffs.
 */
object CleaningEngine {

    private val supportedExtensions = setOf("csv", "tsv", "txt", "xlsx", "xlsm")

    fun inspectAndReadFile(
        file: File,
        requestedSheet: String? = null,
        isCancelled: () -> Boolean = { false }
    ): RawImportResult {
        if (isCancelled()) return RawImportResult.Cancelled("Import cancelled. No changes were made.")
        if (!file.exists()) {
            return RawImportResult.Failure(
                PlainError(
                    title = "File not found",
                    message = "The selected file could not be found on this device.",
                    suggestedFix = "Pick the file again from your Downloads or Drive folder."
                )
            )
        }
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext !in supportedExtensions) {
            return RawImportResult.Failure(
                PlainError(
                    title = "Unsupported file type (.$ext)",
                    message = "Cleaning supports CSV, TSV, TXT, and XLSX spreadsheets.",
                    suggestedFix = "Save your file as .xlsx or .csv first, or use Image/PDF to Excel (Module 9)."
                )
            )
        }
        if (file.length() == 0L) {
            return RawImportResult.Failure(
                PlainError(
                    title = "File is empty",
                    message = "'${file.name}' has 0 bytes and contains no data.",
                    suggestedFix = "Check that the export finished properly and select a non-empty file."
                )
            )
        }
        return try {
            if (isCancelled()) return RawImportResult.Cancelled("Import cancelled.")
            if (ext == "xlsx" || ext == "xlsm") {
                val sheets = XlsxParser.listSheets(file)
                val target = if (!requestedSheet.isNullOrBlank() && requestedSheet in sheets) requestedSheet else sheets.firstOrNull().orEmpty()
                val parsed = XlsxParser.parseSheet(file, target)
                if (isCancelled()) return RawImportResult.Cancelled("Import cancelled.")
                if (parsed.columns.isEmpty()) {
                    RawImportResult.Failure(
                        PlainError(
                            title = "Sheet '$target' is empty",
                            message = "No rows or headers were found in this worksheet.",
                            suggestedFix = "Try choosing a different sheet or confirm the file is not password-protected."
                        )
                    )
                } else {
                    val allRows = ArrayList<List<String>>(parsed.rowCount + 1)
                    allRows.add(parsed.columns)
                    allRows.addAll(parsed.rows)
                    RawImportResult.Success(sheets, target, allRows)
                }
            } else {
                val parsed = CsvParser.parseFile(file, file.nameWithoutExtension.ifBlank { "CSV" })
                if (isCancelled()) return RawImportResult.Cancelled("Import cancelled.")
                if (parsed.columns.isEmpty()) {
                    RawImportResult.Failure(
                        PlainError(
                            title = "No table data found",
                            message = "The text file did not contain any non-empty rows.",
                            suggestedFix = "Open the file to verify it has comma, semicolon, tab, or pipe-separated rows."
                        )
                    )
                } else {
                    val allRows = ArrayList<List<String>>(parsed.rowCount + 1)
                    allRows.add(parsed.columns)
                    allRows.addAll(parsed.rows)
                    RawImportResult.Success(listOf(parsed.sheetName), parsed.sheetName, allRows)
                }
            }
        } catch (e: OutOfMemoryError) {
            RawImportResult.Failure(
                PlainError(
                    title = "Not enough memory for this file",
                    message = "The device ran low on memory while reading '${file.name}'.",
                    suggestedFix = "Close other apps, split the file into smaller CSV parts, or convert XLSX to CSV first."
                )
            )
        } catch (e: Exception) {
            RawImportResult.Failure(
                PlainError(
                    title = "Could not read '${file.name}'",
                    message = "The file appears corrupted or invalid (${e.message ?: e.javaClass.simpleName}).",
                    suggestedFix = "Re-export the file as UTF-8 CSV or standard Excel (.xlsx) and try again."
                )
            )
        }
    }

    /**
     * Converts raw imported rows into a DataFrame using the user-chosen 0-based headerRowIndex.
     * Rows above the header row are excluded (explicitly visible in preview).
     */
    fun buildFrameWithHeader(rawRows: List<List<String>>, headerRowIndex: Int, sheetName: String): DataFrame {
        if (rawRows.isEmpty()) return DataFrame.EMPTY
        val safeHeaderIdx = headerRowIndex.coerceIn(0, rawRows.lastIndex)
        val maxCols = rawRows.drop(safeHeaderIdx).maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        val headerRow = rawRows[safeHeaderIdx]
        val headers = (0 until maxCols).map { i ->
            headerRow.getOrNull(i)?.trim().orEmpty().ifEmpty { "column_${i + 1}" }
        }
        val dataRows = rawRows.drop(safeHeaderIdx + 1).map { r ->
            (0 until maxCols).map { i -> r.getOrNull(i).orEmpty() }
        }
        return DataFrame(headers, dataRows, sheetName)
    }

    fun profile(frame: DataFrame): DatasetProfileReport {
        if (frame.columns.isEmpty()) {
            return DatasetProfileReport(0, 0, 0, 0, 0, 0, 0, 0, emptyList(), listOf("Dataset is empty."))
        }
        val types = ValueParsers.inferColumnTypes(frame)
        var emptyRows = 0
        val seen = HashSet<String>()
        var dupRows = 0
        for (row in frame.rows) {
            if (row.none { it.isNotBlank() }) {
                emptyRows++
            } else {
                val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
                if (!seen.add(sig)) dupRows++
            }
        }

        var totalBlanks = 0
        var totalWhitespace = 0
        var totalWrongTypes = 0
        var totalOutliers = 0
        val colProfiles = mutableListOf<ColumnProfile>()

        frame.columns.forEachIndexed { cIdx, colName ->
            val colType = types[colName] ?: ColumnType.TEXT
            val fieldType = StudioMath.inferFieldType(colName, colType)
            var blanks = 0
            var whitespaceIssues = 0
            var wrongTypes = 0
            val nonBlankRaw = ArrayList<String>()
            val numericVals = ArrayList<Double>()

            for (row in frame.rows) {
                val raw = row.getOrNull(cIdx).orEmpty()
                if (raw.isBlank()) {
                    blanks++
                } else {
                    nonBlankRaw.add(raw)
                    val trimmed = raw.trim().replace(Regex("\\s+"), " ")
                    if (trimmed != raw) whitespaceIssues++
                    when (colType) {
                        ColumnType.NUMBER, ColumnType.CURRENCY -> {
                            val n = StudioMath.parseNumeric(raw)
                            if (n != null && n.isFinite()) numericVals.add(n) else wrongTypes++
                        }
                        ColumnType.DATE -> {
                            if (StudioMath.parseDateIso(raw) == null) wrongTypes++
                        }
                        else -> Unit
                    }
                }
            }

            // Casing variants (e.g. "South" vs "south")
            val byLower = nonBlankRaw.groupBy { it.trim().lowercase(Locale.ROOT) }
            val casingVariants = byLower.values.count { list ->
                list.map { it.trim() }.toSet().size > 1
            }

            val outlierCount = if (numericVals.size >= 4) {
                val bounds = StudioMath.iqrBounds(numericVals)
                if (bounds != null) numericVals.count { it < bounds.first || it > bounds.second } else 0
            } else 0

            val isNum = (colType == ColumnType.NUMBER || colType == ColumnType.CURRENCY) && numericVals.isNotEmpty()
            val sortedNum = if (isNum) numericVals.sorted() else emptyList()
            val sumVal = if (isNum) numericVals.sum() else null
            val meanVal = if (isNum) sumVal!! / numericVals.size else null
            val medVal = if (isNum) StudioMath.median(sortedNum) else null

            totalBlanks += blanks
            totalWhitespace += whitespaceIssues
            totalWrongTypes += wrongTypes
            totalOutliers += outlierCount

            colProfiles.add(
                ColumnProfile(
                    name = colName,
                    index = cIdx,
                    inferredType = fieldType,
                    nonBlankCount = nonBlankRaw.size,
                    blankCount = blanks,
                    uniqueCount = byLower.size,
                    whitespaceIssueCount = whitespaceIssues,
                    casingVariantCount = casingVariants,
                    wrongTypeCount = wrongTypes,
                    outlierCount = outlierCount,
                    sampleValues = nonBlankRaw.take(3),
                    sum = sumVal,
                    mean = meanVal,
                    median = medVal,
                    min = sortedNum.firstOrNull(),
                    max = sortedNum.lastOrNull()
                )
            )
        }

        val notes = buildList {
            if (dupRows > 0) add("Found $dupRows exact duplicate row(s) (case & space insensitive).")
            if (totalBlanks > 0) add("Found $totalBlanks blank cell(s) — blanks are kept unless you choose to fill them.")
            if (totalWhitespace > 0) add("Found $totalWhitespace cell(s) with extra leading, trailing, or double spaces.")
            if (totalWrongTypes > 0) add("Found $totalWrongTypes cell(s) that do not match their column's type.")
            if (totalOutliers > 0) add("Detected $totalOutliers potential statistical outlier(s) via 1.5×IQR rule.")
            if (emptyRows > 0) add("Found $emptyRows completely empty row(s).")
            if (isEmpty()) add("No major quality issues detected!")
        }

        return DatasetProfileReport(
            rowCount = frame.rowCount,
            colCount = frame.colCount,
            exactDuplicateRows = dupRows,
            completelyEmptyRows = emptyRows,
            totalBlankCells = totalBlanks,
            totalWhitespaceIssues = totalWhitespace,
            totalWrongTypeCells = totalWrongTypes,
            totalOutlierCells = totalOutliers,
            columns = colProfiles,
            summaryNotes = notes
        )
    }

    /**
     * Applies a CleaningPlan purely (never mutates input) and returns a rich ChangePreview
     * comparing before/after row counts, blanks, and numeric totals.
     */
    fun buildPreview(frame: DataFrame, plan: CleaningPlan): ChangePreview {
        val beforeStats = StudioMath.computeDatasetStats(frame)
        val types = ValueParsers.inferColumnTypes(frame)

        // 1. Optional drop completely empty rows
        var working = if (plan.dropCompletelyEmptyRows) {
            frame.rows.filter { r -> r.any { it.isNotBlank() } }
        } else {
            frame.rows
        }

        // 2. Trim spaces & fix casing BEFORE duplicate detection so "south " and "South" are normalized cleanly
        working = working.map { row ->
            row.mapIndexed { cIdx, cell ->
                val colName = frame.columns[cIdx]
                val colType = types[colName] ?: ColumnType.TEXT
                val targetText = plan.textTargetColumns.isEmpty() || colName in plan.textTargetColumns
                if (cell.isBlank()) {
                    "" // keep truly empty consistently
                } else if (colType == ColumnType.TEXT && targetText) {
                    applySpaceCase(cell, plan.spaceCaseHandling)
                } else if (plan.spaceCaseHandling != SpaceCaseHandling.NONE) {
                    cell.trim()
                } else {
                    cell
                }
            }
        }

        // 3. Wrong type normalization (currencies, dates, numbers) — never touches IDs/phones
        if (plan.fixWrongTypes) {
            val preferMonthFirstByCol = frame.columns.indices.associateWith { cIdx ->
                ValueParsers.detectPreferMonthFirst(working.map { it.getOrNull(cIdx).orEmpty() })
            }
            working = working.map { row ->
                row.mapIndexed { cIdx, cell ->
                    if (cell.isBlank()) return@mapIndexed ""
                    val colName = frame.columns[cIdx]
                    if (ValueParsers.isIdentifierColumn(colName)) return@mapIndexed cell
                    when (types[colName]) {
                        ColumnType.DATE -> {
                            StudioMath.parseDateIso(cell, preferMonthFirstByCol[cIdx] ?: false) ?: cell
                        }
                        ColumnType.CURRENCY, ColumnType.NUMBER -> {
                            val num = StudioMath.parseNumeric(cell)
                            if (num != null && num.isFinite()) {
                                if (abs(num - Math.rint(num)) < 1e-9 && abs(num) < 1e15) {
                                    Math.rint(num).toLong().toString()
                                } else {
                                    String.format(Locale.ROOT, "%.2f", num)
                                }
                            } else cell
                        }
                        else -> cell
                    }
                }
            }
        }

        // 4. Exact duplicate removal (after trimming/casing so identical records match reliably)
        val beforeDedupCount = working.size
        if (plan.duplicateHandling == DuplicateHandling.REMOVE_EXACT) {
            val seen = HashSet<String>()
            working = working.filter { row ->
                if (row.none { it.isNotBlank() }) return@filter true
                val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
                seen.add(sig)
            }
        }
        val dupsRemoved = beforeDedupCount - working.size

        // 5. Blanks handling (default KEEP — never silently invents values!)
        var blanksFilled = 0
        if (plan.blankHandling != BlankHandling.KEEP) {
            val fills = mutableMapOf<Int, String>()
            frame.columns.forEachIndexed { cIdx, colName ->
                if (ValueParsers.isIdentifierColumn(colName)) return@forEachIndexed
                if (plan.blankTargetColumns.isNotEmpty() && colName !in plan.blankTargetColumns) return@forEachIndexed
                val colType = types[colName] ?: ColumnType.TEXT
                val nonBlank = working.mapNotNull { it.getOrNull(cIdx)?.takeIf(String::isNotBlank) }
                fills[cIdx] = when (plan.blankHandling) {
                    BlankHandling.FILL_CUSTOM -> plan.customBlankValue
                    BlankHandling.FILL_MEAN -> {
                        if (colType == ColumnType.NUMBER || colType == ColumnType.CURRENCY) {
                            val nums = nonBlank.mapNotNull { StudioMath.parseNumeric(it) }
                            if (nums.isNotEmpty()) formatCompactPlain(nums.average()) else ""
                        } else ""
                    }
                    BlankHandling.FILL_MEDIAN -> {
                        if (colType == ColumnType.NUMBER || colType == ColumnType.CURRENCY) {
                            val nums = nonBlank.mapNotNull { StudioMath.parseNumeric(it) }
                            if (nums.isNotEmpty()) formatCompactPlain(StudioMath.median(nums)) else ""
                        } else ""
                    }
                    BlankHandling.FILL_MODE -> {
                        nonBlank.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
                    }
                    BlankHandling.KEEP -> ""
                }
            }
            working = working.map { row ->
                row.mapIndexed { cIdx, cell ->
                    val fill = fills[cIdx]
                    if (cell.isBlank() && !fill.isNullOrEmpty()) {
                        blanksFilled++
                        fill
                    } else cell
                }
            }
        }

        // 6. Optional outlier removal via IQR
        var outliersRemoved = 0
        if (plan.outlierHandling == OutlierHandling.REMOVE_IQR) {
            val numBounds = mutableMapOf<Int, Pair<Double, Double>>()
            frame.columns.forEachIndexed { cIdx, colName ->
                val t = types[colName]
                if ((t == ColumnType.NUMBER || t == ColumnType.CURRENCY) && !ValueParsers.isIdentifierColumn(colName)) {
                    val vals = working.mapNotNull { StudioMath.parseNumeric(it.getOrNull(cIdx).orEmpty()) }
                    StudioMath.iqrBounds(vals)?.let { numBounds[cIdx] = it }
                }
            }
            if (numBounds.isNotEmpty()) {
                val beforeOut = working.size
                working = working.filter { row ->
                    numBounds.all { (cIdx, bounds) ->
                        val v = StudioMath.parseNumeric(row.getOrNull(cIdx).orEmpty()) ?: return@all true
                        v >= bounds.first && v <= bounds.second
                    }
                }
                outliersRemoved = beforeOut - working.size
            }
        }

        val candidate = DataFrame(
            columns = frame.columns,
            rows = working,
            sheetName = frame.sheetName
        )
        val afterStats = StudioMath.computeDatasetStats(candidate)
        val (cellsChanged, sampleDiffs) = StudioMath.buildCellDiffs(frame, candidate)

        val treatmentParts = mutableListOf<String>()
        if (dupsRemoved > 0) treatmentParts.add("removed $dupsRemoved exact duplicate(s)")
        else if (plan.duplicateHandling == DuplicateHandling.KEEP) treatmentParts.add("duplicates kept")
        when (plan.blankHandling) {
            BlankHandling.KEEP -> treatmentParts.add("blanks kept (${afterStats.blankCellCount})")
            else -> treatmentParts.add("filled $blanksFilled blank(s) via ${plan.blankHandling.label}")
        }
        if (plan.spaceCaseHandling != SpaceCaseHandling.NONE) treatmentParts.add(plan.spaceCaseHandling.label)
        if (plan.fixWrongTypes) treatmentParts.add("types/dates/currency normalized")
        if (outliersRemoved > 0) treatmentParts.add("removed $outliersRemoved outlier row(s)")
        else if (plan.outlierHandling == OutlierHandling.FLAG_NOTE) treatmentParts.add("outliers flagged only")

        return ChangePreview(
            module = StudioModule.CLEANING,
            actionTitle = "Clean Dataset",
            description = "Applies selected cleaning rules without modifying the original file.",
            beforeStats = beforeStats,
            afterStats = afterStats,
            sampleDiffs = sampleDiffs,
            rowsAdded = 0,
            rowsRemoved = (beforeStats.rowCount - afterStats.rowCount).coerceAtLeast(0),
            cellsChanged = cellsChanged,
            treatmentNote = treatmentParts.joinToString(" · "),
            candidateFrame = candidate
        )
    }

    private fun applySpaceCase(raw: String, mode: SpaceCaseHandling): String {
        val trimmed = raw.trim().replace(Regex("\\s+"), " ")
        return when (mode) {
            SpaceCaseHandling.NONE -> raw
            SpaceCaseHandling.TRIM_ONLY -> trimmed
            SpaceCaseHandling.TRIM_TITLE -> ValueParsers.toTitleCase(trimmed)
            SpaceCaseHandling.TRIM_LOWER -> trimmed.lowercase(Locale.ROOT)
            SpaceCaseHandling.TRIM_UPPER -> trimmed.uppercase(Locale.ROOT)
        }
    }

    private fun formatCompactPlain(value: Double): String =
        if (abs(value - Math.rint(value)) < 1e-9 && abs(value) < 1e15) {
            Math.rint(value).toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.2f", value)
        }
}
