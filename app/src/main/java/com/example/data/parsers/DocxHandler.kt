package com.example.data.parsers

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object DocxHandler {

    /**
     * Reads DOCX as TEXT ONLY — strictly never as a data table.
     */
    fun extractTextOnly(file: File): String {
        var docXmlBytes: ByteArray? = null
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val out = ByteArrayOutputStream()
                    zip.copyTo(out)
                    docXmlBytes = out.toByteArray()
                    break
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val bytes = docXmlBytes ?: return ""
        val sb = StringBuilder()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var inText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "t") inText = true
                }
                XmlPullParser.TEXT -> {
                    if (inText) sb.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfterLast(':')
                    if (tag == "t") inText = false
                    else if (tag == "p") sb.append("\n")
                }
            }
            event = parser.next()
        }
        return sb.toString().trim()
    }

    /**
     * Generates a real OOXML Word (.docx) report file with headings, paragraphs, and tables.
     */
    fun writeReport(
        outputFile: File,
        title: String,
        subtitle: String,
        brandingLine: String?,
        sections: List<Pair<String, String>>,
        tableTitle: String?,
        tableColumns: List<String>,
        tableRows: List<List<String>>
    ) {
        outputFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            fun put(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
            )

            put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )

            val body = StringBuilder()
            body.append(styledParagraph(title, bold = true, sizeHalfPoints = 40, colorHex = "4F46E5"))
            if (subtitle.isNotBlank()) {
                body.append(styledParagraph(subtitle, bold = false, sizeHalfPoints = 22, colorHex = "6B7280"))
            }
            if (!brandingLine.isNullOrBlank()) {
                body.append(styledParagraph(brandingLine, bold = true, sizeHalfPoints = 20, colorHex = "10B981"))
            }
            body.append(styledParagraph(" ", bold = false, sizeHalfPoints = 14, colorHex = "111827"))

            for ((heading, text) in sections) {
                body.append(styledParagraph(heading, bold = true, sizeHalfPoints = 28, colorHex = "111827"))
                for (line in text.lines()) {
                    body.append(styledParagraph(line, bold = false, sizeHalfPoints = 21, colorHex = "1F2937"))
                }
                body.append(styledParagraph(" ", bold = false, sizeHalfPoints = 10, colorHex = "111827"))
            }

            if (!tableTitle.isNullOrBlank() && tableColumns.isNotEmpty()) {
                body.append(styledParagraph(tableTitle, bold = true, sizeHalfPoints = 28, colorHex = "111827"))
                body.append(buildWordTable(tableColumns, tableRows.take(50)))
            }

            if (!brandingLine.isNullOrBlank()) {
                body.append(styledParagraph(" ", bold = false, sizeHalfPoints = 16, colorHex = "111827"))
                body.append(styledParagraph(brandingLine, bold = false, sizeHalfPoints = 18, colorHex = "6B7280"))
            }

            put(
                "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $body
    <w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>
  </w:body>
</w:document>"""
            )
        }
    }

    private fun styledParagraph(text: String, bold: Boolean, sizeHalfPoints: Int, colorHex: String): String {
        val boldTag = if (bold) "<w:b/>" else ""
        return """<w:p><w:r><w:rPr>$boldTag<w:color w:val="$colorHex"/><w:sz w:val="$sizeHalfPoints"/><w:szCs w:val="$sizeHalfPoints"/></w:rPr><w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p>"""
    }

    private fun buildWordTable(headers: List<String>, rows: List<List<String>>): String {
        val sb = StringBuilder()
        sb.append(
            """<w:tbl><w:tblPr><w:tblW w:w="9746" w:type="dxa"/><w:tblBorders>
<w:top w:val="single" w:sz="4" w:color="E5E7EB"/>
<w:left w:val="single" w:sz="4" w:color="E5E7EB"/>
<w:bottom w:val="single" w:sz="4" w:color="E5E7EB"/>
<w:right w:val="single" w:sz="4" w:color="E5E7EB"/>
<w:insideH w:val="single" w:sz="4" w:color="E5E7EB"/>
<w:insideV w:val="single" w:sz="4" w:color="E5E7EB"/>
</w:tblBorders></w:tblPr>"""
        )
        sb.append("<w:tr>")
        for (h in headers) {
            sb.append("""<w:tc><w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="4F46E5"/></w:tcPr>${styledParagraph(h, true, 18, "FFFFFF")}</w:tc>""")
        }
        sb.append("</w:tr>")
        for (row in rows) {
            sb.append("<w:tr>")
            for (i in headers.indices) {
                val cell = row.getOrNull(i).orEmpty()
                sb.append("""<w:tc>${styledParagraph(cell, false, 18, "111827")}</w:tc>""")
            }
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")
        return sb.toString()
    }

    private fun xmlEscape(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
