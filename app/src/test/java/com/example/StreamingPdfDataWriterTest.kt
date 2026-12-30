package com.example

import com.example.data.parsers.DocxHandler
import com.example.export.StreamingPdfDataWriter
import com.example.model.DataFrame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.Inflater
import java.util.zip.ZipFile

class StreamingPdfDataWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writesAllFiftyThousandRowsIntoValidCompressedPdf() {
        val totalRows = 50_000
        val rows = ArrayList<List<String>>(totalRows)
        for (i in 1..totalRows) {
            rows.add(listOf("ORD-$i", "Region_${i % 5}", "${i * 10}.50"))
        }
        val frame = DataFrame(
            columns = listOf("OrderID", "Region", "Amount"),
            rows = rows,
            sheetName = "Orders"
        )
        assertFalse(StreamingPdfDataWriter.containsNonAscii(frame))

        val outFile = tempFolder.newFile("all_50k_rows.pdf")
        val pages = StreamingPdfDataWriter.writeFullTablePdf(
            outputFile = outFile,
            frame = frame,
            reportTitle = "Sales 50K Full Export",
            brandingLine = "Verified Export"
        )

        assertTrue("Expected > 500 pages for 50k rows, got $pages", pages > 500)
        val bytes = outFile.readBytes()
        val head = String(bytes, 0, minOf(bytes.size, 32), Charsets.ISO_8859_1)
        val tail = String(bytes, maxOf(0, bytes.size - 64), minOf(bytes.size, 64), Charsets.ISO_8859_1)
        assertTrue(head.startsWith("%PDF-1.4"))
        assertTrue(tail.contains("%%EOF"))
        assertTrue(tail.contains("startxref"))

        // Decompress all FlateDecode streams? Just verify the first and last streams contain Row 1 and Row 50000
        val fullText = String(bytes, Charsets.ISO_8859_1)
        val marker = "stream\n"
        val endMarker = "\nendstream"
        val firstStreamStart = fullText.indexOf(marker) + marker.length
        val firstStreamEnd = fullText.indexOf(endMarker, firstStreamStart)
        val firstDecoded = inflate(bytes.copyOfRange(firstStreamStart, firstStreamEnd))
        assertTrue("First page must contain ORD-1", firstDecoded.contains("ORD-1"))

        val lastStreamEnd = fullText.lastIndexOf(endMarker)
        val lastStreamStart = fullText.lastIndexOf(marker, lastStreamEnd) + marker.length
        val lastDecoded = inflate(bytes.copyOfRange(lastStreamStart, lastStreamEnd))
        assertTrue("Last page must contain ORD-50000", lastDecoded.contains("ORD-50000"))
        assertTrue("Last page must contain row index 50000", lastDecoded.contains("(50000)"))
    }

    @Test
    fun docxHandlerWritesAllTwelveThousandRowsWithoutTruncation() {
        val totalRows = 12_000
        val rows = (1..totalRows).map { listOf("ID-$it", "Item $it", "$it") }
        val docFile = tempFolder.newFile("all_12k.docx")
        DocxHandler.writeReport(
            outputFile = docFile,
            title = "Full 12K Word Export",
            subtitle = "Zero Truncation Test",
            brandingLine = null,
            sections = emptyList(),
            tableTitle = "All Data",
            tableColumns = listOf("ID", "Name", "Value"),
            tableRows = rows
        )
        ZipFile(docFile).use { zip ->
            val xml = zip.getInputStream(zip.getEntry("word/document.xml")).bufferedReader(Charsets.UTF_8).readText()
            assertTrue("Word document must contain first row ID-1", xml.contains("ID-1"))
            assertTrue("Word document must contain last row ID-12000", xml.contains("ID-12000"))
            assertFalse("Word document must NOT contain truncation notice", xml.contains("first 10,000"))
        }
    }

    private fun inflate(compressed: ByteArray): String {
        val inflater = Inflater()
        inflater.setInput(compressed)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n > 0) out.write(buf, 0, n) else break
        }
        inflater.end()
        return out.toString(Charsets.ISO_8859_1.name())
    }
}
