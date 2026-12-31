package com.example.workers

import com.example.model.AnalysisSummary
import com.example.model.ColumnStats
import com.example.model.ColumnType
import com.example.model.DataChange
import com.example.model.DataFrame
import com.example.model.DataWarning
import com.example.model.WarningSeverity
import com.example.model.WorkerName
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class ProblemFixResult(
    val frame: DataFrame,
    val changes: List<DataChange>,
    val warnings: List<DataWarning>,
    val logs: List<String>,
    val formulaErrorsCleared: Int = 0,
    val derivedBlankCells: Int = 0,
    val spellingFixes: Int = 0,
    val typeIssuesFixed: Int = 0,
    val unresolvedBlanks: Int = 0
)

/**
 * Pure-Kotlin algorithmic Problem Fixer (runs BEFORE any AI).
 * - Clears broken Excel/Sheets formula error tokens (#REF!, #DIV/0!, #VALUE!, #NAME?, #N/A, #ERROR!, etc.)
 *   without inventing fake zeros.
 * - Derives missing values ONLY from dataset-verified mathematical identities (e.g., Total = Qty * Price,
 *   Net = Gross - Tax) or 100%-consistent categorical lookups (>= 2 reference rows). Never fabricates guesses.
 * - Standardizes whitespace/case variants and high-confidence 1-character spelling typos in categorical columns.
 * - Flags mixed types and unresolved blanks with explicit user-approval fix keys (fill_median / fill_mode).
 * - Audits written conclusions against code-calculated numbers and sample sizes.
 */
object ProblemFixer {

    private val exactFormulaErrors = setOf(
        "#ERROR!", "#ERROR", "#REF!", "#REF", "#DIV/0!", "#DIV/0", "#VALUE!", "#VALUE",
        "#NAME?", "#NAME", "#N/A", "#NA", "#NUM!", "#NUM", "#NULL!", "#NULL",
        "#SPILL!", "#CALC!", "#GETTING_DATA", "#FIELD!", "#BUSY!", "#UNKNOWN!",
        "NAN", "INFINITY", "-INFINITY", "+INFINITY"
    )
    private val calcErrRegex = Regex("^ERR:\\d{3}$", RegexOption.IGNORE_CASE)
    private val junkPlaceholders = setOf("n/a", "na", "null", "nil", "none", "tbd", "--", "-", "?", "missing")

    fun isFormulaErrorToken(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        val upper = s.uppercase(Locale.ROOT)
        return upper in exactFormulaErrors || calcErrRegex.matches(s)
    }

    fun isRawUnresolvedFormula(raw: String): Boolean {
        val s = raw.trim()
        return s.startsWith("=") && s.length > 2 && s.any { it.isLetter() } &&
            (s.contains("(") || s.contains("+") || s.contains("*") || s.contains("/"))
    }

    fun run(input: DataFrame, isUrdu: Boolean = false): ProblemFixResult {
        if (input.columns.isEmpty() || input.rows.isEmpty()) {
            return ProblemFixResult(input.deepCopy(), emptyList(), emptyList(), emptyList())
        }

        val cols = input.columns.toList()
        val rows = input.rows.map { it.toMutableList() }
        val changes = mutableListOf<DataChange>()
        val warnings = mutableListOf<DataWarning>()
        val logs = mutableListOf<String>()

        // 1. Clear Excel/Sheets formula error tokens (#REF!, #DIV/0!, #VALUE!, #NAME?, #N/A, #ERROR!, etc.)
        var formulaErrorsCleared = 0
        val errorCols = mutableMapOf<String, Int>()
        val rawFormulaCols = mutableMapOf<String, Int>()
        for (rIdx in rows.indices) {
            val row = rows[rIdx]
            for (cIdx in cols.indices) {
                val cell = row.getOrNull(cIdx).orEmpty()
                if (isFormulaErrorToken(cell)) {
                    row[cIdx] = ""
                    formulaErrorsCleared++
                    val colName = cols[cIdx]
                    errorCols[colName] = (errorCols[colName] ?: 0) + 1
                } else if (isRawUnresolvedFormula(cell)) {
                    val colName = cols[cIdx]
                    rawFormulaCols[colName] = (rawFormulaCols[colName] ?: 0) + 1
                }
            }
        }
        if (formulaErrorsCleared > 0) {
            val colList = errorCols.entries.joinToString(", ") { "${it.key} (${it.value})" }
            changes.add(
                DataChange(
                    worker = WorkerName.CLEANING,
                    type = "fix_formula_errors",
                    description = if (isUrdu) {
                        "$formulaErrorsCleared ایکسل فارمولا ایررز (#REF!, #DIV/0!, #ERROR!) صاف کیے گئے — فرضی 0 نہیں ڈالا گیا"
                    } else {
                        "Cleared $formulaErrorsCleared Excel formula error(s) in $colList (no fake 0 inserted)"
                    },
                    descriptionEn = "Cleared $formulaErrorsCleared Excel formula error(s) in $colList (no fake 0 inserted)"
                )
            )
            logs.add("ProblemFixer: cleared $formulaErrorsCleared formula error token(s) across $colList")
        }
        rawFormulaCols.forEach { (colName, count) ->
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.HIGH,
                    message = if (isUrdu) {
                        "کالم '$colName' میں $count حل نہ ہونے والے فارمولے ('=...') موجود ہیں؛ ایکسل میں دوبارہ Save کر کے اپ لوڈ کریں"
                    } else {
                        "Column '$colName' has $count raw un-evaluated formula(s) ('=...'). Recalculate in Excel and re-upload."
                    },
                    fixable = false
                )
            )
        }

        // 2. Clean junk placeholder strings inside numeric/currency/date columns ("n/a", "null", "--", etc.)
        // First clear placeholders in columns whose real non-junk values are predominantly numeric/currency/date
        // so type inference isn't distorted by "N/A" or "null" (never strips genuine text labels like "None").
        var typeIssuesFixed = 0
        val junkCols = mutableMapOf<String, Int>()
        cols.forEachIndexed { cIdx, colName ->
            if (ValueParsers.isIdentifierColumn(colName)) return@forEachIndexed
            val nonBlank = rows.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val realVals = nonBlank.filter { it.lowercase(Locale.ROOT) !in junkPlaceholders }
            if (realVals.isEmpty() || realVals.size == nonBlank.size) return@forEachIndexed
            val numRatio = realVals.count { ValueParsers.parseNumber(it) != null }.toDouble() / realVals.size
            val dateRatio = realVals.count { ValueParsers.parseDateToIso(it) != null }.toDouble() / realVals.size
            if (numRatio >= 0.55 || dateRatio >= 0.55) {
                for (rIdx in rows.indices) {
                    val raw = rows[rIdx].getOrNull(cIdx).orEmpty().trim()
                    if (raw.isNotEmpty() && raw.lowercase(Locale.ROOT) in junkPlaceholders) {
                        rows[rIdx][cIdx] = ""
                        typeIssuesFixed++
                        junkCols[colName] = (junkCols[colName] ?: 0) + 1
                    }
                }
            }
        }

        // Re-infer column types cleanly after stripping formula error tokens and junk placeholders
        val interimFrame = DataFrame(cols, rows.map { it.toList() }, input.sheetName)
        val types = ValueParsers.inferColumnTypes(interimFrame)

        // Flag columns that still have >= 20% mixed/unparseable values
        val mixedTypeWarnings = mutableListOf<DataWarning>()
        cols.forEachIndexed { cIdx, colName ->
            val colType = types[colName] ?: ColumnType.TEXT
            if (colType == ColumnType.NUMBER || colType == ColumnType.CURRENCY || colType == ColumnType.DATE) {
                var unparseable = 0
                var nonBlankCount = 0
                for (rIdx in rows.indices) {
                    val raw = rows[rIdx].getOrNull(cIdx).orEmpty().trim()
                    if (raw.isEmpty()) continue
                    nonBlankCount++
                    val valid = if (colType == ColumnType.DATE) {
                        ValueParsers.parseDateToIso(raw) != null
                    } else {
                        ValueParsers.parseNumber(raw) != null
                    }
                    if (!valid) unparseable++
                }
                if (nonBlankCount >= 3 && unparseable.toDouble() / nonBlankCount >= 0.20) {
                    mixedTypeWarnings.add(
                        DataWarning(
                            worker = WorkerName.FORMATTING,
                            severity = WarningSeverity.MEDIUM,
                            message = if (isUrdu) {
                                "کالم '$colName' میں $unparseable/$nonBlankCount سیلز ${colType.labelUr} فارمیٹ کے مطابق نہیں ہیں"
                            } else {
                                "Column '$colName' has mixed data types ($unparseable/$nonBlankCount cells are not valid ${colType.labelEn})."
                            },
                            fixable = false
                        )
                    )
                }
            }
        }
        if (typeIssuesFixed > 0) {
            val colSummary = junkCols.entries.joinToString(", ") { "${it.key} (${it.value})" }
            changes.add(
                DataChange(
                    worker = WorkerName.CLEANING,
                    type = "clear_type_junk",
                    description = if (isUrdu) {
                        "$typeIssuesFixed غیر عددی علامات (N/A, null, --) کو خالی کیا گیا: $colSummary"
                    } else {
                        "Cleared $typeIssuesFixed non-numeric placeholder(s) (N/A/null/--) in $colSummary"
                    },
                    descriptionEn = "Cleared $typeIssuesFixed non-numeric placeholder(s) (N/A/null/--) in $colSummary"
                )
            )
        }
        warnings.addAll(mixedTypeWarnings)

        // 3. Deterministic blank derivation (verified math identities & unique lookups ONLY — zero guessing!)
        var derivedCells = 0
        val deriveLogs = mutableListOf<String>()

        derivedCells += deriveProductIdentity(cols, rows, types, changes, deriveLogs, isUrdu)
        derivedCells += deriveDifferenceIdentity(cols, rows, types, changes, deriveLogs, isUrdu)
        derivedCells += deriveUniqueTextLookups(cols, rows, types, changes, deriveLogs, isUrdu)
        logs.addAll(deriveLogs)

        // 4. Wrong spellings & case/whitespace standardization in categorical text columns (safe algorithm)
        var spellingFixes = 0
        // Keep spelling fixes conservative for very large datasets (>50k rows) so processing stays instant
        val runFuzzyTypos = rows.size <= 50_000
        cols.forEachIndexed { cIdx, colName ->
            val colType = types[colName] ?: ColumnType.TEXT
            if (colType != ColumnType.TEXT) return@forEachIndexed
            if (ValueParsers.isIdentifierColumn(colName)) return@forEachIndexed
            val lowerName = colName.lowercase(Locale.ROOT)
            if (listOf("email", "mail", "url", "link", "web", "address", "note", "comment", "desc", "message").any { lowerName.contains(it) }) {
                return@forEachIndexed
            }

            // Collect raw counts & trimmed-lowercase clusters
            val rawCounts = mutableMapOf<String, Int>()
            for (row in rows) {
                val v = row.getOrNull(cIdx).orEmpty().trim().replace(Regex("\\s+"), " ")
                if (v.isNotEmpty()) rawCounts[v] = (rawCounts[v] ?: 0) + 1
            }
            if (rawCounts.size < 2 || rawCounts.size > 40) return@forEachIndexed
            val nonBlankRows = rawCounts.values.sum()
            if (rawCounts.size.toDouble() / nonBlankRows > 0.65) return@forEachIndexed

            // Step 4a: Unify case variants (e.g. "south", "SOUTH", "South" -> dominant spelling)
            val replaceMap = mutableMapOf<String, String>()
            val caseGroups = rawCounts.entries.groupBy { it.key.lowercase(Locale.ROOT) }
            caseGroups.values.forEach { group ->
                if (group.size > 1) {
                    val canonical = group.maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { hasTitleOrMixedCase(it.key) })!!.key
                    group.forEach { entry ->
                        if (entry.key != canonical) {
                            replaceMap[entry.key] = canonical
                        }
                    }
                }
            }

            // Step 4b: Merge obvious 1-char typos when canonical appears >= 3x more often (length >= 5)
            if (runFuzzyTypos) {
                val canonicalFreq = mutableMapOf<String, Int>()
                rawCounts.forEach { (k, v) ->
                    val target = replaceMap[k] ?: k
                    canonicalFreq[target] = (canonicalFreq[target] ?: 0) + v
                }
                val sortedTerms = canonicalFreq.entries.sortedByDescending { it.value }
                for (i in sortedTerms.indices) {
                    val candidate = sortedTerms[i]
                    if (candidate.key.length < 5 || candidate.key.any { it.isDigit() }) continue
                    if (candidate.key in replaceMap.values && replaceMap.containsKey(candidate.key)) continue
                    for (j in 0 until i) {
                        val dominant = sortedTerms[j]
                        if (dominant.key.length < 5 || dominant.key.any { it.isDigit() }) continue
                        if (dominant.value < candidate.value * 3) continue
                        if (levenshtein(candidate.key.lowercase(Locale.ROOT), dominant.key.lowercase(Locale.ROOT)) == 1) {
                            replaceMap[candidate.key] = dominant.key
                            break
                        }
                    }
                }
            }

            if (replaceMap.isNotEmpty()) {
                var colFixes = 0
                for (row in rows) {
                    val raw = row.getOrNull(cIdx).orEmpty()
                    val norm = raw.trim().replace(Regex("\\s+"), " ")
                    val mapped = replaceMap[norm]
                    if (mapped != null && mapped != raw) {
                        row[cIdx] = mapped
                        colFixes++
                    }
                }
                if (colFixes > 0) {
                    spellingFixes += colFixes
                    val samplePairs = replaceMap.entries.take(3).joinToString(", ") { "'${it.key}'→'${it.value}'" }
                    changes.add(
                        DataChange(
                            worker = WorkerName.CLEANING,
                            type = "fix_spelling",
                            description = if (isUrdu) {
                                "کالم '$colName' میں $colFixes ہجے/کیس کی درستگی کی گئی ($samplePairs)"
                            } else {
                                "Standardized $colFixes spelling/case value(s) in '$colName' ($samplePairs)"
                            },
                            descriptionEn = "Standardized $colFixes spelling/case value(s) in '$colName' ($samplePairs)"
                        )
                    )
                    logs.add("ProblemFixer: standardized $colFixes spelling/case value(s) in '$colName'")
                }
            }
        }

        // 5. Report unresolved blank cells clearly & offer user-approved fix options (NEVER auto-fill guesses!)
        var totalUnresolvedBlanks = 0
        cols.forEachIndexed { cIdx, colName ->
            val blankCount = rows.count { it.getOrNull(cIdx).orEmpty().isBlank() }
            if (blankCount == 0) return@forEachIndexed
            totalUnresolvedBlanks += blankCount
            val colType = types[colName] ?: ColumnType.TEXT
            val isId = ValueParsers.isIdentifierColumn(colName)
            val nonBlankCount = rows.size - blankCount
            if (!isId && nonBlankCount >= 2) {
                when (colType) {
                    ColumnType.NUMBER, ColumnType.CURRENCY -> warnings.add(
                        DataWarning(
                            worker = WorkerName.CLEANING,
                            severity = WarningSeverity.LOW,
                            message = if (isUrdu) {
                                "کالم '$colName' میں $blankCount خالی سیل محفوظ ہیں (اندازے سے نہیں بھرے گئے)"
                            } else {
                                "Column '$colName' still has $blankCount blank cell(s) (kept blank — tap to fill with Median)."
                            },
                            fixable = true,
                            fixKey = "fill_median:$colName"
                        )
                    )
                    ColumnType.TEXT -> {
                        val hasClearMode = rows.map { it.getOrNull(cIdx).orEmpty().trim() }
                            .filter { it.isNotEmpty() }
                            .groupingBy { it }
                            .eachCount()
                            .let { counts -> counts.size in 1..25 && (counts.values.maxOrNull() ?: 0) >= 2 }
                        if (hasClearMode) {
                            warnings.add(
                                DataWarning(
                                    worker = WorkerName.CLEANING,
                                    severity = WarningSeverity.LOW,
                                    message = if (isUrdu) {
                                        "کالم '$colName' میں $blankCount خالی سیل محفوظ ہیں (اندازے سے نہیں بھرے گئے)"
                                    } else {
                                        "Column '$colName' still has $blankCount blank cell(s) (kept blank — tap to fill with Mode)."
                                    },
                                    fixable = true,
                                    fixKey = "fill_mode:$colName"
                                )
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }

        val finalFrame = DataFrame(
            columns = cols,
            rows = rows.map { it.toList() },
            sheetName = input.sheetName,
            columnTypes = ValueParsers.inferColumnTypes(DataFrame(cols, rows.map { it.toList() }, input.sheetName))
        )

        return ProblemFixResult(
            frame = finalFrame,
            changes = changes,
            warnings = warnings,
            logs = logs,
            formulaErrorsCleared = formulaErrorsCleared,
            derivedBlankCells = derivedCells,
            spellingFixes = spellingFixes,
            typeIssuesFixed = typeIssuesFixed,
            unresolvedBlanks = totalUnresolvedBlanks
        )
    }

    /**
     * Checks generated summary/narrative text for unsupported conclusions:
     * 1) Small-sample trend/forecast claims (< 5 rows).
     * 2) Large currency/number claims that don't match any code-calculated stat/total.
     */
    fun auditConclusions(
        narrative: String,
        frame: DataFrame,
        stats: List<ColumnStats>,
        analysis: AnalysisSummary?,
        isUrdu: Boolean = false
    ): List<DataWarning> {
        if (narrative.isBlank()) return emptyList()
        val warnings = mutableListOf<DataWarning>()
        val lower = narrative.lowercase(Locale.ROOT)

        // Check 1: Small sample trend/prediction overclaiming
        val trendKeywords = listOf("will grow", "will increase", "will decrease", "forecast", "predict", "strong trend", "upward trend", "downward trend", "پیشگوئی", "رجحان")
        if (frame.rowCount in 1..4 && trendKeywords.any { lower.contains(it) }) {
            warnings.add(
                DataWarning(
                    worker = WorkerName.CHECK,
                    severity = WarningSeverity.MEDIUM,
                    message = if (isUrdu) {
                        "غیر مصدقہ نتیجہ انتباہ: صرف ${frame.rowCount} قطاروں پر رجحان یا پیشگوئی کا دعویٰ درست نہیں ہو سکتا"
                    } else {
                        "Unsupported conclusion warning: Trend/forecast wording used with only ${frame.rowCount} row(s). Treat as directional only."
                    },
                    fixable = false
                )
            )
        }

        // Check 2: Grounded number verification for cited currency/big amounts (ignore dates/years 1990..2099)
        val grounded = mutableListOf<Double>()
        grounded.add(frame.rowCount.toDouble())
        grounded.add(frame.colCount.toDouble())
        stats.forEach { st ->
            grounded.add(st.sum); grounded.add(st.mean); grounded.add(st.median)
            grounded.add(st.min); grounded.add(st.max); grounded.add(st.stdDev)
            grounded.add(st.count.toDouble())
            st.growthPercent?.let { grounded.add(it); grounded.add(abs(it)) }
        }
        analysis?.totals?.values?.forEach { grounded.add(it) }
        analysis?.topItemsByCategory?.values?.flatten()?.forEach {
            grounded.add(it.value); grounded.add(it.sharePercent)
        }

        if (grounded.size >= 3) {
            val currencyAmountRegex = Regex("(?:\\$|USD\\s*|PKR\\s*|Rs\\.?\\s*|€|£|₨)([0-9][0-9,]*(?:\\.[0-9]+)?)")
            val unmatched = mutableListOf<String>()
            currencyAmountRegex.findAll(narrative).forEach { m ->
                val rawNum = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return@forEach
                if (rawNum in 0.0..10.0) return@forEach
                val matched = grounded.any { ref ->
                    val tol = maxOf(1.0, abs(ref) * 0.02)
                    abs(rawNum - ref) <= tol
                }
                if (!matched) unmatched.add(m.value.trim())
            }
            if (unmatched.isNotEmpty()) {
                val sample = unmatched.distinct().take(3).joinToString(", ")
                warnings.add(
                    DataWarning(
                        worker = WorkerName.CHECK,
                        severity = WarningSeverity.HIGH,
                        message = if (isUrdu) {
                            "خلاصہ میں یہ رقمیں حساب شدہ ڈیٹا سے میچ نہیں ہوئیں: $sample"
                        } else {
                            "Unsupported figure check: Summary mentions amount(s) not matched in code totals ($sample). Verify before sending."
                        },
                        fixable = false
                    )
                )
            }
        }
        return warnings
    }

    /**
     * Computes median for a numeric/currency column to support explicit user-approved fill.
     */
    fun computeColumnMedian(frame: DataFrame, colIdx: Int): Double? {
        val nums = frame.rows.mapNotNull { ValueParsers.parseNumber(it.getOrNull(colIdx).orEmpty()) }.sorted()
        if (nums.isEmpty()) return null
        val mid = nums.size / 2
        return if (nums.size % 2 == 0) (nums[mid - 1] + nums[mid]) / 2.0 else nums[mid]
    }

    /**
     * Computes mode for a text column to support explicit user-approved fill.
     */
    fun computeColumnMode(frame: DataFrame, colIdx: Int): String? {
        return frame.rows.map { it.getOrNull(colIdx).orEmpty().trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
    }

    private fun deriveProductIdentity(
        cols: List<String>,
        rows: List<MutableList<String>>,
        types: Map<String, ColumnType>,
        changes: MutableList<DataChange>,
        logs: MutableList<String>,
        isUrdu: Boolean
    ): Int {
        val qtyIdx = cols.indexOfFirst { c ->
            val l = c.lowercase(Locale.ROOT)
            (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) &&
                listOf("qty", "quantity", "units", "count", "مقدار").any { l.contains(it) }
        }
        val priceIdx = cols.indexOfFirst { c ->
            val l = c.lowercase(Locale.ROOT)
            (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) &&
                listOf("unit_price", "price", "rate", "unit_cost", "قیمت").any { l.contains(it) } &&
                !l.contains("total")
        }
        val totalIdx = cols.indexOfFirst { c ->
            val l = c.lowercase(Locale.ROOT)
            (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) &&
                listOf("total", "amount", "line_total", "subtotal", "revenue", "sales", "کل").any { l.contains(it) } &&
                !l.contains("unit")
        }
        if (qtyIdx < 0 || priceIdx < 0 || totalIdx < 0) return 0
        if (qtyIdx == priceIdx || qtyIdx == totalIdx || priceIdx == totalIdx) return 0

        // Verify Total ≈ Qty * Price on at least 2 complete rows with >= 85% agreement
        var checked = 0
        var matched = 0
        var allQtyIntegers = true
        for (row in rows) {
            val q = ValueParsers.parseNumber(row.getOrNull(qtyIdx).orEmpty())
            val p = ValueParsers.parseNumber(row.getOrNull(priceIdx).orEmpty())
            val t = ValueParsers.parseNumber(row.getOrNull(totalIdx).orEmpty())
            if (q != null && abs(q - Math.rint(q)) > 1e-6) allQtyIntegers = false
            if (q != null && p != null && t != null) {
                checked++
                val expected = q * p
                val tol = maxOf(0.05, abs(expected) * 0.01)
                if (abs(t - expected) <= tol) matched++
            }
        }
        if (checked < 2 || matched.toDouble() / checked < 0.85) return 0

        var fixed = 0
        for (row in rows) {
            val qStr = row.getOrNull(qtyIdx).orEmpty().trim()
            val pStr = row.getOrNull(priceIdx).orEmpty().trim()
            val tStr = row.getOrNull(totalIdx).orEmpty().trim()
            val q = ValueParsers.parseNumber(qStr)
            val p = ValueParsers.parseNumber(pStr)
            val t = ValueParsers.parseNumber(tStr)

            if (tStr.isEmpty() && q != null && p != null) {
                row[totalIdx] = formatExactNumber(q * p)
                fixed++
            } else if (qStr.isEmpty() && t != null && p != null && abs(p) > 1e-9) {
                val derivedQ = t / p
                if (!allQtyIntegers || abs(derivedQ - Math.rint(derivedQ)) < 0.01) {
                    row[qtyIdx] = formatExactNumber(if (allQtyIntegers) Math.rint(derivedQ) else derivedQ)
                    fixed++
                }
            } else if (pStr.isEmpty() && t != null && q != null && abs(q) > 1e-9) {
                row[priceIdx] = formatExactNumber(t / q)
                fixed++
            }
        }

        if (fixed > 0) {
            val formula = "${cols[totalIdx]} = ${cols[qtyIdx]} × ${cols[priceIdx]}"
            changes.add(
                DataChange(
                    worker = WorkerName.CLEANING,
                    type = "derive_formula_value",
                    description = if (isUrdu) {
                        "$fixed خالی/غلط سیل تصدیق شدہ فارمولے ($formula) سے درست کیے گئے"
                    } else {
                        "Derived $fixed missing cell(s) using verified formula ($formula, $matched/$checked rows verified)"
                    },
                    descriptionEn = "Derived $fixed missing cell(s) using verified formula ($formula, $matched/$checked rows verified)"
                )
            )
            logs.add("ProblemFixer: derived $fixed cells via verified $formula ($matched/$checked match)")
        }
        return fixed
    }

    private fun deriveDifferenceIdentity(
        cols: List<String>,
        rows: List<MutableList<String>>,
        types: Map<String, ColumnType>,
        changes: MutableList<DataChange>,
        logs: MutableList<String>,
        isUrdu: Boolean
    ): Int {
        val patterns = listOf(
            Triple(listOf("profit", "منافع"), listOf("revenue", "sales", "income", "فروخت"), listOf("cost", "expense", "خرچ")),
            Triple(listOf("net", "خالص"), listOf("gross", "subtotal", "total"), listOf("tax", "discount", "fee"))
        )
        var totalFixed = 0
        for ((resKeys, aKeys, bKeys) in patterns) {
            val rIdx = cols.indexOfFirst { c -> (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) && resKeys.any { c.lowercase(Locale.ROOT).contains(it) } }
            val aIdx = cols.indexOfFirst { c -> (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) && aKeys.any { c.lowercase(Locale.ROOT).contains(it) } && cols.indexOf(c) != rIdx }
            val bIdx = cols.indexOfFirst { c -> (types[c] == ColumnType.NUMBER || types[c] == ColumnType.CURRENCY) && bKeys.any { c.lowercase(Locale.ROOT).contains(it) } && cols.indexOf(c) != rIdx && cols.indexOf(c) != aIdx }
            if (rIdx < 0 || aIdx < 0 || bIdx < 0) continue

            var checked = 0
            var matched = 0
            for (row in rows) {
                val r = ValueParsers.parseNumber(row.getOrNull(rIdx).orEmpty())
                val a = ValueParsers.parseNumber(row.getOrNull(aIdx).orEmpty())
                val b = ValueParsers.parseNumber(row.getOrNull(bIdx).orEmpty())
                if (r != null && a != null && b != null) {
                    checked++
                    val expected = a - b
                    val tol = maxOf(0.05, abs(expected) * 0.01)
                    if (abs(r - expected) <= tol) matched++
                }
            }
            if (checked < 2 || matched.toDouble() / checked < 0.85) continue

            var fixed = 0
            for (row in rows) {
                val rStr = row.getOrNull(rIdx).orEmpty().trim()
                val aStr = row.getOrNull(aIdx).orEmpty().trim()
                val bStr = row.getOrNull(bIdx).orEmpty().trim()
                val r = ValueParsers.parseNumber(rStr)
                val a = ValueParsers.parseNumber(aStr)
                val b = ValueParsers.parseNumber(bStr)
                if (rStr.isEmpty() && a != null && b != null) {
                    row[rIdx] = formatExactNumber(a - b)
                    fixed++
                } else if (aStr.isEmpty() && r != null && b != null) {
                    row[aIdx] = formatExactNumber(r + b)
                    fixed++
                } else if (bStr.isEmpty() && a != null && r != null) {
                    row[bIdx] = formatExactNumber(a - r)
                    fixed++
                }
            }
            if (fixed > 0) {
                totalFixed += fixed
                val formula = "${cols[rIdx]} = ${cols[aIdx]} − ${cols[bIdx]}"
                changes.add(
                    DataChange(
                        worker = WorkerName.CLEANING,
                        type = "derive_diff_value",
                        description = if (isUrdu) {
                            "$fixed خالی سیل تصدیق شدہ حساب ($formula) سے پورے کیے گئے"
                        } else {
                            "Derived $fixed missing cell(s) using verified rule ($formula, $matched/$checked rows verified)"
                        },
                        descriptionEn = "Derived $fixed missing cell(s) using verified rule ($formula, $matched/$checked rows verified)"
                    )
                )
                logs.add("ProblemFixer: derived $fixed cells via verified $formula")
            }
        }
        return totalFixed
    }

    private fun deriveUniqueTextLookups(
        cols: List<String>,
        rows: List<MutableList<String>>,
        types: Map<String, ColumnType>,
        changes: MutableList<DataChange>,
        logs: MutableList<String>,
        isUrdu: Boolean
    ): Int {
        // Only run safe 1-to-1 text lookups (e.g., Product -> Category, City -> Country) when dataset is moderate size
        if (rows.size > 25_000) return 0
        val keyPairs = listOf(
            "product" to "category",
            "item" to "category",
            "city" to "country",
            "city" to "region",
            "city" to "province",
            "city" to "state",
            "branch" to "region",
            "store" to "city"
        )
        var totalFixed = 0
        for ((srcKey, dstKey) in keyPairs) {
            val sIdx = cols.indexOfFirst { it.lowercase(Locale.ROOT).contains(srcKey) && types[it] == ColumnType.TEXT }
            val dIdx = cols.indexOfFirst { it.lowercase(Locale.ROOT).contains(dstKey) && types[it] == ColumnType.TEXT && cols.indexOf(it) != sIdx }
            if (sIdx < 0 || dIdx < 0) continue

            val mapping = mutableMapOf<String, MutableSet<String>>()
            val counts = mutableMapOf<String, Int>()
            for (row in rows) {
                val k = row.getOrNull(sIdx).orEmpty().trim()
                val v = row.getOrNull(dIdx).orEmpty().trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    val normK = k.lowercase(Locale.ROOT)
                    mapping.getOrPut(normK) { mutableSetOf() }.add(v)
                    counts[normK] = (counts[normK] ?: 0) + 1
                }
            }
            val uniqueMap = mapping.filter { (k, vals) -> vals.size == 1 && (counts[k] ?: 0) >= 2 }
                .mapValues { it.value.first() }
            if (uniqueMap.isEmpty()) continue

            var fixed = 0
            for (row in rows) {
                val k = row.getOrNull(sIdx).orEmpty().trim().lowercase(Locale.ROOT)
                val v = row.getOrNull(dIdx).orEmpty().trim()
                if (k.isNotEmpty() && v.isEmpty()) {
                    val match = uniqueMap[k]
                    if (match != null) {
                        row[dIdx] = match
                        fixed++
                    }
                }
            }
            if (fixed > 0) {
                totalFixed += fixed
                changes.add(
                    DataChange(
                        worker = WorkerName.CLEANING,
                        type = "derive_lookup_value",
                        description = if (isUrdu) {
                            "$fixed خالی '${cols[dIdx]}' سیلز '${cols[sIdx]}' کے مصدقہ ربط سے بھرے گئے"
                        } else {
                            "Filled $fixed blank '${cols[dIdx]}' cell(s) via exact 1-to-1 '${cols[sIdx]}' lookup"
                        },
                        descriptionEn = "Filled $fixed blank '${cols[dIdx]}' cell(s) via exact 1-to-1 '${cols[sIdx]}' lookup"
                    )
                )
                logs.add("ProblemFixer: filled $fixed '${cols[dIdx]}' cells via exact '${cols[sIdx]}' lookup")
            }
        }
        return totalFixed
    }

    private fun formatExactNumber(value: Double): String {
        return if (abs(value - Math.rint(value)) < 1e-6 && abs(value) < 1e12) {
            Math.rint(value).toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
        }
    }

    private fun hasTitleOrMixedCase(s: String): Int =
        if (s.firstOrNull()?.isUpperCase() == true && s.drop(1).any { it.isLowerCase() }) 1 else 0

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }
}
