package com.example.feature.templatefill

import com.example.core.PlainError
import com.example.core.StudioMath
import com.example.model.DataFrame
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class TemplatePlaceholder(
    val token: String,          // e.g. "{{total_sales}}"
    val key: String,            // e.g. "total_sales"
    val locations: List<String> // e.g. ["xl/sharedStrings.xml", "xl/worksheets/sheet1.xml"]
)

enum class PlaceholderAgg(val label: String) {
    SUM("Sum"),
    AVERAGE("Average"),
    COUNT("Count"),
    MEDIAN("Median"),
    FIRST("First Row Value"),
    STATIC("Custom Text")
}

data class PlaceholderMapping(
    val token: String,
    val sourceColumn: String? = null,
    val agg: PlaceholderAgg = PlaceholderAgg.SUM,
    val customText: String = ""
)

data class TemplateInspection(
    val templateFileName: String,
    val sheetNames: List<String>,
    val placeholders: List<TemplatePlaceholder>,
    val formulaCount: Int,
    val chartCount: Int,
    val pivotCount: Int,
    val hasStyles: Boolean,
    val tableCount: Int,
    val notes: List<String>,
    val error: PlainError? = null
)

data class TemplateFillReport(
    val outputFile: File,
    val replacedTokens: Map<String, String>,
    val unmappedTokens: List<String>,
    val preservedFormulaCount: Int,
    val preservedChartCount: Int,
    val preservedPivotCount: Int,
    val preservedStyles: Boolean,
    val sourceTotals: Map<String, Double>,
    val filledNumericValues: Map<String, Double>,
    val limitations: List<String>
)

/**
 * Pure Kotlin engine for Module 6: Template Fill.
 * Preserves EVERY non-target ZIP entry in the .xlsx template verbatim —
 * keeping formulas (<f>), styles.xml, charts, drawings, themes, and pivot tables intact!
 * Always fills a COPY (never mutates the original template file).
 */
object TemplateFillEngine {

    private val placeholderRegex = Regex("\\{\\{\\s*([A-Za-z0-9_ .\\-\u0600-\u06FF]+?)\\s*\\}\\}")

    fun inspectTemplate(templateFile: File): TemplateInspection {
        if (!templateFile.exists() || templateFile.length() == 0L) {
            return TemplateInspection(
                templateFile.name, emptyList(), emptyList(), 0, 0, 0, false, 0, emptyList(),
                error = PlainError(
                    title = "Template file is empty or missing",
                    message = "'${templateFile.name}' could not be read.",
                    suggestedFix = "Select a valid .xlsx template containing {{placeholders}}."
                )
            )
        }
        if (templateFile.extension.lowercase(Locale.ROOT) !in setOf("xlsx", "xlsm")) {
            return TemplateInspection(
                templateFile.name, emptyList(), emptyList(), 0, 0, 0, false, 0, emptyList(),
                error = PlainError(
                    title = "Unsupported template type (.${templateFile.extension})",
                    message = "Template Fill requires a Microsoft Excel .xlsx template.",
                    suggestedFix = "Save your template as .xlsx in Excel or Google Sheets."
                )
            )
        }

        return try {
            val entries = readAllZipEntries(templateFile)
            val tokenLocations = linkedMapOf<String, Pair<String, MutableSet<String>>>()
            var formulaCount = 0
            var chartCount = 0
            var pivotCount = 0
            var tableCount = 0
            val sheetNames = mutableListOf<String>()

            entries.forEach { (path, bytes) ->
                when {
                    path.startsWith("xl/charts/chart") && path.endsWith(".xml") -> chartCount++
                    path.startsWith("xl/pivotTables/") && path.endsWith(".xml") -> pivotCount++
                    path.startsWith("xl/tables/") && path.endsWith(".xml") -> tableCount++
                }
                if (path == "xl/workbook.xml") {
                    val xml = String(bytes, Charsets.UTF_8)
                    Regex("name=\"([^\"]+)\"").findAll(xml).forEach { sheetNames.add(it.groupValues[1]) }
                }
                if (path == "xl/sharedStrings.xml" || (path.startsWith("xl/worksheets/sheet") && path.endsWith(".xml"))) {
                    val xml = String(bytes, Charsets.UTF_8)
                    if (path.startsWith("xl/worksheets/sheet")) {
                        formulaCount += Regex("<f[ >]").findAll(xml).count()
                    }
                    placeholderRegex.findAll(xml).forEach { m ->
                        val full = m.groupValues[0]
                        val key = m.groupValues[1].trim()
                        val slot = tokenLocations.getOrPut(full) { key to linkedSetOf() }
                        slot.second.add(path)
                    }
                }
            }

            val hasStyles = entries.containsKey("xl/styles.xml")
            val placeholders = tokenLocations.map { (tok, pair) ->
                TemplatePlaceholder(tok, pair.first, pair.second.toList())
            }
            val notes = buildList {
                add("Detected ${placeholders.size} {{placeholder}}(s) across ${sheetNames.size.coerceAtLeast(1)} sheet(s).")
                if (formulaCount > 0) add("$formulaCount formula(s) detected — will be preserved verbatim.")
                if (chartCount > 0) add("$chartCount chart(s) detected — chart XML will be preserved verbatim.")
                if (pivotCount > 0) add("$pivotCount pivot table(s) detected — XML preserved; open in Excel & click Refresh All to recalculate pivot cache.")
                if (tableCount > 0) add("$tableCount Excel table definition(s) detected.")
                if (placeholders.isEmpty()) add("No {{placeholder}} tags found. Add tags like {{total_sales}} or {{report_date}} in your template.")
            }

            TemplateInspection(
                templateFileName = templateFile.name,
                sheetNames = sheetNames.ifEmpty { listOf("Sheet1") },
                placeholders = placeholders,
                formulaCount = formulaCount,
                chartCount = chartCount,
                pivotCount = pivotCount,
                hasStyles = hasStyles,
                tableCount = tableCount,
                notes = notes
            )
        } catch (e: Exception) {
            TemplateInspection(
                templateFile.name, emptyList(), emptyList(), 0, 0, 0, false, 0, emptyList(),
                error = PlainError(
                    title = "Could not inspect template",
                    message = "Invalid or corrupted XLSX archive (${e.message ?: e.javaClass.simpleName}).",
                    suggestedFix = "Re-save the template in Excel as standard .xlsx (not password-protected)."
                )
            )
        }
    }

    fun suggestMappings(
        inspection: TemplateInspection,
        frame: DataFrame
    ): List<PlaceholderMapping> {
        val colLower = frame.columns.associateBy { it.trim().lowercase(Locale.ROOT) }
        return inspection.placeholders.map { ph ->
            val key = ph.key.lowercase(Locale.ROOT)
            val matchedCol = when {
                colLower.containsKey(key) -> colLower[key]
                else -> frame.columns.firstOrNull { col ->
                    key.contains(col.trim().lowercase(Locale.ROOT)) ||
                        col.trim().lowercase(Locale.ROOT).contains(key)
                }
            }
            val agg = when {
                key.startsWith("avg") || key.startsWith("mean") -> PlaceholderAgg.AVERAGE
                key.startsWith("count") || key.contains("rows") -> PlaceholderAgg.COUNT
                key.startsWith("median") -> PlaceholderAgg.MEDIAN
                key.contains("date") || key.contains("name") || key.contains("region") -> PlaceholderAgg.FIRST
                else -> PlaceholderAgg.SUM
            }
            PlaceholderMapping(
                token = ph.token,
                sourceColumn = matchedCol,
                agg = if (matchedCol != null) agg else PlaceholderAgg.STATIC,
                customText = if (matchedCol == null) "" else ""
            )
        }
    }

    /**
     * Fills a COPY of templateFile into outputFile.
     * Preserves styles, formulas, charts, drawings, themes, and pivot tables verbatim.
     */
    fun fillTemplateCopy(
        templateFile: File,
        outputFile: File,
        data: DataFrame,
        mappings: List<PlaceholderMapping>,
        inspection: TemplateInspection
    ): TemplateFillReport {
        require(templateFile.canonicalPath != outputFile.canonicalPath) {
            "Output file must be a separate copy — original template must never be overwritten."
        }
        outputFile.parentFile?.mkdirs()

        val replacedMap = linkedMapOf<String, String>()
        val filledNums = linkedMapOf<String, Double>()
        val sourceTotals = linkedMapOf<String, Double>()

        val mappingByToken = mappings.associateBy { it.token }
        val unmapped = mutableListOf<String>()

        inspection.placeholders.forEach { ph ->
            val m = mappingByToken[ph.token]
            if (m == null) {
                unmapped.add(ph.token)
                return@forEach
            }
            val resolved = resolveMappingValue(m, data)
            if (resolved != null) {
                replacedMap[ph.token] = resolved.first
                resolved.second?.let { filledNums[ph.token] = it }
            } else {
                unmapped.add(ph.token)
            }
        }

        // Capture source dataset totals for reconciliation comparison
        data.columns.forEachIndexed { idx, col ->
            val tot = StudioMath.computeColumnTotal(data, idx)
            if (tot.validCount > 0) sourceTotals[col] = tot.sum
        }

        val entries = readAllZipEntries(templateFile)
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            entries.forEach { (path, rawBytes) ->
                val outBytes = if (
                    path == "xl/sharedStrings.xml" ||
                    (path.startsWith("xl/worksheets/sheet") && path.endsWith(".xml"))
                ) {
                    var xml = String(rawBytes, Charsets.UTF_8)
                    replacedMap.forEach { (token, value) ->
                        xml = xml.replace(token, xmlEsc(value))
                    }
                    xml.toByteArray(Charsets.UTF_8)
                } else {
                    rawBytes // untouched verbatim: styles, formulas, charts, pivots, drawings, themes!
                }
                zip.putNextEntry(ZipEntry(path))
                zip.write(outBytes)
                zip.closeEntry()
            }
        }

        val limitations = buildList {
            if (inspection.pivotCount > 0) {
                add("Pivot table XML is preserved, but cached pivot results only refresh when opened in Microsoft Excel (Data → Refresh All).")
            }
            if (inspection.chartCount > 0) {
                add("Chart XML is preserved; Excel recalculates chart bounds automatically on open.")
            }
            if (unmapped.isNotEmpty()) {
                add("Unmapped placeholder(s) left unchanged: ${unmapped.joinToString(", ")}")
            }
        }

        return TemplateFillReport(
            outputFile = outputFile,
            replacedTokens = replacedMap,
            unmappedTokens = unmapped,
            preservedFormulaCount = inspection.formulaCount,
            preservedChartCount = inspection.chartCount,
            preservedPivotCount = inspection.pivotCount,
            preservedStyles = inspection.hasStyles,
            sourceTotals = sourceTotals,
            filledNumericValues = filledNums,
            limitations = limitations
        )
    }

    private fun resolveMappingValue(m: PlaceholderMapping, data: DataFrame): Pair<String, Double?>? {
        if (m.agg == PlaceholderAgg.STATIC) {
            return m.customText.takeIf { it.isNotEmpty() }?.let { it to StudioMath.parseNumeric(it) }
        }
        val col = m.sourceColumn ?: return null
        val cIdx = data.columns.indexOf(col)
        if (cIdx < 0) return null
        val tot = StudioMath.computeColumnTotal(data, cIdx)
        return when (m.agg) {
            PlaceholderAgg.SUM -> StudioMath.formatCleanNumber(tot.sum) to tot.sum
            PlaceholderAgg.AVERAGE -> StudioMath.formatCleanNumber(tot.mean) to tot.mean
            PlaceholderAgg.MEDIAN -> StudioMath.formatCleanNumber(tot.median) to tot.median
            PlaceholderAgg.COUNT -> tot.validCount.toString() to tot.validCount.toDouble()
            PlaceholderAgg.FIRST -> {
                val first = data.rows.firstOrNull { !it.getOrNull(cIdx).isNullOrBlank() }?.getOrNull(cIdx).orEmpty()
                first to StudioMath.parseNumeric(first)
            }
            PlaceholderAgg.STATIC -> m.customText to StudioMath.parseNumeric(m.customText)
        }
    }

    private fun readAllZipEntries(file: File): LinkedHashMap<String, ByteArray> {
        val map = linkedMapOf<String, ByteArray>()
        ZipInputStream(file.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val baos = ByteArrayOutputStream()
                    zis.copyTo(baos)
                    map[entry.name] = baos.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return map
    }

    private fun xmlEsc(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
