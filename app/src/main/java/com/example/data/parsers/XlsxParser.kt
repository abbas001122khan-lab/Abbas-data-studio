package com.example.data.parsers

import android.util.Xml
import com.example.model.DataFrame
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedWriter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class XlsxSheetMeta(
    val name: String,
    val targetPath: String
)

enum class ExcelHeaderTheme(val argbHex: String) {
    NAVY("FF1F4E79"),
    TEAL("FF0F766E"),
    INDIGO("FF4F46E5"),
    CHARCOAL("FF252423")
}

data class StyledExcelSheet(
    val name: String,
    val frame: DataFrame,
    val headerTheme: ExcelHeaderTheme = ExcelHeaderTheme.NAVY,
    val titleBanner: String? = null,
    val subtitleBanner: String? = null,
    val enableAutoFilter: Boolean = true,
    val enableFreezeHeader: Boolean = true,
    val addTotalsRow: Boolean = false,
    val enableConditionalFormatting: Boolean = true,
    val landscapePrint: Boolean = true
)

private enum class ColFormatKind {
    TEXT, PLAIN_INT, INTEGER, DECIMAL, CURRENCY, PERCENT
}

object XlsxParser {

    fun listSheets(file: File): List<String> {
        val entries = readZipEntries(file)
        return parseSheetMetas(entries).map { it.name }.ifEmpty { listOf("Sheet1") }
    }

    fun parseSheet(file: File, requestedSheet: String? = null): DataFrame {
        val entries = readZipEntries(file)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheets = parseSheetMetas(entries)
        val chosen = if (!requestedSheet.isNullOrBlank()) {
            sheets.firstOrNull { it.name == requestedSheet } ?: sheets.firstOrNull()
        } else {
            sheets.firstOrNull()
        }

        val dateStyleIndices = entries["xl/styles.xml"]?.let { parseDateStyleIndices(it) } ?: emptySet()
        val sheetBytes = chosen?.let { entries[it.targetPath] }
            ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml") }?.value
            ?: return DataFrame.EMPTY

        val rowsGrid = parseWorksheetRows(sheetBytes, sharedStrings, dateStyleIndices)
            .filter { row -> row.any { it.isNotBlank() } }

        if (rowsGrid.isEmpty()) return DataFrame.EMPTY

        val maxCols = rowsGrid.maxOf { it.size }.coerceAtLeast(1)
        val headerRow = rowsGrid.first()
        val headers = (0 until maxCols).map { idx ->
            val h = headerRow.getOrNull(idx)?.trim().orEmpty()
            h.ifEmpty { "column_${idx + 1}" }
        }
        val dataRows = rowsGrid.drop(1).map { r ->
            (0 until maxCols).map { idx -> r.getOrNull(idx).orEmpty() }
        }
        return DataFrame(
            columns = headers,
            rows = dataRows,
            sheetName = chosen?.name ?: "Sheet1"
        )
    }

    /**
     * Backward-compatible workbook writer that now automatically applies executive Excel styling:
     * colored headers, borders, zebra rows, auto-fit column widths, freeze panes, auto-filter,
     * smart number/currency/percent formats, and print-ready layout.
     */
    fun writeWorkbook(outputFile: File, sheets: List<Pair<String, DataFrame>>) {
        val styled = sheets.mapIndexed { idx, (name, df) ->
            val theme = when (idx % 4) {
                0 -> ExcelHeaderTheme.NAVY
                1 -> ExcelHeaderTheme.TEAL
                2 -> ExcelHeaderTheme.CHARCOAL
                else -> ExcelHeaderTheme.INDIGO
            }
            StyledExcelSheet(
                name = name,
                frame = df,
                headerTheme = theme,
                enableAutoFilter = df.columns.isNotEmpty() && df.rowCount > 0,
                enableFreezeHeader = df.columns.isNotEmpty(),
                addTotalsRow = idx == 0 && df.rowCount in 2..300_000,
                enableConditionalFormatting = true
            )
        }
        writeExecutiveWorkbook(outputFile, styled)
    }

    /**
     * Writes an executive-formatted Microsoft Excel (.xlsx) workbook with:
     * - Optional merged Title & Subtitle banner rows
     * - Distinct theme-colored header bars (Navy, Teal, Indigo, Charcoal)
     * - Thin borders, alternating zebra row striping, vertical centering
     * - Auto-fit column widths sampled safely across large datasets (100k–200k rows)
     * - Smart currency/percent/integer/decimal Excel number formats
     * - Frozen header panes & Excel AutoFilter dropdowns
     * - Live Excel Totals formulas (=COUNTA / =SUM) with double-bottom accounting borders
     * - Conditional formatting (green highlights for positive/recommended, red for negative)
     * - Print-ready page margins & landscape fit-to-width setup
     */
    fun writeExecutiveWorkbook(outputFile: File, sheets: List<StyledExcelSheet>) {
        outputFile.parentFile?.mkdirs()
        val usedNames = mutableSetOf<String>()
        val safeSheets = sheets.ifEmpty {
            listOf(StyledExcelSheet("Data", DataFrame.EMPTY))
        }.mapIndexed { idx, spec ->
            val base = spec.name
                .replace(Regex("[\\\\/?*\\[\\]:]"), " ")
                .trim()
                .take(28)
                .ifEmpty { "Sheet${idx + 1}" }
            var unique = base
            var counter = 2
            while (!usedNames.add(unique.lowercase(Locale.ROOT))) {
                val suffix = " $counter"
                unique = base.take(31 - suffix.length) + suffix
                counter++
            }
            spec.copy(name = unique.take(31))
        }

        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            fun putXml(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            val contentTypeOverrides = safeSheets.indices.joinToString("") { i ->
                """<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            putXml(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  $contentTypeOverrides
</Types>"""
            )

            putXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            val sheetTags = safeSheets.mapIndexed { i, spec ->
                """<sheet name="${xmlEscape(spec.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
            }.joinToString("")
            putXml(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$sheetTags</sheets>
</workbook>"""
            )

            val sheetRels = safeSheets.indices.joinToString("") { i ->
                """<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>"""
            }
            val stylesRelId = safeSheets.size + 1
            putXml(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  $sheetRels
  <Relationship Id="rId$stylesRelId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            putXml("xl/styles.xml", buildExecutiveStylesXml())

            safeSheets.forEachIndexed { idx, spec ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet${idx + 1}.xml"))
                val writer = BufferedWriter(OutputStreamWriter(zip, Charsets.UTF_8), 64 * 1024)
                writeStyledSheetXml(writer, spec)
                writer.flush()
                zip.closeEntry()
            }
        }
    }

    /**
     * Style Index Map (cellXfs):
     *  0  = Default plain
     *  1  = Header NAVY (white bold on #1F4E79)
     *  2  = Header TEAL (white bold on #0F766E)
     *  3  = Header INDIGO (white bold on #4F46E5)
     *  4  = Header CHARCOAL (white bold on #252423)
     *  5  = Banner Title (14pt white bold on #1B365D, gold bottom border)
     *  6  = Banner Subtitle (10pt dark italic on #EEF2F7)
     *  7  = Data Text White
     *  8  = Data Text Zebra (#F4F7FA)
     *  9  = Data Integer White (#,##0, right)
     * 10  = Data Integer Zebra (#,##0, right)
     * 11  = Data Decimal White (#,##0.00, right)
     * 12  = Data Decimal Zebra (#,##0.00, right)
     * 13  = Data Currency White ($#,##0.00, right)
     * 14  = Data Currency Zebra ($#,##0.00, right)
     * 15  = Data Percent White (0.0%, right)
     * 16  = Data Percent Zebra (0.0%, right)
     * 17  = Totals Label (bold navy on #E8EEF5, thin top / double bottom)
     * 18  = Totals Integer (#,##0 bold navy)
     * 19  = Totals Decimal (#,##0.00 bold navy)
     * 20  = Totals Currency ($#,##0.00 bold navy)
     * 21  = Totals Percent (0.0% bold navy)
     * 22  = Badge Green (RECOMMENDED / PASS / Strong)
     * 23  = Badge Red (Negative / Alert / Weak)
     * 24  = Data Text Bold White (Key / Label column on summary sheets)
     * 25  = Data Text Bold Zebra
     * 26  = Data Plain Integer White (0 without commas, e.g., Year / Rank)
     * 27  = Data Plain Integer Zebra (0 without commas)
     */
    private fun buildExecutiveStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="4">
    <numFmt numFmtId="164" formatCode="#,##0"/>
    <numFmt numFmtId="165" formatCode="#,##0.00"/>
    <numFmt numFmtId="166" formatCode="&quot;$&quot;#,##0.00"/>
    <numFmt numFmtId="167" formatCode="0.0%"/>
  </numFmts>
  <fonts count="7">
    <font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><i/><sz val="10"/><color rgb="FF475569"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF137333"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF1B365D"/><name val="Calibri"/></font>
  </fonts>
  <fills count="11">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1F4E79"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F766E"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF4F46E5"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF252423"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1B365D"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFEEF2F7"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF4F7FA"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE8EEF5"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE6F4EA"/></patternFill></fill>
  </fills>
  <borders count="4">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFD9E2EC"/></left>
      <right style="thin"><color rgb="FFD9E2EC"/></right>
      <top style="thin"><color rgb="FFD9E2EC"/></top>
      <bottom style="thin"><color rgb="FFD9E2EC"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left style="thin"><color rgb="FF1B365D"/></left>
      <right style="thin"><color rgb="FF1B365D"/></right>
      <top style="thin"><color rgb="FF1B365D"/></top>
      <bottom style="double"><color rgb="FF1B365D"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left/><right/><top/>
      <bottom style="medium"><color rgb="FFF2C811"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="28">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="3" fillId="6" borderId="3" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="166" fontId="0" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="167" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="167" fontId="0" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="6" fillId="9" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="164" fontId="6" fillId="9" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="165" fontId="6" fillId="9" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="166" fontId="6" fillId="9" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="167" fontId="6" fillId="9" borderId="2" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="5" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="1" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="1" fontId="0" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
  </cellXfs>
  <dxfs count="2">
    <dxf>
      <font><b/><color rgb="FFC5221F"/></font>
      <fill><patternFill patternType="solid"><bgColor rgb="FFFCE8E6"/></patternFill></fill>
    </dxf>
    <dxf>
      <font><b/><color rgb="FF137333"/></font>
      <fill><patternFill patternType="solid"><bgColor rgb="FFE6F4EA"/></patternFill></fill>
    </dxf>
  </dxfs>
</styleSheet>"""

    private fun writeStyledSheetXml(out: BufferedWriter, spec: StyledExcelSheet) {
        val frame = spec.frame
        val colCount = frame.columns.size.coerceAtLeast(1)
        val colLetters = Array(colCount) { cIdx -> colIndexToLetters(cIdx) }
        val lastColLetter = colLetters.last()

        val hasTitle = !spec.titleBanner.isNullOrBlank()
        val hasSubtitle = hasTitle && !spec.subtitleBanner.isNullOrBlank()
        val headerRowNum = 1 + (if (hasTitle) 1 else 0) + (if (hasSubtitle) 1 else 0)
        val dataStartRowNum = headerRowNum + 1
        val dataEndRowNum = if (frame.rows.isNotEmpty()) dataStartRowNum + frame.rows.size - 1 else headerRowNum
        val headerStyleId = when (spec.headerTheme) {
            ExcelHeaderTheme.NAVY -> 1
            ExcelHeaderTheme.TEAL -> 2
            ExcelHeaderTheme.INDIGO -> 3
            ExcelHeaderTheme.CHARCOAL -> 4
        }

        // Detect column number formats and auto-fit column widths using safe sample (max 300 rows)
        val sampleRows = frame.rows.take(300)
        val colFormats = Array(frame.columns.size) { cIdx ->
            detectColumnFormat(frame.columns[cIdx], sampleRows, cIdx)
        }
        val colWidths = DoubleArray(frame.columns.size) { cIdx ->
            val headerLen = frame.columns[cIdx].length
            val maxDataLen = sampleRows.maxOfOrNull { r ->
                r.getOrNull(cIdx)?.length ?: 0
            } ?: 0
            val ideal = maxOf(headerLen, maxDataLen.coerceAtMost(42)) + 4.0
            ideal.coerceIn(12.0, 44.0)
        }

        out.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        out.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // 1. sheetViews (freeze panes on header row)
        if (spec.enableFreezeHeader && frame.columns.isNotEmpty()) {
            val topLeft = "A${headerRowNum + 1}"
            out.write("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="$headerRowNum" topLeftCell="$topLeft" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        } else {
            out.write("""<sheetViews><sheetView workbookViewId="0"/></sheetViews>""")
        }

        // 2. sheetFormatPr
        out.write("""<sheetFormatPr defaultRowHeight="19"/>""")

        // 3. cols (auto-fit widths)
        if (frame.columns.isNotEmpty()) {
            out.write("<cols>")
            for (cIdx in frame.columns.indices) {
                val w = String.format(Locale.ROOT, "%.1f", colWidths[cIdx])
                out.write("""<col min="${cIdx + 1}" max="${cIdx + 1}" width="$w" customWidth="1"/>""")
            }
            out.write("</cols>")
        }

        // 4. sheetData
        out.write("<sheetData>")

        // Optional Title Banner row
        if (hasTitle) {
            out.write("""<row r="1" ht="30" customHeight="1">""")
            out.write("""<c r="A1" s="5" t="inlineStr"><is><t>${xmlEscape(spec.titleBanner.orEmpty())}</t></is></c>""")
            for (cIdx in 1 until colCount) {
                out.write("""<c r="${colLetters[cIdx]}1" s="5"/>""")
            }
            out.write("</row>")
        }

        // Optional Subtitle Banner row
        if (hasSubtitle) {
            out.write("""<row r="2" ht="20" customHeight="1">""")
            out.write("""<c r="A2" s="6" t="inlineStr"><is><t>${xmlEscape(spec.subtitleBanner.orEmpty())}</t></is></c>""")
            for (cIdx in 1 until colCount) {
                out.write("""<c r="${colLetters[cIdx]}2" s="6"/>""")
            }
            out.write("</row>")
        }

        // Styled Header row
        if (frame.columns.isNotEmpty()) {
            out.write("""<row r="$headerRowNum" ht="26" customHeight="1">""")
            for (cIdx in frame.columns.indices) {
                out.write("""<c r="${colLetters[cIdx]}$headerRowNum" s="$headerStyleId" t="inlineStr"><is><t>""")
                out.write(xmlEscape(frame.columns[cIdx]))
                out.write("""</t></is></c>""")
            }
            out.write("</row>")
        }

        // Data rows with zebra striping, smart number formats, and highlight badges
        val isCompactSheet = frame.rows.size <= 500
        val colSums = DoubleArray(frame.columns.size)
        val colNumCounts = IntArray(frame.columns.size)
        val colNonEmptyCounts = IntArray(frame.columns.size)
        val commaNumRegex = Regex("""^-?\$?\s*\d{1,3}(?:,\d{3})*(?:\.\d+)?$""")

        for (rIdx in frame.rows.indices) {
            val row = frame.rows[rIdx]
            val excelRow = dataStartRowNum + rIdx
            val isZebra = rIdx % 2 == 1
            out.write("""<row r="$excelRow">""")
            for (cIdx in frame.columns.indices) {
                val raw = if (cIdx < row.size) row[cIdx].trim() else ""
                val kind = colFormats[cIdx]

                // Write empty cells with border/zebra style only on compact sheets to keep 100k+ files lean
                if (raw.isEmpty()) {
                    if (isCompactSheet) {
                        val sId = if (isZebra) 8 else 7
                        out.write("""<c r="${colLetters[cIdx]}$excelRow" s="$sId"/>""")
                    }
                    continue
                }
                colNonEmptyCounts[cIdx]++

                // Detect numeric value cleanly without corrupting leading-zero ID codes ("00123")
                val parsedPct = if (kind == ColFormatKind.PERCENT && raw.endsWith("%")) {
                    raw.removeSuffix("%").trim().replace(",", "").toDoubleOrNull()?.div(100.0)
                } else null
                val hasLeadingCodeZero = com.example.workers.ValueParsers.hasLeadingZeroCode(raw)
                val cleanNumStr = raw.replace(",", "").removePrefix("$").trim()
                val directNum = if (parsedPct == null && !hasLeadingCodeZero) {
                    raw.toDoubleOrNull()
                } else null
                val commaOrCurrNum = if (directNum == null && parsedPct == null && !hasLeadingCodeZero &&
                    kind != ColFormatKind.TEXT && commaNumRegex.matches(raw)
                ) {
                    cleanNumStr.toDoubleOrNull()
                } else null

                val numericVal = parsedPct ?: directNum ?: commaOrCurrNum

                if (numericVal != null && numericVal.isFinite() && (kind != ColFormatKind.TEXT || directNum != null)) {
                    colSums[cIdx] += numericVal
                    colNumCounts[cIdx]++
                    val styleId = when (kind) {
                        ColFormatKind.PLAIN_INT -> if (isZebra) 27 else 26
                        ColFormatKind.INTEGER -> if (isZebra) 10 else 9
                        ColFormatKind.DECIMAL -> if (isZebra) 12 else 11
                        ColFormatKind.CURRENCY -> if (isZebra) 14 else 13
                        ColFormatKind.PERCENT -> if (isZebra) 16 else 15
                        ColFormatKind.TEXT -> {
                            val isIntLike = numericVal % 1.0 == 0.0 && !raw.contains('.')
                            if (isIntLike) (if (isZebra) 10 else 9) else (if (isZebra) 12 else 11)
                        }
                    }
                    val numText = if (parsedPct != null || commaOrCurrNum != null) {
                        com.example.workers.ValueParsers.formatPlainNumber(numericVal, maxDecimals = 8)
                    } else raw
                    out.write("""<c r="${colLetters[cIdx]}$excelRow" s="$styleId"><v>$numText</v></c>""")
                } else {
                    val upper = raw.trim().uppercase(Locale.ROOT)
                    val isHighlightBadge = upper == "RECOMMENDED" || upper == "BEST MODEL" || upper == "PASS" || upper == "STRONG" || upper == "COMPLETED"
                    val styleId = when {
                        isHighlightBadge -> 22
                        isCompactSheet && cIdx == 0 && frame.columns.size <= 4 -> if (isZebra) 25 else 24
                        else -> if (isZebra) 8 else 7
                    }
                    out.write("""<c r="${colLetters[cIdx]}$excelRow" s="$styleId" t="inlineStr"><is><t>""")
                    out.write(xmlEscape(raw))
                    out.write("""</t></is></c>""")
                }
            }
            out.write("</row>")
        }

        // Optional Live Excel Totals Row with real =SUM / =AVERAGE / =COUNTA formulas + cached <v> values
        val numericColIndices = colFormats.indices.filter {
            colFormats[it] == ColFormatKind.INTEGER ||
                colFormats[it] == ColFormatKind.DECIMAL ||
                colFormats[it] == ColFormatKind.CURRENCY ||
                colFormats[it] == ColFormatKind.PERCENT
        }
        val showTotals = spec.addTotalsRow && frame.rows.size >= 2 && numericColIndices.isNotEmpty()
        if (showTotals) {
            val totalsRowNum = dataEndRowNum + 1
            out.write("""<row r="$totalsRowNum" ht="23" customHeight="1">""")
            for (cIdx in frame.columns.indices) {
                val letter = colLetters[cIdx]
                val colName = frame.columns[cIdx]
                val kind = colFormats[cIdx]
                val lowerName = colName.trim().lowercase(Locale.ROOT)
                val isIdOrYear = com.example.workers.ValueParsers.isIdentifierColumn(colName) ||
                    kind == ColFormatKind.PLAIN_INT ||
                    lowerName in setOf("year", "سال")
                val isNonSummable = com.example.workers.ValueParsers.isNonSummableColumn(
                    colName,
                    when (kind) {
                        ColFormatKind.CURRENCY -> com.example.model.ColumnType.CURRENCY
                        ColFormatKind.PLAIN_INT, ColFormatKind.INTEGER, ColFormatKind.DECIMAL, ColFormatKind.PERCENT -> com.example.model.ColumnType.NUMBER
                        ColFormatKind.TEXT -> com.example.model.ColumnType.TEXT
                    }
                )
                val isSharePercent = kind == ColFormatKind.PERCENT &&
                    listOf("share", "weight", "allocation").any { lowerName.contains(it) }
                val sumCached = com.example.workers.ValueParsers.formatPlainNumber(colSums[cIdx], maxDecimals = 8)
                val avgCached = com.example.workers.ValueParsers.formatPlainNumber(
                    if (colNumCounts[cIdx] > 0) colSums[cIdx] / colNumCounts[cIdx] else 0.0,
                    maxDecimals = 8
                )
                val countCached = colNonEmptyCounts[cIdx].toString()

                when {
                    cIdx == 0 && kind == ColFormatKind.TEXT -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="17" t="inlineStr"><is><t>TOTAL / AVG</t></is></c>""")
                    }
                    isIdOrYear -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="17"><f>COUNTA(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$countCached</v></c>""")
                    }
                    isSharePercent -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="21"><f>SUM(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$sumCached</v></c>""")
                    }
                    kind == ColFormatKind.PERCENT -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="21"><f>AVERAGE(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$avgCached</v></c>""")
                    }
                    isNonSummable && kind == ColFormatKind.CURRENCY -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="20"><f>AVERAGE(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$avgCached</v></c>""")
                    }
                    isNonSummable && (kind == ColFormatKind.DECIMAL || kind == ColFormatKind.INTEGER) -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="19"><f>AVERAGE(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$avgCached</v></c>""")
                    }
                    kind == ColFormatKind.CURRENCY -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="20"><f>SUM(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$sumCached</v></c>""")
                    }
                    kind == ColFormatKind.DECIMAL -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="19"><f>SUM(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$sumCached</v></c>""")
                    }
                    kind == ColFormatKind.INTEGER -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="18"><f>SUM(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$sumCached</v></c>""")
                    }
                    else -> {
                        out.write("""<c r="${letter}$totalsRowNum" s="17"><f>COUNTA(${letter}$dataStartRowNum:${letter}$dataEndRowNum)</f><v>$countCached</v></c>""")
                    }
                }
            }
            out.write("</row>")
        }

        out.write("</sheetData>")

        // 5. autoFilter
        if (spec.enableAutoFilter && frame.columns.isNotEmpty() && frame.rows.isNotEmpty()) {
            out.write("""<autoFilter ref="A$headerRowNum:${lastColLetter}$dataEndRowNum"/>""")
        }

        // 6. mergeCells (for banner rows)
        if (hasTitle || hasSubtitle) {
            val mergeCount = (if (hasTitle) 1 else 0) + (if (hasSubtitle) 1 else 0)
            if (colCount > 1) {
                out.write("""<mergeCells count="$mergeCount">""")
                if (hasTitle) out.write("""<mergeCell ref="A1:${lastColLetter}1"/>""")
                if (hasSubtitle) out.write("""<mergeCell ref="A2:${lastColLetter}2"/>""")
                out.write("</mergeCells>")
            }
        }

        // 7. conditionalFormatting (highlight negative numbers red on numeric columns)
        if (spec.enableConditionalFormatting && frame.rows.isNotEmpty() && numericColIndices.isNotEmpty()) {
            val cfTargetCols = numericColIndices.take(6)
            for (cIdx in cfTargetCols) {
                val letter = colLetters[cIdx]
                val sqref = "$letter$dataStartRowNum:$letter$dataEndRowNum"
                out.write(
                    """<conditionalFormatting sqref="$sqref"><cfRule type="cellIs" dxfId="0" priority="1" operator="lessThan"><formula>0</formula></cfRule></conditionalFormatting>"""
                )
            }
        }

        // 8. pageMargins & 9. pageSetup (print-ready)
        out.write("""<pageMargins left="0.5" right="0.5" top="0.6" bottom="0.6" header="0.3" footer="0.3"/>""")
        val orient = if (spec.landscapePrint) "landscape" else "portrait"
        out.write("""<pageSetup orientation="$orient" fitToWidth="1" fitToHeight="0"/>""")

        out.write("</worksheet>")
    }

    private fun detectColumnFormat(header: String, sampleRows: List<List<String>>, colIdx: Int): ColFormatKind {
        val h = header.lowercase(Locale.ROOT)
        val nonEmpty = sampleRows.mapNotNull { it.getOrNull(colIdx)?.trim()?.takeIf(String::isNotEmpty) }
        if (nonEmpty.isEmpty()) return ColFormatKind.TEXT

        val pctHeader = listOf("percent", "pct", "%", "rate", "share", "ratio", "r²", "accuracy", "score %").any { h.contains(it) }
        val pctCount = nonEmpty.count { it.endsWith("%") && it.removeSuffix("%").trim().toDoubleOrNull() != null }
        if (pctCount >= nonEmpty.size * 0.6) return ColFormatKind.PERCENT

        val currencyHeader = listOf("revenue", "sales", "price", "cost", "profit", "amount", "income", "budget", "salary", "spend", "usd", "pkr", "rs", "total ($)", "قیمت", "فروخت", "آمدنی", "منافع", "تنخواہ").any { h.contains(it) }
        val currPrefixCount = nonEmpty.count { com.example.workers.ValueParsers.looksLikeCurrency(it) && com.example.workers.ValueParsers.parseNumber(it) != null }

        if (com.example.workers.ValueParsers.isIdentifierColumn(header, nonEmpty) && currPrefixCount < nonEmpty.size * 0.5) {
            return ColFormatKind.TEXT
        }

        val numericCount = nonEmpty.count { s ->
            com.example.workers.ValueParsers.parseNumber(s)?.isFinite() == true
        }
        if (numericCount < nonEmpty.size * 0.75) return ColFormatKind.TEXT

        // Don't format years/ranks with thousands-separator commas or currency
        if (listOf("year", "rank", "row", "سال").any { h == it || h.endsWith("_$it") || h.endsWith(" $it") }) {
            return ColFormatKind.PLAIN_INT
        }
        if (currencyHeader || currPrefixCount >= nonEmpty.size * 0.5) return ColFormatKind.CURRENCY
        if (pctHeader && nonEmpty.all { (it.removeSuffix("%").trim().toDoubleOrNull() ?: 999.0) in 0.0..1.0 }) {
            return ColFormatKind.PERCENT
        }

        val hasDecimals = nonEmpty.any { it.contains('.') }
        return if (hasDecimals) ColFormatKind.DECIMAL else ColFormatKind.INTEGER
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

    private fun colLettersToIndex(letters: String): Int {
        var result = 0
        for (ch in letters) {
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                result = result * 26 + (ch - 'a' + 1)
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun readZipEntries(file: File): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    map[entry.name] = out.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return map
    }

    private fun parseSheetMetas(entries: Map<String, ByteArray>): List<XlsxSheetMeta> {
        val workbookBytes = entries["xl/workbook.xml"] ?: return emptyList()
        val relsMap = entries["xl/_rels/workbook.xml.rels"]?.let { parseRels(it) } ?: emptyMap()
        val result = mutableListOf<XlsxSheetMeta>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(workbookBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.endsWith("sheet")) {
                val name = parser.getAttributeValue(null, "name")
                val rId = parser.getAttributeValue(null, "r:id")
                val rawTarget = rId?.let { relsMap[it] }
                if (!name.isNullOrBlank()) {
                    val normalizedTarget = when {
                        rawTarget == null -> "xl/worksheets/sheet${result.size + 1}.xml"
                        rawTarget.startsWith("/") -> rawTarget.removePrefix("/")
                        rawTarget.startsWith("xl/") -> rawTarget
                        else -> "xl/$rawTarget"
                    }
                    result.add(XlsxSheetMeta(name, normalizedTarget))
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseRels(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.endsWith("Relationship")) {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (id != null && target != null) {
                    map[id] = target
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        var insideSi = false
        var insideT = false
        var insideRPh = false
        val sb = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "si") {
                        insideSi = true
                        insideRPh = false
                        sb.setLength(0)
                    } else if (tag == "rPh") {
                        insideRPh = true
                    } else if (tag == "t" && insideSi && !insideRPh) {
                        insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideSi && insideT && !insideRPh) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "t") insideT = false
                    else if (tag == "rPh") insideRPh = false
                    else if (tag == "si") {
                        insideSi = false
                        insideRPh = false
                        list.add(sb.toString())
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseDateStyleIndices(bytes: ByteArray): Set<Int> {
        val customDateFmtIds = mutableSetOf<Int>()
        val builtInDateFmtIds = setOf(14, 15, 16, 17, 18, 19, 20, 21, 22, 27, 30, 36, 45, 46, 47, 50, 57)
        val dateTokenRegex = Regex("(?:yy+|yyyy|dd+|mm+|m/d|d/m)")
        val dateStyleIndices = mutableSetOf<Int>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var inCellXfs = false
        var xfIdx = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfterLast(':')) {
                        "numFmt" -> {
                            val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                            val code = parser.getAttributeValue(null, "formatCode").orEmpty()
                                .replace(Regex("\"[^\"]*\""), "")
                                .replace(Regex("\\[[^\\]]*\\]"), "")
                                .lowercase(Locale.ROOT)
                            if (id != null && !code.contains('#') && !code.contains('0') && dateTokenRegex.containsMatchIn(code)) {
                                customDateFmtIds.add(id)
                            }
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIdx = 0
                        }
                        "xf" -> if (inCellXfs) {
                            val fmtId = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: -1
                            if (fmtId in builtInDateFmtIds || fmtId in customDateFmtIds) {
                                dateStyleIndices.add(xfIdx)
                            }
                            xfIdx++
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfterLast(':') == "cellXfs") inCellXfs = false
                }
            }
            event = parser.next()
        }
        return dateStyleIndices
    }

    private fun parseCellRef(ref: String): Pair<Int, Int>? {
        val letters = ref.takeWhile { it.isLetter() }
        val digits = ref.drop(letters.length).takeWhile { it.isDigit() }
        if (letters.isEmpty() || digits.isEmpty()) return null
        val r = digits.toIntOrNull() ?: return null
        return (r - 1) to colLettersToIndex(letters)
    }

    private fun parseWorksheetRows(
        bytes: ByteArray,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int> = emptySet()
    ): List<List<String>> {
        val rowsByExcelIdx = linkedMapOf<Int, MutableMap<Int, String>>()
        val mergeRanges = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

        var currentRowMap = mutableMapOf<Int, String>()
        var currentRowNum = 0
        var currentColIdx = 0
        var currentCellType = ""
        var currentStyleIdx = -1
        var inV = false
        var inIsT = false
        val valueBuilder = StringBuilder()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    when (tag) {
                        "row" -> {
                            currentRowMap = mutableMapOf()
                            currentRowNum = parser.getAttributeValue(null, "r")?.toIntOrNull()?.minus(1)
                                ?: (rowsByExcelIdx.keys.maxOrNull()?.plus(1) ?: 0)
                            currentColIdx = 0
                        }
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r")
                            currentColIdx = if (!ref.isNullOrBlank()) {
                                val letters = ref.takeWhile { it.isLetter() }
                                colLettersToIndex(letters)
                            } else {
                                currentColIdx
                            }
                            currentCellType = parser.getAttributeValue(null, "t").orEmpty()
                            currentStyleIdx = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: -1
                            valueBuilder.setLength(0)
                        }
                        "mergeCell" -> {
                            parser.getAttributeValue(null, "ref")?.takeIf { it.contains(':') }?.let {
                                mergeRanges.add(it)
                            }
                        }
                        "v" -> inV = true
                        "t" -> if (currentCellType == "inlineStr") inIsT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inV || inIsT) valueBuilder.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    when (tag) {
                        "v" -> inV = false
                        "t" -> inIsT = false
                        "c" -> {
                            val raw = valueBuilder.toString()
                            val decoded = when (currentCellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                "" -> {
                                    if (currentStyleIdx in dateStyleIndices) {
                                        com.example.workers.ValueParsers.parseDateToIso(raw, allowExcelSerial = true) ?: raw
                                    } else {
                                        raw
                                    }
                                }
                                else -> raw
                            }
                            currentRowMap[currentColIdx] = decoded
                            currentColIdx++
                        }
                        "row" -> {
                            if (currentRowMap.isNotEmpty()) {
                                rowsByExcelIdx[currentRowNum] = currentRowMap
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        // Propagate merged cell anchor value across small/medium merged spans (skip banner row 0 if spanning full sheet)
        for (range in mergeRanges) {
            val parts = range.split(':')
            if (parts.size != 2) continue
            val start = parseCellRef(parts[0]) ?: continue
            val end = parseCellRef(parts[1]) ?: continue
            val (r1, c1) = start
            val (r2, c2) = end
            if ((r2 - r1) > 200 || (c2 - c1) > 20) continue
            val anchorVal = rowsByExcelIdx[r1]?.get(c1).orEmpty()
            if (anchorVal.isBlank()) continue
            // Only fill down single-column vertical merges (grouped headers/categories) to avoid smearing title banners
            if (c1 == c2 && r2 > r1) {
                for (r in r1..r2) {
                    val rowMap = rowsByExcelIdx.getOrPut(r) { mutableMapOf() }
                    if (rowMap[c1].isNullOrBlank()) rowMap[c1] = anchorVal
                }
            }
        }

        return rowsByExcelIdx.entries.sortedBy { it.key }.map { (_, map) ->
            val maxIdx = map.keys.maxOrNull() ?: 0
            (0..maxIdx).map { map[it].orEmpty() }
        }
    }

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
