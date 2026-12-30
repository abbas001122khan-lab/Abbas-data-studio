package com.example.core

import com.example.model.DataFrame
import java.util.UUID

enum class StudioModule(
    val number: Int,
    val titleEn: String,
    val titleUr: String,
    val subtitleEn: String,
    val stage: String,
    val isLive: Boolean
) {
    DATA_ENTRY(1, "Data Entry", "ڈیٹا انٹری", "Fields, rules, form/grid & duplicates", "A", true),
    CLEANING(2, "Cleaning", "ڈیٹا کلیننگ", "Import, profile, blanks, dups & outliers", "A", true),
    FORMATTING(3, "Formatting", "فارمیٹنگ", "Dates, currency, split, merge & templates", "A", true),
    ANALYSIS(4, "Analysis", "تجزیہ", "Stats, pivot, correlation & forecast", "B", true),
    DASHBOARD(5, "Dashboard", "ڈیش بورڈ", "KPIs, charts, filters & XLSX export", "B", true),
    TEMPLATE_FILL(6, "Template Fill", "ٹیمپلیٹ فل", "Fill {{placeholders}} & keep styles", "B", true),
    POWER_BI_KIT(7, "Power BI Kit", "پاور بی آئی کٹ", "CSVs, DAX measures, theme & guide", "C", true),
    FILE_STUDIO(8, "File Studio", "فائل اسٹوڈیو", "Export PDF, XLSX, DOCX & CSV", "C", true),
    IMAGE_PDF_TO_EXCEL(9, "Image/PDF to Excel", "تصویر/PDF سے ایکسل", "Gemini AI extraction with review", "C", true),
    SCRIPTS(10, "Python/R Scripts", "پائتھن/R اسکرپٹس", "Reproducible pandas, numpy & R code", "D", true),
    ALL_IN_ONE(11, "All-in-One", "آل اِن وَن", "Full pipeline to delivery ZIP", "D", true),
    RESULTS(12, "Results", "رزلٹ", "Confirm, tick/untick & export deliverables", "D", true)
}

enum class FieldType(val label: String) {
    TEXT("Text"),
    NUMBER("Number"),
    CURRENCY("Currency"),
    PERCENT("Percent"),
    DATE("Date"),
    BOOLEAN("Yes/No")
}

data class FieldRule(
    val name: String,
    val type: FieldType = FieldType.TEXT,
    val required: Boolean = false,
    val unique: Boolean = false,
    val minValue: Double? = null,
    val maxValue: Double? = null,
    val defaultValue: String = ""
)

data class RowIssue(
    val rowIndex: Int, // 0-based data row index
    val column: String,
    val value: String,
    val reason: String,
    val suggestedFix: String
)

data class PlainError(
    val title: String,
    val message: String,
    val suggestedFix: String
)

data class NumericTotalSnapshot(
    val column: String,
    val validCount: Int,
    val blankCount: Int,
    val excludedTextCount: Int,
    val sum: Double,
    val mean: Double,
    val median: Double
)

data class DatasetSummaryStats(
    val rowCount: Int,
    val colCount: Int,
    val blankCellCount: Int,
    val exactDuplicateRowCount: Int,
    val numericTotals: List<NumericTotalSnapshot>
)

data class CellDiffSample(
    val rowNumber: Int, // 1-based for users
    val column: String,
    val before: String,
    val after: String
)

data class ChangePreview(
    val id: String = UUID.randomUUID().toString(),
    val module: StudioModule,
    val actionTitle: String,
    val description: String,
    val beforeStats: DatasetSummaryStats,
    val afterStats: DatasetSummaryStats,
    val sampleDiffs: List<CellDiffSample>,
    val rowsAdded: Int,
    val rowsRemoved: Int,
    val cellsChanged: Int,
    val treatmentNote: String, // e.g., "Blanks kept; exact duplicates removed; text trimmed & Title-Cased"
    val candidateFrame: DataFrame
)

data class ChangeAuditEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val module: StudioModule,
    val actionTitle: String,
    val description: String,
    val beforeRows: Int,
    val afterRows: Int,
    val cellsChanged: Int,
    val treatmentNote: String,
    val totalsSummary: String
)

data class DatasetSnapshot(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val frame: DataFrame,
    val timestampMs: Long = System.currentTimeMillis()
)

data class OriginalFileInfo(
    val fileName: String,
    val absolutePath: String,
    val extension: String,
    val sizeBytes: Long,
    val sha256Short: String,
    val importedAtMs: Long = System.currentTimeMillis(),
    val rowCountAtImport: Int = 0,
    val colCountAtImport: Int = 0
)

data class ConfirmedResultItem(
    val id: String = UUID.randomUUID().toString().take(10),
    val module: StudioModule,
    val title: String,
    val summary: String,
    val detailLine: String = "",
    val rowCount: Int = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val selected: Boolean = true
)

data class SharedWorkspaceProject(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val clientName: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val originalFile: OriginalFileInfo? = null,
    val fieldRules: List<FieldRule> = emptyList(),
    val workingFrame: DataFrame = DataFrame.EMPTY,
    val auditLog: List<ChangeAuditEntry> = emptyList(),
    val undoStack: List<DatasetSnapshot> = emptyList(),
    val resultsVault: List<ConfirmedResultItem> = emptyList()
)

enum class BlankHandling(val label: String) {
    KEEP("Keep Blanks"),
    FILL_MEAN("Fill Mean"),
    FILL_MEDIAN("Fill Median"),
    FILL_MODE("Fill Mode"),
    FILL_CUSTOM("Fill Custom")
}

enum class DuplicateHandling(val label: String) {
    KEEP("Keep All"),
    REMOVE_EXACT("Remove Exact")
}

enum class SpaceCaseHandling(val label: String) {
    NONE("No Change"),
    TRIM_ONLY("Trim Spaces"),
    TRIM_TITLE("Trim + Title Case"),
    TRIM_LOWER("Trim + lowercase"),
    TRIM_UPPER("Trim + UPPERCASE")
}

enum class OutlierHandling(val label: String) {
    KEEP("Keep All"),
    FLAG_NOTE("Flag Only (IQR)"),
    REMOVE_IQR("Remove Outliers (IQR)")
}

data class CleaningPlan(
    val blankHandling: BlankHandling = BlankHandling.KEEP,
    val customBlankValue: String = "",
    val blankTargetColumns: Set<String> = emptySet(), // empty = all columns
    val duplicateHandling: DuplicateHandling = DuplicateHandling.REMOVE_EXACT,
    val spaceCaseHandling: SpaceCaseHandling = SpaceCaseHandling.TRIM_TITLE,
    val textTargetColumns: Set<String> = emptySet(), // empty = text columns only
    val fixWrongTypes: Boolean = true,
    val outlierHandling: OutlierHandling = OutlierHandling.KEEP,
    val dropCompletelyEmptyRows: Boolean = true
)

data class ColumnProfile(
    val name: String,
    val index: Int,
    val inferredType: FieldType,
    val nonBlankCount: Int,
    val blankCount: Int,
    val uniqueCount: Int,
    val whitespaceIssueCount: Int,
    val casingVariantCount: Int,
    val wrongTypeCount: Int,
    val outlierCount: Int,
    val sampleValues: List<String>,
    val sum: Double? = null,
    val mean: Double? = null,
    val median: Double? = null,
    val min: Double? = null,
    val max: Double? = null
)

data class DatasetProfileReport(
    val rowCount: Int,
    val colCount: Int,
    val exactDuplicateRows: Int,
    val completelyEmptyRows: Int,
    val totalBlankCells: Int,
    val totalWhitespaceIssues: Int,
    val totalWrongTypeCells: Int,
    val totalOutlierCells: Int,
    val columns: List<ColumnProfile>,
    val summaryNotes: List<String>
)

enum class DateFormatChoice(val label: String, val example: String) {
    KEEP("Keep", "—"),
    ISO("YYYY-MM-DD", "2026-03-15"),
    DMY_SLASH("DD/MM/YYYY", "15/03/2026"),
    MDY_SLASH("MM/DD/YYYY", "03/15/2026"),
    DD_MON_YYYY("DD MMM YYYY", "15 Mar 2026")
}

enum class NumberFormatChoice(val label: String, val example: String) {
    KEEP("Keep", "—"),
    INTEGER("Integer (0 dec)", "1,250"),
    TWO_DECIMALS("2 Decimals", "1,250.50"),
    NO_COMMAS_2DEC("Plain 2 Dec", "1250.50")
}

enum class CurrencyFormatChoice(val label: String, val prefix: String) {
    NONE("None", ""),
    PKR_RS("Rs.", "Rs. "),
    PKR("PKR", "PKR "),
    USD("$", "$"),
    EUR("€", "€"),
    GBP("£", "£"),
    AED("AED", "AED ")
}

enum class TextFormatChoice(val label: String) {
    KEEP("Keep"),
    TRIM("Trim"),
    TITLE_CASE("Title Case"),
    UPPER("UPPERCASE"),
    LOWER("lowercase")
}

data class ColumnFormatRule(
    val columnName: String,
    val dateFormat: DateFormatChoice = DateFormatChoice.KEEP,
    val numberFormat: NumberFormatChoice = NumberFormatChoice.KEEP,
    val currencyFormat: CurrencyFormatChoice = CurrencyFormatChoice.NONE,
    val textFormat: TextFormatChoice = TextFormatChoice.KEEP
)

data class SplitColumnOp(
    val sourceColumn: String,
    val delimiter: String,
    val firstName: String,
    val secondName: String
)

data class MergeColumnsOp(
    val firstColumn: String,
    val secondColumn: String,
    val separator: String,
    val targetName: String,
    val dropOriginals: Boolean = false
)

data class FormattingTemplate(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val columnRules: List<ColumnFormatRule> = emptyList(),
    val renames: Map<String, String> = emptyMap(),
    val splitOp: SplitColumnOp? = null,
    val mergeOp: MergeColumnsOp? = null
)
