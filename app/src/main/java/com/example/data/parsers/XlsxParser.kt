package com.example.data.parsers

import android.util.Xml
import com.example.model.DataFrame
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class XlsxSheetMeta(
    val name: String,
    val targetPath: String
)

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

        val sheetBytes = chosen?.let { entries[it.targetPath] }
            ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") && it.key.endsWith(".xml") }?.value
            ?: return DataFrame.EMPTY

        val rowsGrid = parseWorksheetRows(sheetBytes, sharedStrings)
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

    fun writeWorkbook(outputFile: File, sheets: List<Pair<String, DataFrame>>) {
        outputFile.parentFile?.mkdirs()
        val safeSheets = sheets.ifEmpty { listOf("Data" to DataFrame.EMPTY) }
            .mapIndexed { idx, pair ->
                val cleanName = pair.first
                    .replace(Regex("[\\\\/?*\\[\\]:]"), " ")
                    .trim()
                    .take(31)
                    .ifEmpty { "Sheet${idx + 1}" }
                cleanName to pair.second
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
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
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

            val sheetTags = safeSheets.mapIndexed { i, pair ->
                """<sheet name="${xmlEscape(pair.first)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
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

            putXml(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF4F46E5"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            safeSheets.forEachIndexed { idx, (_, frame) ->
                putXml("xl/worksheets/sheet${idx + 1}.xml", buildSheetXml(frame))
            }
        }
    }

    private fun buildSheetXml(frame: DataFrame): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")

        // Header row (style s="1" -> bold white on indigo)
        sb.append("""<row r="1">""")
        frame.columns.forEachIndexed { cIdx, header ->
            val ref = "${colIndexToLetters(cIdx)}1"
            sb.append("""<c r="$ref" s="1" t="inlineStr"><is><t>${xmlEscape(header)}</t></is></c>""")
        }
        sb.append("</row>")

        frame.rows.forEachIndexed { rIdx, row ->
            val excelRow = rIdx + 2
            sb.append("""<row r="$excelRow">""")
            for (cIdx in frame.columns.indices) {
                val cellVal = row.getOrNull(cIdx).orEmpty()
                val ref = "${colIndexToLetters(cIdx)}$excelRow"
                val num = cellVal.toDoubleOrNull()
                if (num != null && num.isFinite() && !cellVal.startsWith("0") || cellVal == "0") {
                    sb.append("""<c r="$ref"><v>$cellVal</v></c>""")
                } else if (cellVal.isNotEmpty()) {
                    sb.append("""<c r="$ref" t="inlineStr"><is><t>${xmlEscape(cellVal)}</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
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
        val sb = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "si") {
                        insideSi = true
                        sb.setLength(0)
                    } else if (tag == "t" && insideSi) {
                        insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideSi && insideT) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "t") insideT = false
                    else if (tag == "si") {
                        insideSi = false
                        list.add(sb.toString())
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetRows(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

        var currentRowMap = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var currentCellType = ""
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
                            valueBuilder.setLength(0)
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
                                else -> raw
                            }
                            currentRowMap[currentColIdx] = decoded
                            currentColIdx++
                        }
                        "row" -> {
                            if (currentRowMap.isNotEmpty()) {
                                val maxIdx = currentRowMap.keys.maxOrNull() ?: 0
                                val rowList = (0..maxIdx).map { currentRowMap[it].orEmpty() }
                                rows.add(rowList)
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
