package com.example.data.parsers

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.DataFrame
import java.io.File

data class SavedOriginalFile(
    val fileName: String,
    val absolutePath: String,
    val extension: String,
    val sizeBytes: Long
)

data class IntakeParseResult(
    val savedFile: SavedOriginalFile,
    val isDocxTextOnly: Boolean = false,
    val docxText: String = "",
    val availableSheets: List<String> = emptyList(),
    val selectedSheet: String = "",
    val frame: DataFrame = DataFrame.EMPTY
)

object FileIntakeManager {

    /**
     * Copies the uploaded file to a sacred read-only original storage folder so it is NEVER mutated.
     */
    fun copyOriginalFile(context: Context, projectId: String, uri: Uri): SavedOriginalFile {
        val displayName = queryDisplayName(context, uri) ?: "client_data.csv"
        val safeName = displayName.replace(Regex("[^\\p{L}\\p{M}\\p{N}._ -]"), "_").trim().ifEmpty { "data.csv" }
        val dir = File(context.filesDir, "originals/$projectId").apply { mkdirs() }
        val destFile = File(dir, safeName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Unable to open selected file stream.")

        val ext = safeName.substringAfterLast('.', "csv").lowercase()
        return SavedOriginalFile(
            fileName = safeName,
            absolutePath = destFile.absolutePath,
            extension = ext,
            sizeBytes = destFile.length()
        )
    }

    fun parseFile(savedFile: SavedOriginalFile, requestedSheet: String? = null): IntakeParseResult {
        val file = File(savedFile.absolutePath)
        return when (savedFile.extension) {
            "pdf" -> {
                val parsed = com.example.workers.UnifiedExtractionEngine.parsePdf(file)
                IntakeParseResult(
                    savedFile = savedFile,
                    isDocxTextOnly = true,
                    docxText = parsed.extractedText,
                    frame = DataFrame.EMPTY
                )
            }
            "txt", "md", "json" -> {
                val text = file.readText(Charsets.UTF_8)
                IntakeParseResult(
                    savedFile = savedFile,
                    isDocxTextOnly = true,
                    docxText = text,
                    frame = DataFrame.EMPTY
                )
            }
            "docx" -> {
                val text = DocxHandler.extractTextOnly(file)
                IntakeParseResult(
                    savedFile = savedFile,
                    isDocxTextOnly = true,
                    docxText = text,
                    frame = DataFrame.EMPTY
                )
            }
            "xlsx", "xlsm" -> {
                val sheets = XlsxParser.listSheets(file)
                val target = requestedSheet ?: sheets.firstOrNull().orEmpty()
                val rawDf = XlsxParser.parseSheet(file, target)
                val cleanedDf = com.example.workers.UnifiedExtractionEngine.cleanSpreadsheetStructure(rawDf).frame
                IntakeParseResult(
                    savedFile = savedFile,
                    availableSheets = sheets,
                    selectedSheet = target,
                    frame = cleanedDf
                )
            }
            else -> {
                val rawDf = CsvParser.parseFile(file, savedFile.fileName.substringBeforeLast('.'))
                val cleanedDf = com.example.workers.UnifiedExtractionEngine.cleanSpreadsheetStructure(rawDf).frame
                IntakeParseResult(
                    savedFile = savedFile,
                    availableSheets = listOf(cleanedDf.sheetName),
                    selectedSheet = cleanedDf.sheetName,
                    frame = cleanedDf
                )
            }
        }
    }

    fun deleteOriginalFolder(context: Context, projectId: String) {
        val dir = File(context.filesDir, "originals/$projectId")
        if (dir.exists()) dir.deleteRecursively()
        val exportDir = File(context.filesDir, "exports/$projectId")
        if (exportDir.exists()) exportDir.deleteRecursively()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
