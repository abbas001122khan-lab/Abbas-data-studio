package com.example.workers

import com.example.model.DataFrame
import java.util.Locale

enum class CellSemanticType(val label: String) {
    NUMERIC("Numeric"),
    CURRENCY("Currency"),
    PERCENT("Percent"),
    DATE("Date"),
    EMAIL("Email"),
    PHONE("Phone"),
    IDENTIFIER("ID"),
    CATEGORY("Category"),
    FREE_TEXT("Text"),
    EMPTY("Empty")
}

data class ClassifiedColumnProfile(
    val columnName: String,
    val semanticType: CellSemanticType,
    val confidence: Double,
    val nonEmptyCount: Int,
    val uniqueCount: Int
)

object UnifiedExtractionEngine {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val PHONE_REGEX = Regex("^[+]?[(]?[0-9]{2,4}[)]?[-\\s./0-9]{6,14}$")
    private val CURRENCY_REGEX = Regex("^[\\$\\£\\€\\¥\\₹]|.*\\b(?:USD|PKR|EUR|GBP|INR|AED|SAR)\\b", RegexOption.IGNORE_CASE)
    private val PERCENT_REGEX = Regex("^-?\\d+(?:\\.\\d+)?\\s*%$")
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}$")

    fun classifyColumns(frame: DataFrame): List<ClassifiedColumnProfile> {
        return frame.columns.mapIndexed { cIdx, colName ->
            val values = frame.rows.map { it.getOrNull(cIdx)?.trim().orEmpty() }
            val nonEmpty = values.filter { it.isNotEmpty() }
            if (nonEmpty.isEmpty()) {
                return@mapIndexed ClassifiedColumnProfile(colName, CellSemanticType.EMPTY, 1.0, 0, 0)
            }
            val n = nonEmpty.size.toDouble()
            val nameLower = colName.lowercase(Locale.ROOT)
            val currencyScore = nonEmpty.count { CURRENCY_REGEX.containsMatchIn(it) } / n +
                if (listOf("price", "revenue", "sales", "cost", "amount", "salary", "profit").any { it in nameLower }) 0.25 else 0.0
            val percentScore = nonEmpty.count { PERCENT_REGEX.matches(it) } / n +
                if (listOf("pct", "percent", "rate", "margin", "ratio").any { it in nameLower }) 0.2 else 0.0
            val emailScore = nonEmpty.count { EMAIL_REGEX.matches(it) } / n
            val phoneScore = nonEmpty.count { PHONE_REGEX.matches(it) } / n +
                if (listOf("phone", "mobile", "tel", "contact").any { it in nameLower }) 0.2 else 0.0
            val dateScore = nonEmpty.count { DATE_REGEX.containsMatchIn(it) || ValueParsers.parseDateToIso(it) != null } / n +
                if (listOf("date", "time", "month", "year", "day").any { it in nameLower }) 0.2 else 0.0
            val numericScore = nonEmpty.count { ValueParsers.parseNumber(it) != null } / n
            val uniqueRatio = nonEmpty.toSet().size / n
            val idScore = if (uniqueRatio >= 0.9 && listOf("id", "code", "sku", "order", "ref", "invoice").any { it in nameLower }) 0.92 else 0.0
            val catScore = if (uniqueRatio <= 0.35 && numericScore < 0.5) 0.85 else if (nonEmpty.toSet().size <= 12 && numericScore < 0.4) 0.72 else 0.0

            val ranked = listOf(
                CellSemanticType.EMAIL to emailScore,
                CellSemanticType.PHONE to phoneScore,
                CellSemanticType.PERCENT to percentScore,
                CellSemanticType.CURRENCY to currencyScore,
                CellSemanticType.DATE to dateScore,
                CellSemanticType.IDENTIFIER to idScore,
                CellSemanticType.NUMERIC to numericScore,
                CellSemanticType.CATEGORY to catScore,
                CellSemanticType.FREE_TEXT to 0.4
            ).maxByOrNull { it.second } ?: (CellSemanticType.FREE_TEXT to 0.4)

            val finalType = if (ranked.first == CellSemanticType.CURRENCY && numericScore < 0.5) CellSemanticType.FREE_TEXT else ranked.first
            ClassifiedColumnProfile(
                columnName = colName,
                semanticType = finalType,
                confidence = ranked.second.coerceIn(0.0, 1.0),
                nonEmptyCount = nonEmpty.size,
                uniqueCount = nonEmpty.toSet().size
            )
        }
    }
}
