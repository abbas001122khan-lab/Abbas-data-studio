package com.example.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.parsers.CsvParser
import com.example.feature.earn.ClientOrder
import com.example.feature.earn.OrderStatus
import com.example.feature.earn.ServicePackage
import com.example.model.DataFrame
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Offline-first local storage for Stage A workspaces.
 * Guarantees:
 * - Original uploaded file is stored once in `original.<ext>` and NEVER modified.
 * - Working shared dataset is stored separately in `dataset.csv`.
 * - Full metadata, field rules, audit log, and formatting templates survive app restart.
 */
object StudioPersistence {

    private const val ROOT_DIR = "abbasi_workspace"
    private const val TEMPLATES_FILE = "formatting_templates.json"
    private const val EARN_ORDERS_FILE = "earn_orders.json"

    private fun rootDir(context: Context): File = File(context.filesDir, ROOT_DIR).apply { mkdirs() }
    private fun projectDir(context: Context, projectId: String): File = File(rootDir(context), projectId).apply { mkdirs() }

    fun copyImmutableOriginal(context: Context, projectId: String, uri: Uri): OriginalFileInfo {
        val displayName = queryDisplayName(context, uri) ?: "client_data.csv"
        val safeName = displayName.replace(Regex("[^\\p{L}\\p{M}\\p{N}._ -]"), "_").trim().ifEmpty { "client_data.csv" }
        val ext = safeName.substringAfterLast('.', "csv").lowercase()
        val pDir = projectDir(context, projectId)
        val originalFile = File(pDir, "original.$ext")

        // Write-once immutable copy: if an original exists for a different file, save with timestamp to never overwrite
        val destFile = if (originalFile.exists()) {
            File(pDir, "original_${System.currentTimeMillis()}.$ext")
        } else {
            originalFile
        }

        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: error("Could not read the selected file. Please check that the file still exists and try again.")

        val digest = sha256Short(destFile)
        return OriginalFileInfo(
            fileName = safeName,
            absolutePath = destFile.absolutePath,
            extension = ext,
            sizeBytes = destFile.length(),
            sha256Short = digest
        )
    }

    fun sha256Short(file: File): String {
        if (!file.exists()) return ""
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            var n = input.read(buf)
            while (n != -1) {
                md.update(buf, 0, n)
                n = input.read(buf)
            }
        }
        return md.digest().take(6).joinToString("") { "%02x".format(it) }
    }

    fun saveProject(context: Context, project: SharedWorkspaceProject) {
        val pDir = projectDir(context, project.id)
        // Save working shared dataset as UTF-8 CSV (never touches original.<ext>)
        if (project.workingFrame.columns.isNotEmpty()) {
            CsvParser.writeToFile(File(pDir, "dataset.csv"), project.workingFrame)
        } else {
            val f = File(pDir, "dataset.csv")
            if (f.exists()) f.delete()
        }

        val json = JSONObject().apply {
            put("id", project.id)
            put("name", project.name)
            put("clientName", project.clientName)
            put("createdAtMs", project.createdAtMs)
            put("updatedAtMs", project.updatedAtMs)
            project.originalFile?.let { orig ->
                put("originalFile", JSONObject().apply {
                    put("fileName", orig.fileName)
                    put("absolutePath", orig.absolutePath)
                    put("extension", orig.extension)
                    put("sizeBytes", orig.sizeBytes)
                    put("sha256Short", orig.sha256Short)
                    put("importedAtMs", orig.importedAtMs)
                    put("rowCountAtImport", orig.rowCountAtImport)
                    put("colCountAtImport", orig.colCountAtImport)
                })
            }
            put("fieldRules", JSONArray().apply {
                project.fieldRules.forEach { r ->
                    put(JSONObject().apply {
                        put("name", r.name)
                        put("type", r.type.name)
                        put("required", r.required)
                        put("unique", r.unique)
                        if (r.minValue != null) put("minValue", r.minValue)
                        if (r.maxValue != null) put("maxValue", r.maxValue)
                        put("defaultValue", r.defaultValue)
                    })
                }
            })
            put("auditLog", JSONArray().apply {
                project.auditLog.takeLast(80).forEach { entry ->
                    put(JSONObject().apply {
                        put("id", entry.id)
                        put("timestampMs", entry.timestampMs)
                        put("module", entry.module.name)
                        put("actionTitle", entry.actionTitle)
                        put("description", entry.description)
                        put("beforeRows", entry.beforeRows)
                        put("afterRows", entry.afterRows)
                        put("cellsChanged", entry.cellsChanged)
                        put("treatmentNote", entry.treatmentNote)
                        put("totalsSummary", entry.totalsSummary)
                    })
                }
            })
            put("resultsVault", JSONArray().apply {
                project.resultsVault.takeLast(100).forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("module", item.module.name)
                        put("title", item.title)
                        put("summary", item.summary)
                        put("detailLine", item.detailLine)
                        put("rowCount", item.rowCount)
                        put("timestampMs", item.timestampMs)
                        put("selected", item.selected)
                    })
                }
            })
        }
        File(pDir, "meta.json").writeText(json.toString(2), Charsets.UTF_8)
    }

    fun loadAllProjects(context: Context): List<SharedWorkspaceProject> {
        val dir = rootDir(context)
        val dirs = dir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return dirs.mapNotNull { pDir ->
            runCatching { loadProject(pDir) }.getOrNull()
        }.sortedByDescending { it.updatedAtMs }
    }

    private fun loadProject(pDir: File): SharedWorkspaceProject? {
        val metaFile = File(pDir, "meta.json")
        if (!metaFile.exists()) return null
        val json = JSONObject(metaFile.readText(Charsets.UTF_8))
        val datasetFile = File(pDir, "dataset.csv")
        val frame = if (datasetFile.exists() && datasetFile.length() > 0L) {
            runCatching { CsvParser.parseFile(datasetFile, "SharedData") }.getOrDefault(DataFrame.EMPTY)
        } else DataFrame.EMPTY

        val orig = json.optJSONObject("originalFile")?.let { o ->
            OriginalFileInfo(
                fileName = o.optString("fileName"),
                absolutePath = o.optString("absolutePath"),
                extension = o.optString("extension"),
                sizeBytes = o.optLong("sizeBytes"),
                sha256Short = o.optString("sha256Short"),
                importedAtMs = o.optLong("importedAtMs"),
                rowCountAtImport = o.optInt("rowCountAtImport"),
                colCountAtImport = o.optInt("colCountAtImport")
            )
        }

        val rules = mutableListOf<FieldRule>()
        json.optJSONArray("fieldRules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                rules.add(
                    FieldRule(
                        name = r.optString("name"),
                        type = runCatching { FieldType.valueOf(r.optString("type")) }.getOrDefault(FieldType.TEXT),
                        required = r.optBoolean("required"),
                        unique = r.optBoolean("unique"),
                        minValue = if (r.has("minValue") && !r.isNull("minValue")) r.optDouble("minValue") else null,
                        maxValue = if (r.has("maxValue") && !r.isNull("maxValue")) r.optDouble("maxValue") else null,
                        defaultValue = r.optString("defaultValue")
                    )
                )
            }
        }

        val audit = mutableListOf<ChangeAuditEntry>()
        json.optJSONArray("auditLog")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.getJSONObject(i)
                audit.add(
                    ChangeAuditEntry(
                        id = a.optString("id"),
                        timestampMs = a.optLong("timestampMs"),
                        module = runCatching { StudioModule.valueOf(a.optString("module")) }.getOrDefault(StudioModule.CLEANING),
                        actionTitle = a.optString("actionTitle"),
                        description = a.optString("description"),
                        beforeRows = a.optInt("beforeRows"),
                        afterRows = a.optInt("afterRows"),
                        cellsChanged = a.optInt("cellsChanged"),
                        treatmentNote = a.optString("treatmentNote"),
                        totalsSummary = a.optString("totalsSummary")
                    )
                )
            }
        }

        val resultsVault = mutableListOf<ConfirmedResultItem>()
        json.optJSONArray("resultsVault")?.let { arr ->
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                resultsVault.add(
                    ConfirmedResultItem(
                        id = r.optString("id"),
                        module = runCatching { StudioModule.valueOf(r.optString("module")) }.getOrDefault(StudioModule.RESULTS),
                        title = r.optString("title"),
                        summary = r.optString("summary"),
                        detailLine = r.optString("detailLine"),
                        rowCount = r.optInt("rowCount"),
                        timestampMs = r.optLong("timestampMs"),
                        selected = r.optBoolean("selected", true)
                    )
                )
            }
        }

        return SharedWorkspaceProject(
            id = json.optString("id", pDir.name),
            name = json.optString("name", "Untitled Project"),
            clientName = json.optString("clientName"),
            createdAtMs = json.optLong("createdAtMs"),
            updatedAtMs = json.optLong("updatedAtMs"),
            originalFile = orig,
            fieldRules = rules,
            workingFrame = frame,
            auditLog = audit,
            resultsVault = resultsVault
        )
    }

    fun deleteProject(context: Context, projectId: String) {
        val pDir = File(rootDir(context), projectId)
        if (pDir.exists()) pDir.deleteRecursively()
    }

    fun saveFormattingTemplates(context: Context, templates: List<FormattingTemplate>) {
        val arr = JSONArray()
        templates.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("createdAtMs", t.createdAtMs)
                put("columnRules", JSONArray().apply {
                    t.columnRules.forEach { r ->
                        put(JSONObject().apply {
                            put("columnName", r.columnName)
                            put("dateFormat", r.dateFormat.name)
                            put("numberFormat", r.numberFormat.name)
                            put("currencyFormat", r.currencyFormat.name)
                            put("textFormat", r.textFormat.name)
                        })
                    }
                })
                put("renames", JSONObject(t.renames as Map<*, *>))
                t.splitOp?.let { s ->
                    put("splitOp", JSONObject().apply {
                        put("sourceColumn", s.sourceColumn)
                        put("delimiter", s.delimiter)
                        put("firstName", s.firstName)
                        put("secondName", s.secondName)
                    })
                }
                t.mergeOp?.let { m ->
                    put("mergeOp", JSONObject().apply {
                        put("firstColumn", m.firstColumn)
                        put("secondColumn", m.secondColumn)
                        put("separator", m.separator)
                        put("targetName", m.targetName)
                        put("dropOriginals", m.dropOriginals)
                    })
                }
            })
        }
        File(rootDir(context), TEMPLATES_FILE).writeText(arr.toString(2), Charsets.UTF_8)
    }

    fun loadFormattingTemplates(context: Context): List<FormattingTemplate> {
        val file = File(rootDir(context), TEMPLATES_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val rules = mutableListOf<ColumnFormatRule>()
                o.optJSONArray("columnRules")?.let { ra ->
                    for (j in 0 until ra.length()) {
                        val r = ra.getJSONObject(j)
                        rules.add(
                            ColumnFormatRule(
                                columnName = r.optString("columnName"),
                                dateFormat = runCatching { DateFormatChoice.valueOf(r.optString("dateFormat")) }.getOrDefault(DateFormatChoice.KEEP),
                                numberFormat = runCatching { NumberFormatChoice.valueOf(r.optString("numberFormat")) }.getOrDefault(NumberFormatChoice.KEEP),
                                currencyFormat = runCatching { CurrencyFormatChoice.valueOf(r.optString("currencyFormat")) }.getOrDefault(CurrencyFormatChoice.NONE),
                                textFormat = runCatching { TextFormatChoice.valueOf(r.optString("textFormat")) }.getOrDefault(TextFormatChoice.KEEP)
                            )
                        )
                    }
                }
                val renames = mutableMapOf<String, String>()
                o.optJSONObject("renames")?.let { ro ->
                    ro.keys().forEach { k -> renames[k] = ro.optString(k) }
                }
                val splitOp = o.optJSONObject("splitOp")?.let { s ->
                    SplitColumnOp(s.optString("sourceColumn"), s.optString("delimiter"), s.optString("firstName"), s.optString("secondName"))
                }
                val mergeOp = o.optJSONObject("mergeOp")?.let { m ->
                    MergeColumnsOp(m.optString("firstColumn"), m.optString("secondColumn"), m.optString("separator"), m.optString("targetName"), m.optBoolean("dropOriginals"))
                }
                FormattingTemplate(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    createdAtMs = o.optLong("createdAtMs"),
                    columnRules = rules,
                    renames = renames,
                    splitOp = splitOp,
                    mergeOp = mergeOp
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveEarnOrders(context: Context, orders: List<ClientOrder>) {
        val arr = JSONArray()
        orders.forEach { o ->
            arr.put(JSONObject().apply {
                put("id", o.id)
                put("clientName", o.clientName)
                put("projectTitle", o.projectTitle)
                put("servicePackage", o.servicePackage.name)
                put("amount", o.amount)
                put("currency", o.currency)
                put("status", o.status.name)
                put("notes", o.notes)
                put("createdAtMs", o.createdAtMs)
            })
        }
        File(rootDir(context), EARN_ORDERS_FILE).writeText(arr.toString(2), Charsets.UTF_8)
    }

    fun loadEarnOrders(context: Context): List<ClientOrder> {
        val file = File(rootDir(context), EARN_ORDERS_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ClientOrder(
                    id = o.optString("id"),
                    clientName = o.optString("clientName"),
                    projectTitle = o.optString("projectTitle"),
                    servicePackage = runCatching { ServicePackage.valueOf(o.optString("servicePackage")) }.getOrDefault(ServicePackage.CLEANING),
                    amount = o.optDouble("amount", 0.0),
                    currency = o.optString("currency", "PKR"),
                    status = runCatching { OrderStatus.valueOf(o.optString("status")) }.getOrDefault(OrderStatus.PENDING),
                    notes = o.optString("notes"),
                    createdAtMs = o.optLong("createdAtMs")
                )
            }.sortedByDescending { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
