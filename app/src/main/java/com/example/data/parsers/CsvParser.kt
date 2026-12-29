package com.example.data.parsers

import com.example.model.DataFrame

object CsvParser {

    fun parse(rawContent: String, sheetName: String = "CSV"): DataFrame {
        val content = rawContent.removePrefix("\uFEFF")
        if (content.isBlank()) return DataFrame.EMPTY

        val delimiter = detectDelimiter(content)
        val parsedRows = parseRfc4180(content, delimiter)
            .filter { row -> row.any { it.isNotBlank() } }

        if (parsedRows.isEmpty()) return DataFrame.EMPTY

        val maxCols = parsedRows.maxOf { it.size }.coerceAtLeast(1)
        val rawHeaders = parsedRows.first()
        val headers = (0 until maxCols).map { idx ->
            val h = rawHeaders.getOrNull(idx)?.trim().orEmpty()
            h.ifEmpty { "column_${idx + 1}" }
        }

        val dataRows = parsedRows.drop(1).map { row ->
            (0 until maxCols).map { idx -> row.getOrNull(idx).orEmpty() }
        }

        return DataFrame(
            columns = headers,
            rows = dataRows,
            sheetName = sheetName
        )
    }

    fun write(frame: DataFrame): String {
        val sb = StringBuilder()
        sb.append(frame.columns.joinToString(",") { escapeField(it) })
        sb.append("\r\n")
        for (row in frame.rows) {
            val padded = (0 until frame.columns.size).map { idx ->
                escapeField(row.getOrNull(idx).orEmpty())
            }
            sb.append(padded.joinToString(","))
            sb.append("\r\n")
        }
        return sb.toString()
    }

    private fun escapeField(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun detectDelimiter(content: String): Char {
        val sampleLines = content.lineSequence().take(5).joinToString("\n")
        val commaCount = sampleLines.count { it == ',' }
        val semiCount = sampleLines.count { it == ';' }
        val tabCount = sampleLines.count { it == '\t' }
        return when {
            tabCount > commaCount && tabCount > semiCount -> '\t'
            semiCount > commaCount -> ';'
            else -> ','
        }
    }

    private fun parseRfc4180(content: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<MutableList<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = content.length

        while (i < len) {
            val ch = content[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && content[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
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
                        if (i + 1 < len && content[i + 1] == '\n') i++
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }
}
