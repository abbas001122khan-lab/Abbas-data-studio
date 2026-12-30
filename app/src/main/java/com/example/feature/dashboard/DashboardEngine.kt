package com.example.feature.dashboard

import com.example.core.StudioMath
import com.example.model.DataFrame
import com.example.workers.ValueParsers
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class KpiAgg(val label: String, val excelFn: String) {
    SUM("Sum", "SUM"),
    AVERAGE("Average", "AVERAGE"),
    MEDIAN("Median", "MEDIAN"),
    COUNT("Count", "COUNT"),
    MIN("Min", "MIN"),
    MAX("Max", "MAX")
}

data class DashboardKpiSpec(
    val column: String,
    val agg: KpiAgg
)

data class DashboardKpiResult(
    val spec: DashboardKpiSpec,
    val value: Double,
    val validCount: Int,
    val blankCount: Int,
    val excelFormula: String
)

data class DashboardConfig(
    val title: String = "Executive Dashboard",
    val selectedKpis: List<DashboardKpiSpec> = emptyList(),
    val categoryColumn: String? = null,
    val dateColumn: String? = null,
    val chartValueColumn: String? = null,
    val filterCategoryValues: Set<String> = emptySet(), // empty = all
    val filterMonths: Set<String> = emptySet(),         // empty = all
    val includeBarChart: Boolean = true,
    val includeTrendChart: Boolean = true,
    val includeShareChart: Boolean = true
)

data class DashboardModel(
    val filteredFrame: DataFrame,
    val totalSourceRows: Int,
    val kpis: List<DashboardKpiResult>,
    val categorySeries: LinkedHashMap<String, Double>,
    val monthlySeries: LinkedHashMap<String, Double>,
    val availableCategories: List<String>,
    val availableMonths: List<String>
)

/**
 * Pure Kotlin engine for Module 5: Dashboard.
 * Supports multi-KPI selection, live filtering, exact in-code math,
 * and exports a styled Microsoft Excel (.xlsx) workbook with REAL live formulas
 * (=SUM, =AVERAGE, =MEDIAN, =COUNT, =MIN, =MAX, =SUMIF).
 */
object DashboardEngine {

    fun buildDashboard(source: DataFrame, config: DashboardConfig): DashboardModel {
        val catCol = config.categoryColumn?.takeIf { it in source.columns }
        val dateCol = config.dateColumn?.takeIf { it in source.columns }
        val catIdx = catCol?.let { source.columns.indexOf(it) } ?: -1
        val dateIdx = dateCol?.let { source.columns.indexOf(it) } ?: -1

        val availCats = if (catIdx >= 0) {
            source.rows.map { it.getOrNull(catIdx)?.trim().orEmpty().ifEmpty { "(Blank)" } }.distinct().sorted()
        } else emptyList()
        val availMonths = if (dateIdx >= 0) {
            source.rows.mapNotNull { StudioMath.parseDateIso(it.getOrNull(dateIdx).orEmpty())?.take(7) }.distinct().sorted()
        } else emptyList()

        val filteredRows = source.rows.filter { row ->
            val catOk = config.filterCategoryValues.isEmpty() || catIdx < 0 ||
                row.getOrNull(catIdx)?.trim().orEmpty().ifEmpty { "(Blank)" } in config.filterCategoryValues
            val monthOk = config.filterMonths.isEmpty() || dateIdx < 0 ||
                StudioMath.parseDateIso(row.getOrNull(dateIdx).orEmpty())?.take(7) in config.filterMonths
            catOk && monthOk
        }
        val filtered = DataFrame(source.columns, filteredRows, source.sheetName.ifBlank { "Data" })

        val kpis = config.selectedKpis.mapNotNull { spec ->
            val cIdx = filtered.columns.indexOf(spec.column)
            if (cIdx < 0) return@mapNotNull null
            val tot = StudioMath.computeColumnTotal(filtered, cIdx)
            val nums = filtered.rows.mapNotNull { StudioMath.parseNumeric(it.getOrNull(cIdx).orEmpty()) }
            val value = when (spec.agg) {
                KpiAgg.SUM -> tot.sum
                KpiAgg.AVERAGE -> tot.mean
                KpiAgg.MEDIAN -> tot.median
                KpiAgg.COUNT -> tot.validCount.toDouble()
                KpiAgg.MIN -> nums.minOrNull() ?: 0.0
                KpiAgg.MAX -> nums.maxOrNull() ?: 0.0
            }
            val letter = colIndexToLetters(cIdx)
            val endRow = (filtered.rowCount + 1).coerceAtLeast(2)
            val formula = "${spec.agg.excelFn}(Data!${letter}2:${letter}$endRow)"
            DashboardKpiResult(spec, value, tot.validCount, tot.blankCount, formula)
        }

        val chartValCol = config.chartValueColumn?.takeIf { it in filtered.columns }
            ?: config.selectedKpis.firstOrNull()?.column
        val catSeries = if (catCol != null && chartValCol != null) {
            LinkedHashMap(StudioMath.groupBySum(filtered, catCol, chartValCol).entries.sortedByDescending { it.value }.associate { it.key to it.value })
        } else linkedMapOf()
        val monthSeries = if (dateCol != null && chartValCol != null) {
            StudioMath.groupByMonthSum(filtered, dateCol, chartValCol)
        } else linkedMapOf()

        return DashboardModel(
            filteredFrame = filtered,
            totalSourceRows = source.rowCount,
            kpis = kpis,
            categorySeries = catSeries,
            monthlySeries = monthSeries,
            availableCategories = availCats,
            availableMonths = availMonths
        )
    }

    /**
     * Exports a clean 2-sheet Excel (.xlsx) workbook:
     * - Sheet 1: "Dashboard" with live Excel KPI formulas (=SUM/=AVERAGE/=MEDIAN/=COUNT/=SUMIF)
     * - Sheet 2: "Data" containing 100% of filtered rows with numeric cells stored as numbers (t="n")
     */
    fun exportDashboardXlsxWithFormulas(
        outputFile: File,
        config: DashboardConfig,
        model: DashboardModel
    ) {
        outputFile.parentFile?.mkdirs()
        val df = model.filteredFrame
        val dataEndRow = (df.rowCount + 1).coerceAtLeast(2)
        val catIdx = config.categoryColumn?.let { df.columns.indexOf(it) } ?: -1
        val valCol = config.chartValueColumn ?: config.selectedKpis.firstOrNull()?.column
        val valIdx = valCol?.let { df.columns.indexOf(it) } ?: -1

        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            fun putXml(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            putXml(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            )
            putXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            putXml(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Dashboard" sheetId="1" r:id="rId1"/>
    <sheet name="Data" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""
            )
            putXml(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )
            putXml(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1F4E79"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE0E7FF"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border><left style="thin"><color rgb="FFD1D5DB"/></left><right style="thin"><color rgb="FFD1D5DB"/></right><top style="thin"><color rgb="FFD1D5DB"/></top><bottom style="thin"><color rgb="FFD1D5DB"/></bottom><diagonal/></border>
  </borders>
  <cellXfs count="4">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" applyFont="1" applyFill="1" applyBorder="1"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
    <xf numFmtId="4" fontId="0" fillId="3" borderId="1" applyNumberFormat="1" applyFill="1" applyBorder="1"/>
  </cellXfs>
</styleSheet>"""
            )

            // Sheet 1: Dashboard (live formulas + cached <v> value so viewers match immediately)
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val dw = BufferedWriter(OutputStreamWriter(zip, Charsets.UTF_8), 32 * 1024)
            dw.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            dw.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            dw.write("""<cols><col min="1" max="1" width="28" customWidth="1"/><col min="2" max="2" width="18" customWidth="1"/><col min="3" max="3" width="14" customWidth="1"/><col min="4" max="4" width="14" customWidth="1"/></cols>""")
            dw.write("""<sheetData>""")
            var rNum = 1
            dw.write("""<row r="$rNum" ht="28" customHeight="1"><c r="A$rNum" s="2" t="inlineStr"><is><t>${xmlEsc(config.title)}</t></is></c></row>""")
            rNum += 2
            dw.write("""<row r="$rNum"><c r="A$rNum" s="1" t="inlineStr"><is><t>KPI Metric</t></is></c><c r="B$rNum" s="1" t="inlineStr"><is><t>Value (Formula)</t></is></c><c r="C$rNum" s="1" t="inlineStr"><is><t>Valid Rows</t></is></c><c r="D$rNum" s="1" t="inlineStr"><is><t>Blank Rows</t></is></c></row>""")
            model.kpis.forEach { kpi ->
                rNum++
                val lbl = "${kpi.spec.agg.label} of ${kpi.spec.column}"
                dw.write("""<row r="$rNum">""")
                dw.write("""<c r="A$rNum" s="0" t="inlineStr"><is><t>${xmlEsc(lbl)}</t></is></c>""")
                dw.write("""<c r="B$rNum" s="3"><f>${xmlEsc(kpi.excelFormula)}</f><v>${kpi.value}</v></c>""")
                dw.write("""<c r="C$rNum" s="0"><v>${kpi.validCount}</v></c>""")
                dw.write("""<c r="D$rNum" s="0"><v>${kpi.blankCount}</v></c>""")
                dw.write("""</row>""")
            }

            if (model.categorySeries.isNotEmpty() && catIdx >= 0 && valIdx >= 0) {
                val catL = colIndexToLetters(catIdx)
                val valL = colIndexToLetters(valIdx)
                rNum += 2
                dw.write("""<row r="$rNum"><c r="A$rNum" s="1" t="inlineStr"><is><t>${xmlEsc(config.categoryColumn.orEmpty())}</t></is></c><c r="B$rNum" s="1" t="inlineStr"><is><t>SUMIF (${xmlEsc(valCol.orEmpty())})</t></is></c></row>""")
                model.categorySeries.forEach { (cat, sumVal) ->
                    rNum++
                    val f = """SUMIF(Data!${catL}2:${catL}$dataEndRow,A$rNum,Data!${valL}2:${valL}$dataEndRow)"""
                    dw.write("""<row r="$rNum">""")
                    dw.write("""<c r="A$rNum" s="0" t="inlineStr"><is><t>${xmlEsc(cat)}</t></is></c>""")
                    dw.write("""<c r="B$rNum" s="3"><f>${xmlEsc(f)}</f><v>$sumVal</v></c>""")
                    dw.write("""</row>""")
                }
            }
            dw.write("""</sheetData></worksheet>""")
            dw.flush()
            zip.closeEntry()

            // Sheet 2: Data (numeric values stored as numeric XML cells so Excel formulas calculate accurately!)
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet2.xml"))
            val sw = BufferedWriter(OutputStreamWriter(zip, Charsets.UTF_8), 64 * 1024)
            sw.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sw.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            sw.write("""<row r="1">""")
            df.columns.forEachIndexed { c, h ->
                sw.write("""<c r="${colIndexToLetters(c)}1" s="1" t="inlineStr"><is><t>${xmlEsc(h)}</t></is></c>""")
            }
            sw.write("""</row>""")
            df.rows.forEachIndexed { i, row ->
                val rn = i + 2
                sw.write("""<row r="$rn">""")
                df.columns.forEachIndexed { c, colName ->
                    val raw = row.getOrNull(c).orEmpty()
                    if (raw.isNotEmpty()) {
                        val isId = ValueParsers.isIdentifierColumn(colName, listOf(raw))
                        val num = if (!isId) StudioMath.parseNumeric(raw) else null
                        if (num != null && num.isFinite() && !raw.contains("-")) {
                            sw.write("""<c r="${colIndexToLetters(c)}$rn" s="0"><v>$num</v></c>""")
                        } else if (num != null && num.isFinite() && raw.startsWith("-") && raw.drop(1).all { it.isDigit() || it == '.' || it == ',' }) {
                            sw.write("""<c r="${colIndexToLetters(c)}$rn" s="0"><v>$num</v></c>""")
                        } else {
                            sw.write("""<c r="${colIndexToLetters(c)}$rn" s="0" t="inlineStr"><is><t>${xmlEsc(raw)}</t></is></c>""")
                        }
                    }
                }
                sw.write("""</row>""")
            }
            sw.write("""</sheetData></worksheet>""")
            sw.flush()
            zip.closeEntry()
        }
    }

    private fun colIndexToLetters(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.append(('A' + (i % 26)))
            i = (i / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun xmlEsc(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
