package com.example.workers

import com.example.model.AiSuggestionItem
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.model.DataSummary
import com.example.model.WorkerName
import java.text.DecimalFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import kotlin.math.abs

object ValueParsers {

    private val currencySymbols = Regex(
        "[$€£¥₹₨৳]|د\\.إ|ر\\.س|(?:\\bRs\\.?|\\bPKR\\.?|\\bUSD\\.?|\\bINR\\.?|\\bEUR\\.?|\\bGBP\\.?|\\bAED\\.?|\\bSAR\\.?|\\bCAD\\.?|\\bAUD\\.?)(?![A-Za-z])",
        RegexOption.IGNORE_CASE
    )
    private val monthNames = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12
    )

    private val isoDateRegex = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})(?:[T ].*)?$")
    private val dmySlashRegex = Regex("^(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})$")
    private val dayMonYearRegex = Regex("^(\\d{1,2})[\\s\\-,]+([A-Za-z]+)[\\s\\-,]+(\\d{4})$")
    private val monDayYearRegex = Regex("^([A-Za-z]+)[\\s\\-]+(\\d{1,2}),?[\\s\\-]+(\\d{4})$")
    private val excelSerialRegex = Regex("^\\d{5}(?:\\.\\d+)?$")

    fun looksLikeCurrency(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        return currencySymbols.containsMatchIn(s) || (s.startsWith("(") && s.endsWith(")") && parseNumber(s) != null)
    }

    /**
     * Strips currency symbols/codes ($, Rs., PKR, ₨, ₹, €, £, ¥, AED, SAR, etc.), commas, spaces;
     * handles (123) = -123, Unicode minus (−), and percentages.
     */
    fun parseNumber(raw: String): Double? {
        var s = raw.trim().replace('\u00A0', ' ').replace('−', '-')
        if (s.isEmpty()) return null
        val isNegativeParen = s.startsWith("(") && s.endsWith(")")
        if (isNegativeParen) s = s.substring(1, s.length - 1).trim()
        val isPercent = s.endsWith("%")
        if (isPercent) s = s.removeSuffix("%").trim()
        s = currencySymbols.replace(s, "")
            .replace(",", "")
            .replace(" ", "")
            .trim()
        if (s.isEmpty() || s == "-" || s == "." || s == "+") return null
        val parsed = s.toDoubleOrNull() ?: return null
        if (!parsed.isFinite()) return null
        var result = if (isNegativeParen) -abs(parsed) else parsed
        if (isPercent) result /= 100.0
        return result
    }

    /**
     * Parses ISO 8601, DD/MM/YYYY, MM/DD/YYYY (auto-detect), DD-MM-YYYY, DD.MM.YYYY,
     * "12 Jan 2024", "Jan 12, 2024", and (ONLY when explicitly opted in via allowExcelSerial = true)
     * Excel serial numbers (e.g. 45296 -> 2024-01-05).
     */
    fun parseDateToIso(
        raw: String,
        preferMonthFirst: Boolean = false,
        allowExcelSerial: Boolean = false
    ): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null

        isoDateRegex.matchEntire(s)?.let { m ->
            val y = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            if (isValidDate(y, mo, d)) return formatIso(y, mo, d)
        }

        dmySlashRegex.matchEntire(s)?.let { m ->
            val a = m.groupValues[1].toIntOrNull() ?: return null
            val b = m.groupValues[2].toIntOrNull() ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            val (mo, d) = when {
                a > 12 && b <= 12 -> b to a
                b > 12 && a <= 12 -> a to b
                preferMonthFirst -> a to b
                else -> b to a
            }
            if (isValidDate(y, mo, d)) return formatIso(y, mo, d)
        }

        dayMonYearRegex.matchEntire(s)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = monthNames[m.groupValues[2].lowercase(Locale.ROOT)] ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            if (isValidDate(y, mo, d)) return formatIso(y, mo, d)
        }

        monDayYearRegex.matchEntire(s)?.let { m ->
            val mo = monthNames[m.groupValues[1].lowercase(Locale.ROOT)] ?: return null
            val d = m.groupValues[2].toIntOrNull() ?: return null
            val y = m.groupValues[3].toIntOrNull() ?: return null
            if (isValidDate(y, mo, d)) return formatIso(y, mo, d)
        }

        if (allowExcelSerial) {
            excelSerialRegex.matchEntire(s)?.let {
                val serial = s.toDoubleOrNull()?.toInt() ?: return null
                if (serial in 25569..73050) { // roughly 1970..2099
                    val cal = GregorianCalendar(1899, Calendar.DECEMBER, 30)
                    cal.add(Calendar.DAY_OF_YEAR, serial)
                    val y = cal.get(Calendar.YEAR)
                    val mo = cal.get(Calendar.MONTH) + 1
                    val d = cal.get(Calendar.DAY_OF_MONTH)
                    if (isValidDate(y, mo, d)) return formatIso(y, mo, d)
                }
            }
        }
        return null
    }

    fun isIsoDate(raw: String): Boolean =
        Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(raw.trim())

    fun isoToEpochDay(iso: String): Long? {
        val m = isoDateRegex.matchEntire(iso.trim()) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        if (!isValidDate(y, mo, d)) return null
        val cal = GregorianCalendar(y, mo - 1, d)
        return cal.timeInMillis / 86_400_000L
    }

    fun detectPreferMonthFirst(values: List<String>): Boolean {
        var firstGreater = 0
        var secondGreater = 0
        for (v in values) {
            val m = dmySlashRegex.matchEntire(v.trim()) ?: continue
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = m.groupValues[2].toIntOrNull() ?: continue
            if (a > 12) firstGreater++
            if (b > 12) secondGreater++
        }
        return secondGreater > firstGreater
    }

    /**
     * Returns true when slash/dash numeric dates exist and NONE has a component > 12,
     * meaning DD/MM/YYYY vs MM/DD/YYYY cannot be determined unambiguously.
     */
    fun isAmbiguousDateFormat(values: List<String>): Boolean {
        var sawSlashDate = false
        for (v in values) {
            val m = dmySlashRegex.matchEntire(v.trim()) ?: continue
            val a = m.groupValues[1].toIntOrNull() ?: continue
            val b = m.groupValues[2].toIntOrNull() ?: continue
            sawSlashDate = true
            if (a > 12 || b > 12) return false
        }
        return sawSlashDate
    }

    fun hasLeadingZeroCode(raw: String): Boolean {
        val s = raw.trim()
        if (s.length < 2 || !s.startsWith("0")) return false
        if (s[1] == '.' || s[1] == ',' || s[1] == ' ') return false
        return s.all { it.isDigit() || it == '-' }
    }

    fun isIdentifierColumn(colName: String, sample: List<String> = emptyList()): Boolean {
        val rawTrim = colName.trim()
        val n = rawTrim.lowercase(Locale.ROOT)
        val tokens = n.split(Regex("[\\s_\\-]+")).filter { it.isNotEmpty() }.toSet()
        val idTokens = setOf(
            "id", "ids", "uuid", "guid", "sku", "code", "barcode", "isbn",
            "phone", "mobile", "tel", "cell", "contact", "whatsapp",
            "zip", "zipcode", "postal", "postcode", "cnic", "ssn", "tin", "ntn",
            "roll", "reg", "registration", "invoice", "receipt", "ticket", "ref",
            "serial", "tracking", "pin", "passport", "license",
            "شناختی", "فون", "موبائل", "نمبرشمار", "کوڈ", "پوسٹل", "آئی_ڈی"
        )
        val idSubstrings = listOf(
            "phone_no", "mobile_no", "order_id", "customer_id", "user_id", "emp_id",
            "employee_id", "student_id", "patient_id", "product_id", "item_id",
            "invoice_no", "roll_no", "reg_no", "account_no", "acc_no", "zip_code",
            "postal_code", "tracking_no", "cnic_no", "serial_no", "ref_no", "id_number"
        )
        val camelCaseId = Regex(""".*[a-z](?:ID|Id)s?$""").matches(rawTrim)
        val concatenatedId = Regex(
            """^(?:order|customer|cust|client|user|member|emp|employee|student|patient|product|prod|item|txn|trans|transaction|account|acct|invoice|inv|ticket|session|vendor|supplier|store|branch|dept|rep|agent|lead|deal|case|shipment|batch|record)(?:ids?|nos?)$"""
        ).matches(n)
        if (camelCaseId || concatenatedId || tokens.any { it in idTokens } || idSubstrings.any { n.contains(it) }) {
            // Avoid falsely matching words like "price" or "paid" or "idea"
            return true
        }
        if (sample.isNotEmpty()) {
            val nonBlank = sample.map { it.trim() }.filter { it.isNotEmpty() }
            if (nonBlank.isNotEmpty()) {
                val leadingZeroCount = nonBlank.count { hasLeadingZeroCode(it) }
                if (leadingZeroCount.toDouble() / nonBlank.size >= 0.35) return true
            }
        }
        return false
    }

    /**
     * Returns true when a column represents a per-unit rate, demographic attribute,
     * score, ratio, year, or identifier that MUST NOT be summed into a total.
     */
    fun isNonSummableColumn(colName: String, type: ColumnType = ColumnType.NUMBER): Boolean {
        if (type == ColumnType.DATE || type == ColumnType.TEXT || type == ColumnType.BOOLEAN || type == ColumnType.EMPTY) {
            return true
        }
        val n = colName.trim().lowercase(Locale.ROOT)
        if (isIdentifierColumn(n)) return true
        val tokens = n.split(Regex("[\\s_\\-]+")).filter { it.isNotEmpty() }.toSet()
        val nonSumTokens = setOf(
            "age", "rating", "rate", "ratio", "percent", "percentage", "pct", "gpa", "cgpa",
            "bmi", "temp", "temperature", "year", "month", "day", "rank", "index",
            "latitude", "longitude", "lat", "lng", "lon", "margin", "ctr", "cpc", "cpm",
            "discount", "probability", "prob", "efficiency", "score", "marks", "grade",
            "عمر", "ریٹنگ", "فیصد", "سال", "درجہ"
        )
        if (tokens.any { it in nonSumTokens }) return true
        val nonSumPhrases = listOf(
            "unit price", "unit_price", "price per", "price_per", "cost per", "cost_per",
            "rate per", "rate_per", "avg ", "avg_", "average", "mean_", "median_",
            "conversion rate", "growth rate", "tax rate", "interest rate", "unit cost",
            "unit_cost", "selling price", "selling_price", "item price", "item_price",
            "فی قیمت", "یونٹ قیمت"
        )
        return nonSumPhrases.any { n.contains(it) }
    }

    fun inferColumnTypes(frame: DataFrame): Map<String, ColumnType> {
        val result = mutableMapOf<String, ColumnType>()
        for ((colIdx, colName) in frame.columns.withIndex()) {
            val nonBlank = frame.rows.mapNotNull { row ->
                row.getOrNull(colIdx)?.trim()?.takeIf { it.isNotEmpty() }
            }
            if (nonBlank.isEmpty()) {
                result[colName] = ColumnType.EMPTY
                continue
            }
            val sample = nonBlank.take(150)
            val total = sample.size.toDouble()
            val currencyHits = sample.count { looksLikeCurrency(it) && parseNumber(it) != null }
            val nameLower = colName.lowercase(Locale.ROOT)
            val nameSuggestsDate = listOf("date", "time", "day", "month", "dob", "created", "order_date", "تاریخ", "دن", "مہینہ").any { nameLower.contains(it) }
            val nameSuggestsCurrency = listOf("price", "amount", "revenue", "sales", "profit", "cost", "salary", "fee", "total", "budget", "usd", "pkr", "rs", "قیمت", "فروخت", "آمدنی", "منافع", "تنخواہ", "خرچ", "کل").any { nameLower.contains(it) }

            // Preserve identifiers, phones, zip codes, SKUs, and leading-zero codes as TEXT
            if (isIdentifierColumn(colName, sample) && currencyHits / total < 0.45) {
                result[colName] = ColumnType.TEXT
                continue
            }

            val dateHits = sample.count { parseDateToIso(it, allowExcelSerial = nameSuggestsDate) != null }
            val numHits = sample.count { parseNumber(it) != null }
            val boolHits = sample.count {
                it.equals("true", true) || it.equals("false", true) ||
                    it.equals("yes", true) || it.equals("no", true) ||
                    it == "ہاں" || it == "نہیں"
            }

            result[colName] = when {
                (currencyHits / total >= 0.45) || (nameSuggestsCurrency && numHits / total >= 0.6) -> ColumnType.CURRENCY
                (dateHits / total >= 0.6) || (nameSuggestsDate && dateHits / total >= 0.35) -> ColumnType.DATE
                numHits / total >= 0.7 -> ColumnType.NUMBER
                boolHits / total >= 0.8 -> ColumnType.BOOLEAN
                else -> ColumnType.TEXT
            }
        }
        return result
    }

    fun detectDomain(columns: List<String>): String {
        val joined = columns.joinToString(" ") { it.lowercase(Locale.ROOT) }
        return when {
            listOf("sale", "product", "order", "revenue", "profit", "customer", "qty", "quantity", "invoice", "سیل", "فروخت", "پروڈکٹ", "مصنوعات", "آرڈر", "آمدنی", "منافع", "گاہک", "مقدار", "قیمت").count { joined.contains(it) } >= 2 -> "Sales Data"
            listOf("student", "grade", "marks", "gpa", "school", "class", "attendance", "exam", "course", "طالب", "طلباء", "نمبر", "گریڈ", "حاضری", "امتحان", "کلاس", "اسکول").count { joined.contains(it) } >= 2 -> "Education / Students"
            listOf("employee", "salary", "department", "hire", "hr", "staff", "role", "leave", "ملازم", "ملازمین", "تنخواہ", "شعبہ", "عملہ", "چھٹی", "عہدہ").count { joined.contains(it) } >= 2 -> "HR / Employees"
            listOf("expense", "income", "budget", "account", "tax", "ledger", "balance", "transaction", "خرچ", "اخراجات", "آمدنی", "بجٹ", "کھاتہ", "ٹیکس", "بیلنس", "لین دین").count { joined.contains(it) } >= 2 -> "Finance / Accounting"
            listOf("stock", "inventory", "sku", "warehouse", "supplier", "item", "reorder", "اسٹاک", "انوینٹری", "گودام", "سپلائر", "اشیاء", "تعداد").count { joined.contains(it) } >= 2 -> "Inventory"
            listOf("patient", "diagnosis", "hospital", "doctor", "medicine", "clinic", "مریض", "تشخیص", "ہسپتال", "ڈاکٹر", "دوا", "کلینک").count { joined.contains(it) } >= 2 -> "Healthcare"
            listOf("campaign", "click", "impression", "conversion", "ad", "ctr", "cpc", "lead", "مہم", "کلک", "اشتہار", "لیڈ").count { joined.contains(it) } >= 2 -> "Marketing"
            else -> "General Data"
        }
    }

    fun buildDataSummary(frame: DataFrame): DataSummary {
        val types = inferColumnTypes(frame)
        val domain = detectDomain(frame.columns)
        var emptyCells = 0
        val seenRows = mutableSetOf<String>()
        var duplicateRows = 0
        var badPrices = 0
        var badDates = 0

        for (row in frame.rows) {
            val sig = row.joinToString("\u001F") { it.trim().lowercase(Locale.ROOT) }
            if (row.any { it.isNotBlank() } && !seenRows.add(sig)) {
                duplicateRows++
            }
            for ((colIdx, colName) in frame.columns.withIndex()) {
                val cell = row.getOrNull(colIdx)?.trim().orEmpty()
                if (cell.isEmpty()) {
                    emptyCells++
                } else {
                    when (types[colName]) {
                        ColumnType.CURRENCY -> {
                            if (looksLikeCurrency(cell) || cell.contains(",") || cell.startsWith("(")) {
                                badPrices++
                            }
                        }
                        ColumnType.DATE -> {
                            if (!isIsoDate(cell) && parseDateToIso(cell) != null) {
                                badDates++
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }

        val totalCells = (frame.rowCount * frame.colCount).coerceAtLeast(1)
        val penalty = ((emptyCells * 100.0 / totalCells) * 1.4).toInt() +
            (duplicateRows * 2).coerceAtMost(20) +
            (badPrices.coerceAtMost(20) / 2) +
            (badDates.coerceAtMost(20) / 2)
        val qualityScore = (100 - penalty).coerceIn(20, 100)

        // Simple transparent price suggestion based on row volume & messiness
        val basePrice = when {
            frame.rowCount >= 2000 -> 120
            frame.rowCount >= 500 -> 80
            frame.rowCount >= 100 -> 50
            else -> 30
        }
        val cleanupBonus = (if (duplicateRows > 0) 10 else 0) +
            (if (emptyCells > 10) 10 else 0) +
            (if (badPrices > 5 || badDates > 5) 10 else 0) +
            (if (frame.colCount >= 8) 15 else 0)

        return DataSummary(
            rowCount = frame.rowCount,
            colCount = frame.colCount,
            domain = domain,
            columns = frame.columns.map { it to (types[it] ?: ColumnType.TEXT) },
            emptyCells = emptyCells,
            duplicateRows = duplicateRows,
            badlyFormattedPrices = badPrices,
            badlyFormattedDates = badDates,
            qualityScore = qualityScore,
            suggestedPriceUsd = basePrice + cleanupBonus
        )
    }

    fun buildRuleBasedSuggestions(summary: DataSummary): List<AiSuggestionItem> {
        val hasDate = summary.columns.any { it.second == ColumnType.DATE }
        val hasNumeric = summary.columns.any { it.second == ColumnType.NUMBER || it.second == ColumnType.CURRENCY }
        val hasCategory = summary.columns.any { it.second == ColumnType.TEXT }

        val list = mutableListOf(
            AiSuggestionItem(
                id = "sug_clean",
                labelEn = "Clean data (${summary.emptyCells} empty cells)",
                labelUr = "ڈیٹا صاف کریں (${summary.emptyCells} خالی سیل)",
                selected = true,
                isCore = true,
                mappedWorker = WorkerName.CLEANING
            ),
            AiSuggestionItem(
                id = "sug_entry",
                labelEn = "Normalize ${summary.colCount} column headers",
                labelUr = "${summary.colCount} کالم ہیڈرز درست کریں",
                selected = true,
                isCore = true,
                mappedWorker = WorkerName.ENTRY
            )
        )
        if (summary.badlyFormattedPrices > 0 || summary.badlyFormattedDates > 0) {
            list.add(
                AiSuggestionItem(
                    id = "sug_format",
                    labelEn = "Fix ${summary.badlyFormattedPrices} prices & ${summary.badlyFormattedDates} dates",
                    labelUr = "${summary.badlyFormattedPrices} قیمتیں اور ${summary.badlyFormattedDates} تاریخیں ٹھیک کریں",
                    selected = true,
                    isCore = true,
                    mappedWorker = WorkerName.FORMATTING
                )
            )
        }
        if (hasNumeric && hasCategory) {
            list.add(
                AiSuggestionItem(
                    id = "sug_analysis",
                    labelEn = "Category breakdown & top performers",
                    labelUr = "کیٹیگری کا تجزیہ اور ٹاپ کارکردگی",
                    selected = true,
                    isCore = true,
                    mappedWorker = WorkerName.ANALYSIS
                )
            )
        }
        if (hasNumeric) {
            list.add(
                AiSuggestionItem(
                    id = "sug_stats",
                    labelEn = "Statistical summary (mean, median, growth)",
                    labelUr = "شماریاتی خلاصہ (اوسط، گروتھ)",
                    selected = true,
                    isCore = true,
                    mappedWorker = WorkerName.STATISTICS
                )
            )
            list.add(
                AiSuggestionItem(
                    id = "sug_graphs",
                    labelEn = "Auto-selected professional charts",
                    labelUr = "خودکار پروفیشنل گراف",
                    selected = true,
                    isCore = true,
                    mappedWorker = WorkerName.GRAPH
                )
            )
        }
        list.add(
            AiSuggestionItem(
                id = "sug_check",
                labelEn = "Quality integrity verification",
                labelUr = "ڈیٹا کوالٹی کی جانچ",
                selected = true,
                isCore = true,
                mappedWorker = WorkerName.CHECK
            )
        )
        // Optional "More options"
        list.add(
            AiSuggestionItem(
                id = "sug_dashboard",
                labelEn = "Executive dashboard KPIs",
                labelUr = "ڈیش بورڈ KPI کارڈز",
                selected = false,
                isCore = false,
                mappedWorker = WorkerName.DASHBOARD
            )
        )
        if (hasDate && hasNumeric && summary.rowCount >= 6) {
            list.add(
                AiSuggestionItem(
                    id = "sug_predict",
                    labelEn = "Forecast next 3 periods (linear regression)",
                    labelUr = "اگلے 3 ادوار کی پیشگوئی",
                    selected = false,
                    isCore = false,
                    mappedWorker = WorkerName.PREDICTION
                )
            )
        }
        return list
    }

    fun normalizeHeader(raw: String, fallbackIdx: Int): String {
        val cleaned = raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s_]"), "")
            .replace(Regex("\\s+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return cleaned.ifEmpty { "col_${fallbackIdx + 1}" }
    }

    fun toTitleCase(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .split(" ")
            .joinToString(" ") { word ->
                if (word.isEmpty()) word
                else word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            }

    fun formatCompact(value: Double): String {
        if (!value.isFinite()) return "0"
        val absVal = abs(value)
        if (absVal < 1e-12) return "0"
        val syms = java.text.DecimalFormatSymbols(Locale.ROOT)
        return when {
            absVal >= 1_000_000 -> DecimalFormat("#,##0.0", syms).format(value / 1_000_000.0) + "M"
            absVal >= 10_000 -> DecimalFormat("#,##0.0", syms).format(value / 1_000.0) + "K"
            abs(value - Math.rint(value)) < 1e-9 -> DecimalFormat("#,##0", syms).format(Math.rint(value))
            absVal < 1.0 -> DecimalFormat("#,##0.######", syms).format(value)
            else -> DecimalFormat("#,##0.##", syms).format(value)
        }
    }

    fun formatExact(value: Double): String {
        if (!value.isFinite()) return "0"
        val absVal = abs(value)
        if (absVal < 1e-12) return "0"
        val syms = java.text.DecimalFormatSymbols(Locale.ROOT)
        return when {
            abs(value - Math.rint(value)) < 1e-9 && absVal < 1e14 ->
                DecimalFormat("#,##0", syms).format(Math.rint(value))
            absVal < 1.0 -> DecimalFormat("#,##0.######", syms).format(value)
            else -> DecimalFormat("#,##0.####", syms).format(value)
        }
    }

    fun formatPlainNumber(value: Double, maxDecimals: Int = 6): String {
        if (!value.isFinite()) return "0"
        if (abs(value) < 1e-12) return "0"
        if (abs(value - Math.rint(value)) < 1e-9 && abs(value) < 1e14) {
            return Math.rint(value).toLong().toString()
        }
        val rounded = java.math.BigDecimal.valueOf(value)
            .setScale(maxDecimals, java.math.RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val s = rounded.toPlainString()
        return if (s == "-0") "0" else s
    }

    private fun isValidDate(year: Int, month: Int, day: Int): Boolean {
        if (year !in 1900..2100 || month !in 1..12 || day !in 1..31) return false
        return try {
            val cal = GregorianCalendar()
            cal.isLenient = false
            cal.set(year, month - 1, day)
            cal.get(Calendar.YEAR) == year &&
                cal.get(Calendar.MONTH) == month - 1 &&
                cal.get(Calendar.DAY_OF_MONTH) == day
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun formatIso(year: Int, month: Int, day: Int): String =
        String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)
}
