package com.example.data.parsers

import com.example.model.DataFrame
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.Reader
import java.io.StringReader

/**
 * Streaming RFC-4180 CSV/TSV parser & writer engineered for large files (100,000–200,000+ rows).
 * Reads and writes row-by-row using buffered streams to avoid giant in-memory Strings and OOM crashes.
 */
object CsvParser {

    fun parse(rawContent: String, sheetName: String = "CSV"): DataFrame {
        val content = rawContent.removePrefix("\uFEFF")
        if (content.isBlank()) return DataFrame.EMPTY
        val delimiter = detectDelimiterFromText(content)
        return StringReader(content).use { reader ->
            parseReader(reader, delimiter, sheetName)
        }
    }

    /**
     * Streaming file parser — handles 100k–200k+ row CSV/TSV files without reading the entire file into one String.
     */
    fun parseFile(file: File, sheetName: String = "CSV"): DataFrame {
        if (!file.exists() || file.length() == 0L) return DataFrame.EMPTY
        val charset = detectCharset(file)
        val sampleLines = BufferedReader(InputStreamReader(FileInputStream(file), charset), 16 * 1024).use { br ->
            val sb = StringBuilder()
            repeat(5) {
                val line = br.readLine() ?: return@repeat
                sb.append(line.removePrefix("\uFEFF")).append('\n')
            }
            sb.toString()
        }
        val delimiter = detectDelimiterFromText(sampleLines)
        return BufferedReader(InputStreamReader(FileInputStream(file), charset), 64 * 1024).use { reader ->
            parseReader(reader, delimiter, sheetName)
        }
    }

    private fun detectCharset(file: File): java.nio.charset.Charset {
        val header = ByteArray(minOf(4096L, file.length()).toInt())
        val read = FileInputStream(file).use { it.read(header) }
        if (read <= 0) return Charsets.UTF_8
        if (read >= 3 && header[0] == 0xEF.toByte() && header[1] == 0xBB.toByte() && header[2] == 0xBF.toByte()) {
            return Charsets.UTF_8
        }
        if (read >= 2 && header[0] == 0xFF.toByte() && header[1] == 0xFE.toByte()) {
            return Charsets.UTF_16LE
        }
        if (read >= 2 && header[0] == 0xFE.toByte() && header[1] == 0xFF.toByte()) {
            return Charsets.UTF_16BE
        }
        // Validate sample bytes strictly as UTF-8; fall back to Windows-1252 if invalid multibyte sequence found
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            decoder.decode(java.nio.ByteBuffer.wrap(header, 0, read))
            Charsets.UTF_8
        } catch (_: Exception) {
            runCatching { java.nio.charset.Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        }
    }

    fun write(frame: DataFrame): String {
        val sb = StringBuilder()
        writeToAppendable(sb, frame)
        return sb.toString()
    }

    /**
     * Streaming CSV writer — writes 200,000+ rows directly to disk with minimal RAM overhead.
     */
    fun writeToFile(file: File, frame: DataFrame) {
        file.parentFile?.mkdirs()
        BufferedWriter(OutputStreamWriter(FileOutputStream(file), Charsets.UTF_8), 64 * 1024).use { writer ->
            writeToAppendable(writer, frame)
            writer.flush()
        }
    }

    private fun writeToAppendable(out: Appendable, frame: DataFrame) {
        for (c in frame.columns.indices) {
            if (c > 0) out.append(',')
            out.append(escapeField(frame.columns[c]))
        }
        out.append("\r\n")
        val colCount = frame.columns.size
        for (row in frame.rows) {
            for (c in 0 until colCount) {
                if (c > 0) out.append(',')
                out.append(escapeField(row.getOrNull(c).orEmpty()))
            }
            out.append("\r\n")
        }
    }

    private fun escapeField(value: String): String {
        val needsQuotes = value.indexOf(',') >= 0 ||
            value.indexOf('"') >= 0 ||
            value.indexOf('\n') >= 0 ||
            value.indexOf('\r') >= 0
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun detectDelimiterFromText(sampleLines: String): Char {
        var commaCount = 0
        var semiCount = 0
        var tabCount = 0
        var pipeCount = 0
        var inQuotes = false
        for (ch in sampleLines) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> commaCount++
                !inQuotes && ch == ';' -> semiCount++
                !inQuotes && ch == '\t' -> tabCount++
                !inQuotes && ch == '|' -> pipeCount++
            }
        }
        val counts = listOf(',' to commaCount, ';' to semiCount, '\t' to tabCount, '|' to pipeCount)
        val best = counts.maxByOrNull { it.second }
        return if (best != null && best.second > 0) best.first else ','
    }

    private fun parseReader(reader: Reader, delimiter: Char, sheetName: String): DataFrame {
        var headers: List<String>? = null
        var maxCols = 0
        val dataRows = ArrayList<List<String>>(1024)
        val currentRow = ArrayList<String>(16)
        val field = StringBuilder(64)
        var inQuotes = false
        var firstChar = true
        var pendingCr = false

        fun finishRow() {
            currentRow.add(field.toString())
            field.setLength(0)
            var hasNonBlank = false
            for (i in 0 until currentRow.size) {
                if (currentRow[i].isNotBlank()) {
                    hasNonBlank = true
                    break
                }
            }
            if (hasNonBlank) {
                if (headers == null) {
                    maxCols = currentRow.size.coerceAtLeast(1)
                    headers = (0 until maxCols).map { idx ->
                        currentRow[idx].trim().ifEmpty { "column_${idx + 1}" }
                    }
                } else {
                    val colSize = maxCols
                    val rowArr = ArrayList<String>(colSize)
                    for (idx in 0 until colSize) {
                        rowArr.add(if (idx < currentRow.size) currentRow[idx] else "")
                    }
                    dataRows.add(rowArr)
                }
            }
            currentRow.clear()
        }

        val buf = CharArray(16 * 1024)
        var n = reader.read(buf)
        while (n != -1) {
            var i = 0
            while (i < n) {
                var ch = buf[i]
                i++
                if (firstChar) {
                    firstChar = false
                    if (ch == '\uFEFF') continue
                }
                if (pendingCr) {
                    pendingCr = false
                    if (ch == '\n') continue
                }
                if (inQuotes) {
                    if (ch == '"') {
                        // Peek next char safely by checking buffer or reading one
                        if (i < n) {
                            if (buf[i] == '"') {
                                field.append('"')
                                i++
                            } else {
                                inQuotes = false
                            }
                        } else {
                            val nextCh = reader.read()
                            if (nextCh == '"'.code) {
                                field.append('"')
                            } else {
                                inQuotes = false
                                if (nextCh == delimiter.code) {
                                    currentRow.add(field.toString())
                                    field.setLength(0)
                                } else if (nextCh == '\r'.code) {
                                    pendingCr = true
                                    finishRow()
                                } else if (nextCh == '\n'.code) {
                                    finishRow()
                                } else if (nextCh != -1) {
                                    field.append(nextCh.toChar())
                                }
                            }
                        }
                    } else {
                        field.append(ch)
                    }
                } else {
                    when (ch) {
                        '"' -> inQuotes = true
                        delimiter -> {
                            currentRow.add(field.toString())
                            field.setLength(0)
                        }
                        '\r' -> {
                            pendingCr = true
                            finishRow()
                        }
                        '\n' -> finishRow()
                        else -> field.append(ch)
                    }
                }
            }
            n = reader.read(buf)
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            finishRow()
        }

        val finalHeaders = headers ?: return DataFrame.EMPTY
        return DataFrame(
            columns = finalHeaders,
            rows = dataRows,
            sheetName = sheetName
        )
    }
}
