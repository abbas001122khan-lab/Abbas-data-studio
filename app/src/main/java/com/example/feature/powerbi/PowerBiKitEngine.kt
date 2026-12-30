package com.example.feature.powerbi

import com.example.core.StudioMath
import com.example.data.parsers.CsvParser
import com.example.model.ColumnType
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class PowerBiTableSpec(
    val id: String,
    val fixedFileName: String,
    val displayLabel: String,
    val frame: DataFrame,
    val isFactTable: Boolean = false
)

enum class PowerBiThemePreset(
    val label: String,
    val dataColors: List<String>,
    val accentHex: String,
    val bgHex: String
) {
    INDIGO_EXEC(
        label = "Executive Indigo",
        dataColors = listOf("#4F46E5", "#0EA5E9", "#10B981", "#F59E0B", "#8B5CF6", "#EC4899"),
        accentHex = "#4F46E5",
        bgHex = "#F8FAFC"
    ),
    CORPORATE_NAVY(
        label = "Corporate Navy",
        dataColors = listOf("#1E3A8A", "#0284C7", "#0F766E", "#D97706", "#64748B", "#DC2626"),
        accentHex = "#1E3A8A",
        bgHex = "#F8FAFC"
    ),
    EMERALD_FINANCE(
        label = "Emerald Finance",
        dataColors = listOf("#065F46", "#059669", "#10B981", "#0D9488", "#F59E0B", "#475569"),
        accentHex = "#059669",
        bgHex = "#F0FDF4"
    )
}

data class PowerBiKitBundle(
    val projectName: String,
    val tables: List<PowerBiTableSpec>,
    val daxMeasures: String,
    val themeJson: String,
    val buildGuideMd: String,
    val measureCount: Int
)

/**
 * Pure Kotlin engine for Module 7: Power BI Kit.
 * Generates fixed-name CSVs (fact + dimensions), real DAX measures, a valid Power BI Theme JSON,
 * and a clear build guide bundled into a ZIP. Does NOT edit .pbix files.
 */
object PowerBiKitEngine {

    fun discoverCandidateTables(source: DataFrame): List<PowerBiTableSpec> {
        if (source.columns.isEmpty()) return emptyList()
        val types = ValueParsers.inferColumnTypes(source)
        val out = mutableListOf<PowerBiTableSpec>()

        // 1. Primary Fact Table (100% of rows & columns)
        out.add(
            PowerBiTableSpec(
                id = "fact_data",
                fixedFileName = "fact_data.csv",
                displayLabel = "fact_data (${source.rowCount} rows × ${source.colCount} cols)",
                frame = source,
                isFactTable = true
            )
        )

        // 2. Auto-discovered Calendar Dimension from first Date column
        val dateCol = source.columns.firstOrNull { types[it] == ColumnType.DATE }
        if (dateCol != null) {
            val dIdx = source.columns.indexOf(dateCol)
            val uniqueDates = source.rows
                .mapNotNull { StudioMath.parseDateIso(it.getOrNull(dIdx).orEmpty()) }
                .distinct()
                .sorted()
            if (uniqueDates.isNotEmpty()) {
                val calRows = uniqueDates.map { iso ->
                    val year = iso.take(4)
                    val month = iso.substring(5, 7)
                    val quarter = "Q${((month.toIntOrNull() ?: 1) - 1) / 3 + 1}"
                    val ym = "$year-$month"
                    listOf(iso, year, quarter, month, ym)
                }
                out.add(
                    PowerBiTableSpec(
                        id = "dim_calendar",
                        fixedFileName = "dim_calendar.csv",
                        displayLabel = "dim_calendar (${calRows.size} dates from '$dateCol')",
                        frame = DataFrame(
                            listOf("Date", "Year", "Quarter", "Month", "YearMonth"),
                            calRows,
                            "dim_calendar"
                        )
                    )
                )
            }
        }

        // 3. Auto-discovered Category Dimensions (low/medium cardinality text columns)
        source.columns.forEachIndexed { idx, col ->
            if (types[col] == ColumnType.TEXT && !ValueParsers.isIdentifierColumn(col, emptyList())) {
                val distinctVals = source.rows
                    .map { it.getOrNull(idx)?.trim().orEmpty() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
                if (distinctVals.size in 2..500 && distinctVals.size < source.rowCount.coerceAtLeast(3)) {
                    val slug = toFixedSlug(col)
                    val keyHeader = "${col}_Key"
                    val dimRows = distinctVals.mapIndexed { i, v -> listOf((i + 1).toString(), v) }
                    out.add(
                        PowerBiTableSpec(
                            id = "dim_$slug",
                            fixedFileName = "dim_$slug.csv",
                            displayLabel = "dim_$slug (${dimRows.size} unique values)",
                            frame = DataFrame(listOf(keyHeader, col), dimRows, "dim_$slug")
                        )
                    )
                }
            }
        }
        return out
    }

    fun buildKitBundle(
        projectName: String,
        source: DataFrame,
        selectedTableIds: Set<String>,
        themePreset: PowerBiThemePreset
    ): PowerBiKitBundle {
        val allCandidates = discoverCandidateTables(source)
        val chosen = allCandidates.filter { it.id in selectedTableIds }.ifEmpty {
            allCandidates.take(1)
        }
        val (daxText, measureCount) = generateDaxMeasures(source, chosen)
        val themeJson = generateThemeJson(projectName, themePreset)
        val guideMd = generateBuildGuide(projectName, chosen, measureCount, themePreset)
        return PowerBiKitBundle(
            projectName = projectName,
            tables = chosen,
            daxMeasures = daxText,
            themeJson = themeJson,
            buildGuideMd = guideMd,
            measureCount = measureCount
        )
    }

    fun generateDaxMeasures(source: DataFrame, tables: List<PowerBiTableSpec>): Pair<String, Int> {
        val types = ValueParsers.inferColumnTypes(source)
        val hasCalendar = tables.any { it.id == "dim_calendar" }
        var count = 0
        val sb = StringBuilder()
        sb.appendLine("// Power BI DAX Measures — Generated by Abbasi Data Studio")
        sb.appendLine("// Table reference: 'fact_data' (paste each measure in Modeling -> New Measure)")
        sb.appendLine("// Note: No .pbix binary editing is performed.")
        sb.appendLine()

        sb.appendLine("[Total Rows] = COUNTROWS('fact_data')")
        count++
        sb.appendLine()

        source.columns.forEach { col ->
            val colType = types[col] ?: ColumnType.TEXT
            val safeCol = col.replace("]", "]]")
            val isId = ValueParsers.isIdentifierColumn(col, emptyList())
            val isNonSummable = ValueParsers.isNonSummableColumn(col, colType)

            if ((colType == ColumnType.NUMBER || colType == ColumnType.CURRENCY) && !isId) {
                if (!isNonSummable) {
                    sb.appendLine("[Total $safeCol] = SUM('fact_data'[$safeCol])")
                    count++
                } else {
                    sb.appendLine("// Skipped SUM for '$safeCol' (non-summable rate/unit price/age/ID)")
                }
                sb.appendLine("[Avg $safeCol] = AVERAGE('fact_data'[$safeCol])")
                count++
                sb.appendLine("[Median $safeCol] = MEDIAN('fact_data'[$safeCol])")
                count++
                sb.appendLine("[Min $safeCol] = MIN('fact_data'[$safeCol])")
                count++
                sb.appendLine("[Max $safeCol] = MAX('fact_data'[$safeCol])")
                count++
                sb.appendLine("[Valid Count $safeCol] = COUNT('fact_data'[$safeCol])")
                count++
                if (!isNonSummable && hasCalendar) {
                    sb.appendLine("[YTD $safeCol] = TOTALYTD([Total $safeCol], 'dim_calendar'[Date])")
                    count++
                    sb.appendLine("[Prev Month $safeCol] = CALCULATE([Total $safeCol], PREVIOUSMONTH('dim_calendar'[Date]))")
                    count++
                    sb.appendLine("[MoM Growth % $safeCol] = DIVIDE([Total $safeCol] - [Prev Month $safeCol], [Prev Month $safeCol], BLANK())")
                    count++
                }
                sb.appendLine()
            } else if (colType == ColumnType.TEXT && isId) {
                sb.appendLine("[Unique $safeCol] = DISTINCTCOUNT('fact_data'[$safeCol])")
                count++
            }
        }
        return sb.toString().trimEnd() to count
    }

    fun generateThemeJson(projectName: String, preset: PowerBiThemePreset): String {
        val safeName = "$projectName Theme".replace("\"", "'")
        val colorsJson = preset.dataColors.joinToString(", ") { "\"$it\"" }
        return """{
  "name": "$safeName",
  "dataColors": [$colorsJson],
  "background": "${preset.bgHex}",
  "foreground": "#0F172A",
  "tableAccent": "${preset.accentHex}",
  "visualStyles": {
    "*": {
      "*": {
        "fontFamily": [{ "fontFamily": "Segoe UI" }],
        "background": [{ "color": { "solid": { "color": "#FFFFFF" } }, "transparency": 0 }],
        "border": [{ "show": true, "color": { "solid": { "color": "#E2E8F0" } }, "radius": 8 }]
      }
    },
    "card": {
      "*": {
        "labels": [{ "color": { "solid": { "color": "${preset.accentHex}" } }, "fontSize": 28 }],
        "categoryLabels": [{ "color": { "solid": { "color": "#475569" } }, "fontSize": 11 }]
      }
    }
  }
}"""
    }

    fun generateBuildGuide(
        projectName: String,
        tables: List<PowerBiTableSpec>,
        measureCount: Int,
        preset: PowerBiThemePreset
    ): String = buildString {
        appendLine("# Power BI Build Guide — $projectName")
        appendLine()
        appendLine("> Important: Abbasi Data Studio generates clean CSVs, DAX measures, and a theme JSON.")
        appendLine("> It does **not** create or edit `.pbix` binary files directly.")
        appendLine()
        appendLine("## Files Included in This Kit")
        tables.forEach { t ->
            appendLine("- `${t.fixedFileName}` — ${t.frame.rowCount} rows × ${t.frame.colCount} columns")
        }
        appendLine("- `measures_dax.dax` — $measureCount ready-to-paste DAX measures")
        appendLine("- `powerbi_theme.json` — Theme preset: ${preset.label}")
        appendLine("- `powerbi_build_guide.md` — These setup instructions")
        appendLine()
        appendLine("## Step-by-Step Setup in Power BI Desktop")
        appendLine("1. **Extract ZIP** into a fixed project folder (do not rename the CSV files).")
        appendLine("2. Open **Power BI Desktop → Home → Get Data → Text/CSV** and load each CSV above.")
        appendLine("3. Open **Model view** and verify relationships:")
        if (tables.any { it.id == "dim_calendar" }) {
            appendLine("   - Connect `dim_calendar[Date]` (1) → `fact_data[<Date column>]` (*).")
            appendLine("   - Mark `dim_calendar` as a Date Table (`Table tools → Mark as date table`).")
        }
        tables.filter { !it.isFactTable && it.id != "dim_calendar" }.forEach { dim ->
            val col = dim.frame.columns.getOrNull(1) ?: dim.id.removePrefix("dim_")
            appendLine("   - Connect `${dim.id}[$col]` (1) → `fact_data[$col]` (*).")
        }
        appendLine("4. Apply theme: **View → Themes → Browse for themes → `powerbi_theme.json`**.")
        appendLine("5. Create a `_Measures` table (Enter Data → blank table), then paste measures from `measures_dax.dax` via **Modeling → New measure**.")
        appendLine("6. Build your report page: KPI cards at top, bar chart by dimension, line chart by `dim_calendar[YearMonth]`, and slicers on the side.")
    }

    fun exportKitZip(outputFile: File, bundle: PowerBiKitBundle) {
        outputFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            // Write each CSV table with fixed name
            bundle.tables.forEach { t ->
                val csvBytes = buildCsvUtf8Bom(t.frame)
                zip.putNextEntry(ZipEntry(t.fixedFileName))
                zip.write(csvBytes)
                zip.closeEntry()
            }
            // Write DAX measures
            zip.putNextEntry(ZipEntry("measures_dax.dax"))
            zip.write(bundle.daxMeasures.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            // Write Theme JSON
            zip.putNextEntry(ZipEntry("powerbi_theme.json"))
            zip.write(bundle.themeJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            // Write Build Guide Markdown
            zip.putNextEntry(ZipEntry("powerbi_build_guide.md"))
            zip.write(bundle.buildGuideMd.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    private fun buildCsvUtf8Bom(frame: DataFrame): ByteArray {
        val tmp = File.createTempFile("pbi_csv_", ".csv")
        return try {
            CsvParser.writeToFile(tmp, frame)
            tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }

    private fun toFixedSlug(name: String): String {
        val ascii = name.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return ascii.ifEmpty { "category" }.take(24)
    }
}
