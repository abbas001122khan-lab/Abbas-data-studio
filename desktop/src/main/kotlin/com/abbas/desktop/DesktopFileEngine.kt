package com.abbas.desktop

import com.example.data.parsers.CsvParser
import com.example.export.StreamingPdfDataWriter
import com.example.model.ColumnType
import com.example.model.DashboardTemplate
import com.example.model.DashboardTemplateEngine
import com.example.model.DataFrame
import com.example.model.PipelineOutput
import com.example.workers.ValueParsers
import org.w3c.dom.Element
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory

data class DesktopParsedInput(
    val frame: DataFrame,
    val sheetNames: List<String>,
    val selectedSheet: String
)

enum class DesktopExportFormat(val label: String, val extension: String) {
    EXCEL("Excel Workbook (.xlsx)", "xlsx"),
    CSV("Cleaned CSV (.csv)", "csv"),
    PDF("Vector PDF Report (.pdf)", "pdf"),
    WORD("Word Executive Report (.docx)", "docx"),
    HTML("Interactive HTML Dashboard (.html)", "html")
}

data class DesktopExportOptions(
    val includeData: Boolean = true,
    val includeStats: Boolean = true,
    val includePivot: Boolean = true,
    val includeSummary: Boolean = true,
    val includeChangeLog: Boolean = true,
    val template: DashboardTemplate = DashboardTemplate.POWER_BI,
    val formats: Set<DesktopExportFormat> = setOf(
        DesktopExportFormat.EXCEL,
        DesktopExportFormat.CSV,
        DesktopExportFormat.PDF,
        DesktopExportFormat.WORD
    )
)

object DesktopFileEngine {

    private enum class ColFormatKind {
        TEXT, PLAIN_INT, INTEGER, DECIMAL, CURRENCY, PERCENT
    }

    fun loadFile(file: File, requestedSheet: String? = null): DesktopParsedInput {
        val ext = file.extension.lowercase(Locale.ROOT)
        return when (ext) {
            "xlsx" -> parseXlsx(file, requestedSheet)
            "docx" -> {
                val df = parseDocx(file)
                DesktopParsedInput(df, listOf("Document"), "Document")
            }
            "tsv" -> {
                val df = CsvParser.parseFile(file, sheetName = file.nameWithoutExtension)
                DesktopParsedInput(df, listOf("TSV"), "TSV")
            }
            else -> {
                val df = CsvParser.parseFile(file, sheetName = file.nameWithoutExtension)
                DesktopParsedInput(df, listOf("CSV"), "CSV")
            }
        }
    }

    fun listExcelSheets(file: File): List<String> {
        if (!file.extension.equals("xlsx", ignoreCase = true)) return emptyList()
        return runCatching {
            ZipFile(file).use { zip ->
                val wbEntry = zip.getEntry("xl/workbook.xml") ?: return@use listOf("Sheet1")
                val doc = newDocBuilder().parse(zip.getInputStream(wbEntry))
                val sheets = doc.getElementsByTagName("sheet")
                val names = mutableListOf<String>()
                for (i in 0 until sheets.length) {
                    val el = sheets.item(i) as? Element ?: continue
                    val name = el.getAttribute("name").trim()
                    if (name.isNotEmpty()) names.add(name)
                }
                names.ifEmpty { listOf("Sheet1") }
            }
        }.getOrDefault(listOf("Sheet1"))
    }

    private fun parseXlsx(file: File, requestedSheet: String?): DesktopParsedInput {
        ZipFile(file).use { zip ->
            val sharedStrings = zip.getEntry("xl/sharedStrings.xml")?.let { entry ->
                parseSharedStringsDom(zip.getInputStream(entry).readBytes())
            } ?: emptyList()
            val dateStyleIndices = zip.getEntry("xl/styles.xml")?.let { entry ->
                parseDateStylesDom(zip.getInputStream(entry).readBytes())
            } ?: emptySet()

            val relsMap = zip.getEntry("xl/_rels/workbook.xml.rels")?.let { entry ->
                val doc = newDocBuilder().parse(zip.getInputStream(entry))
                val nodes = doc.getElementsByTagName("Relationship")
                buildMap {
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? Element ?: continue
                        val id = el.getAttribute("Id")
                        val target = el.getAttribute("Target")
                        if (id.isNotBlank() && target.isNotBlank()) put(id, target)
                    }
                }
            } ?: emptyMap()

            val wbEntry = zip.getEntry("xl/workbook.xml")
            val sheetMetas = mutableListOf<Pair<String, String>>()
            if (wbEntry != null) {
                val doc = newDocBuilder().parse(zip.getInputStream(wbEntry))
                val nodes = doc.getElementsByTagName("sheet")
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    val name = el.getAttribute("name").trim().ifEmpty { "Sheet${i + 1}" }
                    val rId = el.getAttribute("r:id").ifBlank { el.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id") }
                    val rawTarget = relsMap[rId]
                    val target = when {
                        rawTarget == null -> "xl/worksheets/sheet${i + 1}.xml"
                        rawTarget.startsWith("/") -> rawTarget.removePrefix("/")
                        rawTarget.startsWith("xl/") -> rawTarget
                        else -> "xl/$rawTarget"
                    }
                    sheetMetas.add(name to target)
                }
            }
            if (sheetMetas.isEmpty()) sheetMetas.add("Sheet1" to "xl/worksheets/sheet1.xml")

            val chosen = if (!requestedSheet.isNullOrBlank()) {
                sheetMetas.firstOrNull { it.first == requestedSheet } ?: sheetMetas.first()
            } else sheetMetas.first()

            val sheetEntry = zip.getEntry(chosen.second)
                ?: zip.entries().asSequence().firstOrNull { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                ?: return DesktopParsedInput(DataFrame.EMPTY, sheetMetas.map { it.first }, chosen.first)

            val doc = newDocBuilder().parse(zip.getInputStream(sheetEntry))
            val rowNodes = doc.getElementsByTagName("row")
            val rowsByNum = linkedMapOf<Int, MutableMap<Int, String>>()
            for (i in 0 until rowNodes.length) {
                val rowEl = rowNodes.item(i) as? Element ?: continue
                val rowIdx = rowEl.getAttribute("r").toIntOrNull()?.minus(1) ?: i
                val cellNodes = rowEl.getElementsByTagName("c")
                val rowMap = mutableMapOf<Int, String>()
                var colCursor = 0
                for (c in 0 until cellNodes.length) {
                    val cellEl = cellNodes.item(c) as? Element ?: continue
                    val ref = cellEl.getAttribute("r")
                    val colIdx = if (ref.isNotBlank()) colLettersToIndex(ref.takeWhile { it.isLetter() }) else colCursor
                    val t = cellEl.getAttribute("t")
                    val styleIdx = cellEl.getAttribute("s").toIntOrNull() ?: -1
                    val decoded = when (t) {
                        "s" -> {
                            val vText = cellEl.getElementsByTagName("v").item(0)?.textContent.orEmpty().trim()
                            vText.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                        }
                        "inlineStr" -> {
                            val tNodes = cellEl.getElementsByTagName("t")
                            buildString {
                                for (k in 0 until tNodes.length) append(tNodes.item(k).textContent.orEmpty())
                            }
                        }
                        "b" -> if (cellEl.getElementsByTagName("v").item(0)?.textContent?.trim() == "1") "TRUE" else "FALSE"
                        else -> {
                            val raw = cellEl.getElementsByTagName("v").item(0)?.textContent.orEmpty().trim()
                            if (styleIdx in dateStyleIndices) {
                                ValueParsers.parseDateToIso(raw, allowExcelSerial = true) ?: raw
                            } else raw
                        }
                    }
                    rowMap[colIdx] = decoded
                    colCursor = colIdx + 1
                }
                if (rowMap.values.any { it.isNotBlank() }) rowsByNum[rowIdx] = rowMap
            }

            if (rowsByNum.isEmpty()) return DesktopParsedInput(DataFrame.EMPTY, sheetMetas.map { it.first }, chosen.first)
            val orderedRows = rowsByNum.entries.sortedBy { it.key }.map { it.value }
            val maxCols = orderedRows.maxOf { (it.keys.maxOrNull() ?: 0) + 1 }.coerceAtLeast(1)
            val headerMap = orderedRows.first()
            val headers = (0 until maxCols).map { c -> headerMap[c]?.trim().orEmpty().ifEmpty { "column_${c + 1}" } }
            val dataRows = orderedRows.drop(1).map { m -> (0 until maxCols).map { c -> m[c].orEmpty() } }
            val df = DataFrame(columns = headers, rows = dataRows, sheetName = chosen.first)
            return DesktopParsedInput(df, sheetMetas.map { it.first }, chosen.first)
        }
    }

    private fun parseSharedStringsDom(bytes: ByteArray): List<String> {
        val doc = newDocBuilder().parse(ByteArrayInputStream(bytes))
        val siNodes = doc.getElementsByTagName("si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val sb = StringBuilder()
            collectTextExcludingRPh(si, sb)
            list.add(sb.toString())
        }
        return list
    }

    private fun collectTextExcludingRPh(node: org.w3c.dom.Node, sb: StringBuilder) {
        val local = node.localName ?: node.nodeName.substringAfterLast(':')
        if (local == "rPh") return
        if (local == "t") {
            sb.append(node.textContent.orEmpty())
            return
        }
        val children = node.childNodes
        for (i in 0 until children.length) {
            collectTextExcludingRPh(children.item(i), sb)
        }
    }

    private fun parseDateStylesDom(bytes: ByteArray): Set<Int> {
        val doc = newDocBuilder().parse(ByteArrayInputStream(bytes))
        val builtInDateFmtIds = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 27, 30, 36, 45, 46, 47, 50, 57)
        val dateTokenRegex = Regex("(?:yy+|yyyy|dd+|mm+|m/d|d/m)")
        val customDateIds = mutableSetOf<Int>()
        val numFmts = doc.getElementsByTagName("numFmt")
        for (i in 0 until numFmts.length) {
            val el = numFmts.item(i) as? Element ?: continue
            val id = el.getAttribute("numFmtId").toIntOrNull() ?: continue
            val code = el.getAttribute("formatCode")
                .replace(Regex("\"[^\"]*\""), "")
                .replace(Regex("\\[[^\\]]*\\]"), "")
                .lowercase(Locale.ROOT)
            if (!code.contains('#') && !code.contains('0') && dateTokenRegex.containsMatchIn(code)) {
                customDateIds.add(id)
            }
        }
        val result = mutableSetOf<Int>()
        val cellXfsList = doc.getElementsByTagName("cellXfs")
        if (cellXfsList.length > 0) {
            val cellXfs = cellXfsList.item(0) as? Element
            val xfNodes = cellXfs?.getElementsByTagName("xf")
            if (xfNodes != null) {
                for (i in 0 until xfNodes.length) {
                    val xf = xfNodes.item(i) as? Element ?: continue
                    val fmtId = xf.getAttribute("numFmtId").toIntOrNull() ?: -1
                    if (fmtId in builtInDateFmtIds || fmtId in customDateIds) result.add(i)
                }
            }
        }
        return result
    }

    private fun parseDocx(file: File): DataFrame {
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml") ?: return DataFrame.EMPTY
            val doc = newDocBuilder().parse(zip.getInputStream(docEntry))
            val tables = doc.getElementsByTagName("w:tbl")
            if (tables.length > 0) {
                val tbl = tables.item(0) as Element
                val trNodes = tbl.getElementsByTagName("w:tr")
                val grid = mutableListOf<List<String>>()
                for (r in 0 until trNodes.length) {
                    val tr = trNodes.item(r) as? Element ?: continue
                    val tcNodes = tr.getElementsByTagName("w:tc")
                    val row = mutableListOf<String>()
                    for (c in 0 until tcNodes.length) {
                        val tc = tcNodes.item(c) as? Element ?: continue
                        row.add(tc.textContent.orEmpty().trim())
                    }
                    if (row.any { it.isNotBlank() }) grid.add(row)
                }
                if (grid.isNotEmpty()) {
                    val maxC = grid.maxOf { it.size }.coerceAtLeast(1)
                    val hdr = (0 until maxC).map { i -> grid.first().getOrNull(i).orEmpty().ifBlank { "column_${i + 1}" } }
                    val rows = grid.drop(1).map { r -> (0 until maxC).map { i -> r.getOrNull(i).orEmpty() } }
                    return DataFrame(hdr, rows, file.nameWithoutExtension)
                }
            }
            val pNodes = doc.getElementsByTagName("w:p")
            val lines = mutableListOf<List<String>>()
            for (i in 0 until pNodes.length) {
                val txt = pNodes.item(i).textContent.orEmpty().trim()
                if (txt.isNotEmpty()) lines.add(listOf(txt))
            }
            return if (lines.isEmpty()) DataFrame.EMPTY else DataFrame(listOf("content"), lines, file.nameWithoutExtension)
        }
    }

    fun exportAll(
        outputDir: File,
        projectTitle: String,
        output: PipelineOutput,
        options: DesktopExportOptions,
        isUrdu: Boolean = false
    ): List<File> {
        outputDir.mkdirs()
        val safeBase = projectTitle.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifEmpty { "AbbasiDataReport" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(Date())
        val prefix = "${safeBase}_$stamp"
        val created = mutableListOf<File>()

        if (DesktopExportFormat.CSV in options.formats) {
            val csvFile = File(outputDir, "${prefix}_Cleaned.csv")
            CsvParser.writeToFile(csvFile, output.afterFrame)
            created.add(csvFile)
        }
        if (DesktopExportFormat.EXCEL in options.formats) {
            val xlsxFile = File(outputDir, "${prefix}_Executive.xlsx")
            writeExecutiveWorkbook(xlsxFile, projectTitle, output, options)
            created.add(xlsxFile)
        }
        if (DesktopExportFormat.PDF in options.formats) {
            val pdfFile = File(outputDir, "${prefix}_FullData.pdf")
            StreamingPdfDataWriter.writeFullTablePdf(
                outputFile = pdfFile,
                frame = output.afterFrame,
                reportTitle = projectTitle,
                brandingLine = "Abbasi Data Studio — Desktop Edition",
                headerBgHex = options.template.headerBgHex,
                accentHex = options.template.primaryHex
            )
            created.add(pdfFile)
        }
        if (DesktopExportFormat.WORD in options.formats) {
            val docxFile = File(outputDir, "${prefix}_Report.docx")
            writeDocxReport(docxFile, projectTitle, output, options)
            created.add(docxFile)
        }
        if (DesktopExportFormat.HTML in options.formats) {
            val htmlFile = File(outputDir, "${prefix}_Dashboard.html")
            writeHtmlDashboardReport(htmlFile, projectTitle, output, options, isUrdu)
            created.add(htmlFile)
        }
        return created
    }

    fun buildPivotSummaryFrame(frame: DataFrame): DataFrame? {
        if (frame.columns.size < 2 || frame.rows.size < 3) return null
        val sample = frame.rows.take(400)
        val catIdx = frame.columns.indices.firstOrNull { cIdx ->
            val colName = frame.columns[cIdx]
            val vals = sample.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf(String::isNotEmpty) }
            if (vals.isEmpty() || ValueParsers.isIdentifierColumn(colName, vals)) return@firstOrNull false
            val numericCount = vals.count { ValueParsers.parseNumber(it) != null }
            val uniqueCount = vals.toSet().size
            numericCount < vals.size * 0.4 && uniqueCount in 2..80 && uniqueCount <= (vals.size * 0.85).toInt().coerceAtLeast(2)
        } ?: return null

        val numericCandidates = frame.columns.indices.filter { cIdx ->
            if (cIdx == catIdx) return@filter false
            val colName = frame.columns[cIdx]
            val vals = sample.mapNotNull { it.getOrNull(cIdx)?.trim()?.takeIf(String::isNotEmpty) }
            vals.isNotEmpty() && !ValueParsers.isIdentifierColumn(colName, vals) &&
                vals.count { ValueParsers.parseNumber(it) != null } >= vals.size * 0.65
        }
        val numIdx = numericCandidates.firstOrNull { !ValueParsers.isNonSummableColumn(frame.columns[it]) }
            ?: numericCandidates.firstOrNull() ?: return null

        val grouped = linkedMapOf<String, Pair<Int, Double>>()
        var grandTotal = 0.0
        for (row in frame.rows) {
            val key = row.getOrNull(catIdx)?.trim()?.takeIf(String::isNotEmpty) ?: "Other"
            val v = ValueParsers.parseNumber(row.getOrNull(numIdx).orEmpty()) ?: continue
            val prev = grouped[key] ?: (0 to 0.0)
            grouped[key] = (prev.first + 1) to (prev.second + v)
            grandTotal += v
        }
        if (grouped.size < 2 || grandTotal == 0.0) return null

        val sortedAll = grouped.entries.sortedByDescending { it.value.second }
        val display = if (sortedAll.size > 25) {
            val top = sortedAll.take(24).map { it.key to it.value }.toMutableList()
            val rest = sortedAll.drop(24)
            val otherCnt = rest.sumOf { it.value.first }
            val otherSum = rest.sumOf { it.value.second }
            val idx = top.indexOfFirst { it.first.equals("Other", ignoreCase = true) }
            if (idx >= 0) {
                val cur = top[idx]
                top[idx] = cur.first to ((cur.second.first + otherCnt) to (cur.second.second + otherSum))
            } else top.add("Other" to (otherCnt to otherSum))
            top
        } else sortedAll.map { it.key to it.value }

        val numCol = frame.columns[numIdx]
        return DataFrame(
            columns = listOf(frame.columns[catIdx], "Records", "Total $numCol", "Avg $numCol", "Share %"),
            rows = display.map { (cat, pair) ->
                val (cnt, sum) = pair
                val avg = sum / cnt.coerceAtLeast(1)
                val share = (sum / grandTotal) * 100.0
                listOf(
                    cat,
                    cnt.toString(),
                    ValueParsers.formatPlainNumber(sum, 6),
                    ValueParsers.formatPlainNumber(avg, 6),
                    "${ValueParsers.formatPlainNumber(share, 2)}%"
                )
            },
            sheetName = "$numCol by ${frame.columns[catIdx]}"
        )
    }

    private fun writeExecutiveWorkbook(file: File, title: String, output: PipelineOutput, options: DesktopExportOptions) {
        data class SheetSpec(val name: String, val frame: DataFrame, val addTotals: Boolean = false)
        val sheets = mutableListOf<SheetSpec>()

        if (options.includeSummary) {
            val summaryRows = buildList {
                add(listOf("Report Title", title))
                add(listOf("Rows Analyzed", output.afterFrame.rowCount.toString()))
                add(listOf("Columns", output.afterFrame.colCount.toString()))
                output.analysis?.let { a ->
                    add(listOf("Detected Domain", a.domain))
                    if (a.bestPerformer.isNotBlank()) add(listOf("Top Performer", a.bestPerformer))
                    if (a.trendDirection.isNotBlank()) add(listOf("Trend Direction", a.trendDirection))
                }
                output.dashboard?.kpis?.forEach { k -> add(listOf("KPI: ${k.title}", k.value)) }
                output.accuracyReport?.let { rep ->
                    add(listOf("Accuracy Audit", if (rep.allPassed) "PASSED (${rep.checks.count { it.passed }}/${rep.checks.size})" else "ATTENTION NEEDED"))
                }
            }
            sheets.add(SheetSpec("Executive Summary", DataFrame(listOf("Metric", "Value"), summaryRows, "Executive Summary")))
        }
        if (options.includeData) {
            sheets.add(SheetSpec("Cleaned Data", output.afterFrame, addTotals = output.afterFrame.rowCount in 2..300_000))
        }
        if (options.includePivot) {
            buildPivotSummaryFrame(output.afterFrame)?.let { pivot ->
                sheets.add(SheetSpec("Pivot Summary", pivot, addTotals = true))
            }
        }
        if (options.includeStats && output.stats.isNotEmpty()) {
            val statsDf = DataFrame(
                listOf("Column", "Count", "Sum", "Mean", "Median", "Min", "Max", "Std Dev"),
                output.stats.map { s ->
                    val nonSummable = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
                    listOf(
                        s.column,
                        s.count.toString(),
                        if (nonSummable) "—" else ValueParsers.formatPlainNumber(s.sum, 6),
                        ValueParsers.formatPlainNumber(s.mean, 6),
                        ValueParsers.formatPlainNumber(s.median, 6),
                        ValueParsers.formatPlainNumber(s.min, 6),
                        ValueParsers.formatPlainNumber(s.max, 6),
                        ValueParsers.formatPlainNumber(s.stdDev, 6)
                    )
                },
                "Statistics"
            )
            sheets.add(SheetSpec("Statistics", statsDf))
        }
        val activeChanges = output.changes.filter { !it.reverted }
        if (options.includeChangeLog && activeChanges.isNotEmpty()) {
            val chDf = DataFrame(
                listOf("Stage", "Type", "Description"),
                activeChanges.map { listOf(it.worker.name, it.type, it.descriptionEn) },
                "Change Log"
            )
            sheets.add(SheetSpec("Change Log", chDf))
        }
        if (sheets.isEmpty()) sheets.add(SheetSpec("Cleaned Data", output.afterFrame, addTotals = output.afterFrame.rowCount in 2..300_000))

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun putXml(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val overrides = sheets.indices.joinToString("") { i ->
                """<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            putXml("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>$overrides</Types>""")
            putXml("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            val sheetTags = sheets.mapIndexed { i, s -> """<sheet name="${xmlEscape(s.name.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("")
            putXml("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>$sheetTags</sheets></workbook>""")
            val rels = sheets.indices.joinToString("") { i -> """<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>""" }
            putXml("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            putXml("xl/styles.xml", stylesXml())
            sheets.forEachIndexed { idx, spec ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet${idx + 1}.xml"))
                val bw = BufferedWriter(OutputStreamWriter(zip, Charsets.UTF_8), 64 * 1024)
                writeSheetXml(bw, spec.frame, spec.addTotals)
                bw.flush()
                zip.closeEntry()
            }
        }
    }

    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="4">
    <numFmt numFmtId="164" formatCode="#,##0"/>
    <numFmt numFmtId="165" formatCode="#,##0.00"/>
    <numFmt numFmtId="166" formatCode="&quot;$&quot;#,##0.00"/>
    <numFmt numFmtId="167" formatCode="0.0%"/>
  </numFmts>
  <fonts count="4">
    <font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF1B365D"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1F4E79"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF4F7FA"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE8EEF5"/></patternFill></fill>
  </fills>
  <borders count="3">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border><left style="thin"><color rgb="FFD9E2EC"/></left><right style="thin"><color rgb="FFD9E2EC"/></right><top style="thin"><color rgb="FFD9E2EC"/></top><bottom style="thin"><color rgb="FFD9E2EC"/></bottom><diagonal/></border>
    <border><left style="thin"><color rgb="FF1B365D"/></left><right style="thin"><color rgb="FF1B365D"/></right><top style="thin"><color rgb="FF1B365D"/></top><bottom style="double"><color rgb="FF1B365D"/></bottom><diagonal/></border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="15">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="167" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="4" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="164" fontId="2" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="2" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="166" fontId="2" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="167" fontId="2" fillId="4" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun writeSheetXml(out: BufferedWriter, frame: DataFrame, addTotals: Boolean) {
        val colCount = frame.columns.size.coerceAtLeast(1)
        val colLetters = Array(colCount) { colIndexToLetters(it) }
        val sample = frame.rows.take(300)
        val kinds = Array(frame.columns.size) { c -> detectColFormat(frame.columns[c], sample, c) }
        val widths = DoubleArray(frame.columns.size) { c ->
            val maxLen = sample.maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 0
            (maxOf(frame.columns[c].length, maxLen.coerceAtMost(42)) + 4.0).coerceIn(12.0, 44.0)
        }
        out.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        out.write("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        if (frame.columns.isNotEmpty()) {
            out.write("<cols>")
            for (c in frame.columns.indices) {
                out.write("""<col min="${c + 1}" max="${c + 1}" width="${String.format(Locale.ROOT, "%.1f", widths[c])}" customWidth="1"/>""")
            }
            out.write("</cols>")
        }
        out.write("<sheetData>")
        if (frame.columns.isNotEmpty()) {
            out.write("""<row r="1" ht="26" customHeight="1">""")
            for (c in frame.columns.indices) {
                out.write("""<c r="${colLetters[c]}1" s="1" t="inlineStr"><is><t>${xmlEscape(frame.columns[c])}</t></is></c>""")
            }
            out.write("</row>")
        }
        val colSums = DoubleArray(frame.columns.size)
        val colNumCnt = IntArray(frame.columns.size)
        val colNonEmptyCnt = IntArray(frame.columns.size)
        val commaRegex = Regex("""^-?\$?\s*\d{1,3}(?:,\d{3})*(?:\.\d+)?$""")
        for (r in frame.rows.indices) {
            val row = frame.rows[r]
            val excelRow = r + 2
            val zebra = r % 2 == 1
            out.write("""<row r="$excelRow">""")
            for (c in frame.columns.indices) {
                val raw = row.getOrNull(c)?.trim().orEmpty()
                if (raw.isEmpty()) continue
                colNonEmptyCnt[c]++
                val kind = kinds[c]
                val parsedPct = if (kind == ColFormatKind.PERCENT && raw.endsWith("%")) {
                    raw.removeSuffix("%").trim().replace(",", "").toDoubleOrNull()?.div(100.0)
                } else null
                val leadingZeroCode = ValueParsers.hasLeadingZeroCode(raw)
                val cleanNum = raw.replace(",", "").removePrefix("$").trim()
                val directNum = if (parsedPct == null && !leadingZeroCode) raw.toDoubleOrNull() else null
                val commaNum = if (directNum == null && parsedPct == null && !leadingZeroCode && kind != ColFormatKind.TEXT && commaRegex.matches(raw)) cleanNum.toDoubleOrNull() else null
                val num = parsedPct ?: directNum ?: commaNum
                if (num != null && num.isFinite() && (kind != ColFormatKind.TEXT || directNum != null)) {
                    colSums[c] += num
                    colNumCnt[c]++
                    val sId = when (kind) {
                        ColFormatKind.INTEGER -> 4
                        ColFormatKind.DECIMAL -> 5
                        ColFormatKind.CURRENCY -> 6
                        ColFormatKind.PERCENT -> 7
                        ColFormatKind.PLAIN_INT -> 8
                        ColFormatKind.TEXT -> if (num % 1.0 == 0.0 && !raw.contains('.')) 4 else 5
                    }
                    val txt = if (parsedPct != null || commaNum != null) ValueParsers.formatPlainNumber(num, 8) else raw
                    out.write("""<c r="${colLetters[c]}$excelRow" s="$sId"><v>$txt</v></c>""")
                } else {
                    val sId = if (zebra) 3 else 2
                    out.write("""<c r="${colLetters[c]}$excelRow" s="$sId" t="inlineStr"><is><t>${xmlEscape(raw)}</t></is></c>""")
                }
            }
            out.write("</row>")
        }
        val numCols = kinds.indices.filter { kinds[it] == ColFormatKind.INTEGER || kinds[it] == ColFormatKind.DECIMAL || kinds[it] == ColFormatKind.CURRENCY || kinds[it] == ColFormatKind.PERCENT }
        if (addTotals && frame.rows.size >= 2 && numCols.isNotEmpty()) {
            val totRow = frame.rows.size + 2
            val endRow = frame.rows.size + 1
            out.write("""<row r="$totRow" ht="22" customHeight="1">""")
            for (c in frame.columns.indices) {
                val letter = colLetters[c]
                val name = frame.columns[c]
                val lower = name.trim().lowercase(Locale.ROOT)
                val kind = kinds[c]
                val isIdOrYear = ValueParsers.isIdentifierColumn(name) || kind == ColFormatKind.PLAIN_INT || lower in setOf("year", "سال")
                val isNonSum = ValueParsers.isNonSummableColumn(name, if (kind == ColFormatKind.CURRENCY) ColumnType.CURRENCY else ColumnType.NUMBER)
                val isShare = kind == ColFormatKind.PERCENT && listOf("share", "weight", "allocation").any { lower.contains(it) }
                val sumV = ValueParsers.formatPlainNumber(colSums[c], 8)
                val avgV = ValueParsers.formatPlainNumber(if (colNumCnt[c] > 0) colSums[c] / colNumCnt[c] else 0.0, 8)
                val cntV = colNonEmptyCnt[c].toString()
                when {
                    c == 0 && kind == ColFormatKind.TEXT -> out.write("""<c r="${letter}$totRow" s="9" t="inlineStr"><is><t>TOTAL / AVG</t></is></c>""")
                    isIdOrYear -> out.write("""<c r="${letter}$totRow" s="9"><f>COUNTA(${letter}2:${letter}$endRow)</f><v>$cntV</v></c>""")
                    isShare -> out.write("""<c r="${letter}$totRow" s="13"><f>SUM(${letter}2:${letter}$endRow)</f><v>$sumV</v></c>""")
                    kind == ColFormatKind.PERCENT -> out.write("""<c r="${letter}$totRow" s="13"><f>AVERAGE(${letter}2:${letter}$endRow)</f><v>$avgV</v></c>""")
                    isNonSum && kind == ColFormatKind.CURRENCY -> out.write("""<c r="${letter}$totRow" s="12"><f>AVERAGE(${letter}2:${letter}$endRow)</f><v>$avgV</v></c>""")
                    isNonSum -> out.write("""<c r="${letter}$totRow" s="11"><f>AVERAGE(${letter}2:${letter}$endRow)</f><v>$avgV</v></c>""")
                    kind == ColFormatKind.CURRENCY -> out.write("""<c r="${letter}$totRow" s="12"><f>SUM(${letter}2:${letter}$endRow)</f><v>$sumV</v></c>""")
                    kind == ColFormatKind.DECIMAL -> out.write("""<c r="${letter}$totRow" s="11"><f>SUM(${letter}2:${letter}$endRow)</f><v>$sumV</v></c>""")
                    kind == ColFormatKind.INTEGER -> out.write("""<c r="${letter}$totRow" s="10"><f>SUM(${letter}2:${letter}$endRow)</f><v>$sumV</v></c>""")
                    else -> out.write("""<c r="${letter}$totRow" s="9"><f>COUNTA(${letter}2:${letter}$endRow)</f><v>$cntV</v></c>""")
                }
            }
            out.write("</row>")
        }
        out.write("</sheetData>")
        if (frame.columns.isNotEmpty() && frame.rows.isNotEmpty()) {
            out.write("""<autoFilter ref="A1:${colLetters.last()}${frame.rows.size + 1}"/>""")
        }
        out.write("</worksheet>")
    }

    private fun detectColFormat(header: String, sampleRows: List<List<String>>, colIdx: Int): ColFormatKind {
        val h = header.lowercase(Locale.ROOT)
        val nonEmpty = sampleRows.mapNotNull { it.getOrNull(colIdx)?.trim()?.takeIf(String::isNotEmpty) }
        if (nonEmpty.isEmpty()) return ColFormatKind.TEXT
        if (nonEmpty.count { it.endsWith("%") && it.removeSuffix("%").trim().toDoubleOrNull() != null } >= nonEmpty.size * 0.6) return ColFormatKind.PERCENT
        val currPrefix = nonEmpty.count { ValueParsers.looksLikeCurrency(it) && ValueParsers.parseNumber(it) != null }
        if (ValueParsers.isIdentifierColumn(header, nonEmpty) && currPrefix < nonEmpty.size * 0.5) return ColFormatKind.TEXT
        if (nonEmpty.count { ValueParsers.parseNumber(it)?.isFinite() == true } < nonEmpty.size * 0.75) return ColFormatKind.TEXT
        if (listOf("year", "rank", "row", "سال").any { h == it || h.endsWith("_$it") || h.endsWith(" $it") }) return ColFormatKind.PLAIN_INT
        val currHdr = listOf("revenue", "sales", "price", "cost", "profit", "amount", "income", "budget", "salary", "usd", "pkr").any { h.contains(it) }
        if (currHdr || currPrefix >= nonEmpty.size * 0.5) return ColFormatKind.CURRENCY
        return if (nonEmpty.any { it.contains('.') }) ColFormatKind.DECIMAL else ColFormatKind.INTEGER
    }

    private fun writeDocxReport(file: File, title: String, output: PipelineOutput, options: DesktopExportOptions) {
        val sb = StringBuilder()
        sb.append("""<w:p><w:r><w:rPr><w:b/><w:sz val="32"/></w:rPr><w:t>${xmlEscape(title)}</w:t></w:r></w:p>""")
        sb.append("""<w:p><w:r><w:t>${xmlEscape("Generated by Abbasi Data Studio Desktop • ${output.afterFrame.rowCount} rows × ${output.afterFrame.colCount} columns")}</w:t></w:r></w:p>""")
        if (options.includeStats && output.stats.isNotEmpty()) {
            sb.append("""<w:p><w:r><w:rPr><w:b/><w:sz val="24"/></w:rPr><w:t>Statistical Summary</w:t></w:r></w:p>""")
            output.stats.forEach { s ->
                val nonSum = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
                val sumPart = if (nonSum) "Count ${s.count}" else "Sum ${ValueParsers.formatExact(s.sum)}"
                sb.append("""<w:p><w:r><w:t>${xmlEscape("• ${s.column}: $sumPart | Mean ${ValueParsers.formatExact(s.mean)} | Median ${ValueParsers.formatExact(s.median)} | Range ${ValueParsers.formatExact(s.min)}–${ValueParsers.formatExact(s.max)}")}</w:t></w:r></w:p>""")
            }
        }
        val activeChanges = output.changes.filter { !it.reverted }
        if (options.includeChangeLog && activeChanges.isNotEmpty()) {
            sb.append("""<w:p><w:r><w:rPr><w:b/><w:sz val="24"/></w:rPr><w:t>Verified Processing Log</w:t></w:r></w:p>""")
            activeChanges.forEach { ch ->
                sb.append("""<w:p><w:r><w:t>${xmlEscape("• [${ch.worker.name}] ${ch.descriptionEn}")}</w:t></w:r></w:p>""")
            }
        }
        if (options.includeData && output.afterFrame.columns.isNotEmpty()) {
            sb.append("""<w:p><w:r><w:rPr><w:b/><w:sz val="24"/></w:rPr><w:t>Analyzed Data (First ${minOf(output.afterFrame.rowCount, 500)} rows)</w:t></w:r></w:p>""")
            sb.append("<w:tbl><w:tr>")
            output.afterFrame.columns.forEach { col ->
                sb.append("""<w:tc><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>${xmlEscape(col)}</w:t></w:r></w:p></w:tc>""")
            }
            sb.append("</w:tr>")
            output.afterFrame.rows.take(500).forEach { r ->
                sb.append("<w:tr>")
                output.afterFrame.columns.indices.forEach { c ->
                    sb.append("""<w:tc><w:p><w:r><w:t>${xmlEscape(r.getOrNull(c).orEmpty())}</w:t></w:r></w:p></w:tc>""")
                }
                sb.append("</w:tr>")
            }
            sb.append("</w:tbl>")
        }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun put(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
            put("word/document.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$sb<w:sectPr/></w:body></w:document>""")
        }
    }

    private fun writeHtmlDashboardReport(
        file: File,
        title: String,
        output: PipelineOutput,
        options: DesktopExportOptions,
        isUrdu: Boolean
    ) {
        val snapshot = DashboardTemplateEngine.buildSnapshot(
            frame = output.afterFrame,
            analysis = output.analysis,
            stats = output.stats,
            charts = output.charts,
            qualityScoreOverride = ValueParsers.buildDataSummary(output.afterFrame).qualityScore,
            savedTemplateName = options.template.name,
            mlReport = output.mlReport
        )
        val tpl = snapshot.template
        val kpiHtml = snapshot.kpis.joinToString("") { k ->
            """<div class="kpi"><div class="klbl">${htmlEsc(k.title)}</div><div class="kval">${htmlEsc(k.value)}</div><div class="ksub">${htmlEsc(k.subtitle)}</div></div>"""
        }
        val statsRows = output.stats.joinToString("") { s ->
            val nonSum = ValueParsers.isIdentifierColumn(s.column) || ValueParsers.isNonSummableColumn(s.column)
            """<tr><td><b>${htmlEsc(s.column)}</b></td><td>${s.count}</td><td>${if (nonSum) "—" else htmlEsc(ValueParsers.formatExact(s.sum))}</td><td>${htmlEsc(ValueParsers.formatExact(s.mean))}</td><td>${htmlEsc(ValueParsers.formatExact(s.median))}</td><td>${htmlEsc(ValueParsers.formatExact(s.min))}</td><td>${htmlEsc(ValueParsers.formatExact(s.max))}</td></tr>"""
        }
        val dataHeader = output.afterFrame.columns.joinToString("") { "<th>${htmlEsc(it)}</th>" }
        val dataRows = output.afterFrame.rows.take(500).joinToString("") { r ->
            "<tr>" + output.afterFrame.columns.indices.joinToString("") { c -> "<td>${htmlEsc(r.getOrNull(c).orEmpty())}</td>" } + "</tr>"
        }
        val html = """<!DOCTYPE html><html lang="${if (isUrdu) "ur" else "en"}"><head><meta charset="utf-8"><title>${htmlEsc(title)}</title>
<style>body{font-family:'Segoe UI',system-ui,sans-serif;background:${tpl.canvasHex};color:${tpl.textPrimaryHex};margin:0;padding:28px}.wrap{max-width:1220px;margin:0 auto}.hero{background:${tpl.headerBgHex};color:${tpl.headerFgHex};padding:22px 26px;border-radius:14px;margin-bottom:20px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:14px;margin-bottom:20px}.kpi{background:${tpl.cardHex};border:1px solid ${tpl.cardBorderHex};border-radius:12px;padding:16px}.klbl{font-size:12px;color:${tpl.textSecondaryHex};text-transform:uppercase}.kval{font-size:26px;font-weight:700;margin:6px 0}.ksub{font-size:12px;color:${tpl.textSecondaryHex}}.card{background:${tpl.cardHex};border:1px solid ${tpl.cardBorderHex};border-radius:12px;padding:18px;margin-bottom:20px;overflow:auto}table{width:100%;border-collapse:collapse;font-size:13px}th{background:${tpl.primaryHex};color:#fff;text-align:left;padding:9px 10px}td{padding:8px 10px;border-bottom:1px solid ${tpl.cardBorderHex}}</style></head>
<body><div class="wrap"><div class="hero"><h1 style="margin:0 0 6px 0">${htmlEsc(title)}</h1><div>${output.afterFrame.rowCount} rows • ${output.afterFrame.colCount} columns • Quality Score ${snapshot.qualityScore}%</div></div>
<div class="grid">$kpiHtml</div>
${if (statsRows.isNotEmpty()) """<div class="card"><h3>Statistical Summary</h3><table><tr><th>Column</th><th>Count</th><th>Sum</th><th>Mean</th><th>Median</th><th>Min</th><th>Max</th></tr>$statsRows</table></div>""" else ""}
${if (options.includeData) """<div class="card"><h3>Analyzed Data Preview (Top ${minOf(output.afterFrame.rowCount, 500)} rows)</h3><table><tr>$dataHeader</tr>$dataRows</table></div>""" else ""}
</div></body></html>"""
        file.writeText(html, Charsets.UTF_8)
    }

    private fun newDocBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }.newDocumentBuilder()

    private fun colIndexToLetters(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.append(('A' + (i % 26)))
            i = (i / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun colLettersToIndex(letters: String): Int {
        var res = 0
        for (ch in letters) {
            if (ch in 'A'..'Z') res = res * 26 + (ch - 'A' + 1)
            else if (ch in 'a'..'z') res = res * 26 + (ch - 'a' + 1)
        }
        return (res - 1).coerceAtLeast(0)
    }

    private fun xmlEscape(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
    private fun htmlEsc(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
