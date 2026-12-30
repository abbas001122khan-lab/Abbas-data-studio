package com.example.feature.entry

import com.example.core.ChangePreview
import com.example.core.FieldRule
import com.example.core.FieldType
import com.example.core.RowIssue
import com.example.core.StudioMath
import com.example.core.StudioModule
import com.example.model.DataFrame
import java.util.Locale

/**
 * Pure Kotlin logic for Module 1: Data Entry.
 * Validates field types, required/unique/min/max rules, detects duplicates,
 * and builds deterministic preview diffs before updating the shared project dataset.
 */
object EntryEngine {

    fun validateRow(
        rules: List<FieldRule>,
        rowValues: List<String>,
        existingRows: List<List<String>>,
        ignoreRowIndex: Int = -1
    ): List<RowIssue> {
        val issues = mutableListOf<RowIssue>()
        rules.forEachIndexed { cIdx, rule ->
            val raw = rowValues.getOrNull(cIdx).orEmpty().trim()
            if (raw.isEmpty()) {
                if (rule.required) {
                    issues.add(
                        RowIssue(
                            rowIndex = ignoreRowIndex,
                            column = rule.name,
                            value = "(blank)",
                            reason = "'${rule.name}' is required and cannot be blank.",
                            suggestedFix = if (rule.defaultValue.isNotBlank()) "Enter a value or use default '${rule.defaultValue}'." else "Enter a valid ${rule.type.label} value."
                        )
                    )
                }
                return@forEachIndexed
            }

            if (rule.unique) {
                val clash = existingRows.indices.any { rIdx ->
                    rIdx != ignoreRowIndex && existingRows[rIdx].getOrNull(cIdx)?.trim().equals(raw, ignoreCase = true)
                }
                if (clash) {
                    issues.add(
                        RowIssue(
                            rowIndex = ignoreRowIndex,
                            column = rule.name,
                            value = raw,
                            reason = "Duplicate value '$raw' in unique field '${rule.name}'.",
                            suggestedFix = "Change '${rule.name}' to a unique value not used in another row."
                        )
                    )
                }
            }

            when (rule.type) {
                FieldType.NUMBER, FieldType.CURRENCY, FieldType.PERCENT -> {
                    val parsed = StudioMath.parseNumeric(raw)
                    if (parsed == null) {
                        issues.add(
                            RowIssue(
                                rowIndex = ignoreRowIndex,
                                column = rule.name,
                                value = raw,
                                reason = "'$raw' is not a valid ${rule.type.label.lowercase(Locale.ROOT)}.",
                                suggestedFix = "Enter digits only (e.g. 500, 12.50, or Rs. 500)."
                            )
                        )
                    } else {
                        val min = rule.minValue
                        val max = rule.maxValue
                        if (min != null && parsed < min) {
                            issues.add(
                                RowIssue(
                                    rowIndex = ignoreRowIndex,
                                    column = rule.name,
                                    value = raw,
                                    reason = "$parsed is below minimum ($min).",
                                    suggestedFix = "Enter a value of at least $min."
                                )
                            )
                        }
                        if (max != null && parsed > max) {
                            issues.add(
                                RowIssue(
                                    rowIndex = ignoreRowIndex,
                                    column = rule.name,
                                    value = raw,
                                    reason = "$parsed exceeds maximum ($max).",
                                    suggestedFix = "Enter a value up to $max."
                                )
                            )
                        }
                    }
                }
                FieldType.DATE -> {
                    if (StudioMath.parseDateIso(raw) == null) {
                        issues.add(
                            RowIssue(
                                rowIndex = ignoreRowIndex,
                                column = rule.name,
                                value = raw,
                                reason = "'$raw' is not a valid calendar date.",
                                suggestedFix = "Use YYYY-MM-DD (e.g. 2026-03-15) or DD/MM/YYYY."
                            )
                        )
                    }
                }
                FieldType.BOOLEAN -> {
                    val ok = raw.lowercase(Locale.ROOT) in setOf("true", "false", "yes", "no", "1", "0", "ہاں", "نہیں")
                    if (!ok) {
                        issues.add(
                            RowIssue(
                                rowIndex = ignoreRowIndex,
                                column = rule.name,
                                value = raw,
                                reason = "'$raw' is not a Yes/No value.",
                                suggestedFix = "Use Yes, No, True, or False."
                            )
                        )
                    }
                }
                FieldType.TEXT -> Unit
            }
        }
        return issues
    }

    fun validateAllRows(rules: List<FieldRule>, rows: List<List<String>>): List<RowIssue> {
        val all = mutableListOf<RowIssue>()
        for (r in rows.indices) {
            all.addAll(validateRow(rules, rows[r], rows, ignoreRowIndex = r))
        }
        return all
    }

    /**
     * Returns 0-based indices of exact duplicate rows (ignoring leading/trailing spaces and casing).
     */
    fun findDuplicateRowIndices(rows: List<List<String>>): List<Int> {
        val seen = mutableSetOf<String>()
        val dups = mutableListOf<Int>()
        rows.forEachIndexed { idx, row ->
            if (row.none { it.isNotBlank() }) return@forEachIndexed
            val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
            if (!seen.add(sig)) dups.add(idx)
        }
        return dups
    }

    fun removeDuplicates(rows: List<List<String>>): List<List<String>> {
        val seen = mutableSetOf<String>()
        return rows.filter { row ->
            if (row.none { it.isNotBlank() }) return@filter true
            val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
            seen.add(sig)
        }
    }

    fun buildPreview(
        previousFrame: DataFrame,
        rules: List<FieldRule>,
        draftRows: List<List<String>>,
        removeExactDuplicates: Boolean
    ): ChangePreview {
        val cols = rules.map { it.name }
        val normalizedRows = draftRows.map { r ->
            cols.indices.map { c -> r.getOrNull(c).orEmpty() }
        }
        val finalRows = if (removeExactDuplicates) removeDuplicates(normalizedRows) else normalizedRows
        val candidate = DataFrame(
            columns = cols,
            rows = finalRows,
            sheetName = previousFrame.sheetName.ifBlank { "SharedData" }
        )

        val beforeStats = StudioMath.computeDatasetStats(previousFrame)
        val afterStats = StudioMath.computeDatasetStats(candidate)
        val (cellsChanged, sampleDiffs) = StudioMath.buildCellDiffs(previousFrame, candidate)
        val dupsDropped = normalizedRows.size - finalRows.size
        val note = buildString {
            append("${finalRows.size} row(s), ${cols.size} field(s)")
            if (dupsDropped > 0) append("; removed $dupsDropped exact duplicate(s)")
            else append("; blanks preserved as entered")
        }

        return ChangePreview(
            module = StudioModule.DATA_ENTRY,
            actionTitle = "Save Data Entry Records",
            description = "Updates shared project dataset with ${finalRows.size} validated record(s).",
            beforeStats = beforeStats,
            afterStats = afterStats,
            sampleDiffs = sampleDiffs,
            rowsAdded = (afterStats.rowCount - beforeStats.rowCount).coerceAtLeast(0),
            rowsRemoved = (beforeStats.rowCount - afterStats.rowCount).coerceAtLeast(0),
            cellsChanged = cellsChanged,
            treatmentNote = note,
            candidateFrame = candidate
        )
    }
}
