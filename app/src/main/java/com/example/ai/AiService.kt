package com.example.ai

import android.util.Log
import com.example.model.ActiveAiProvider
import com.example.model.AiProviderMode
import com.example.model.AppSettings
import com.example.model.PipelineOutput
import com.example.model.StudioProject
import com.example.model.WorkerName
import com.example.workers.ValueParsers
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "StudioAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiNarrativeResult(
    val text: String,
    val providerUsed: String,
    val usedFallbackOffline: Boolean,
    val switchToastMessage: String? = null,
    val errorDetail: String? = null
)

data class AiTestResult(
    val success: Boolean,
    val message: String,
    val quotaExceeded: Boolean = false
)

object AiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    // Built-in Firebase AI Logic models — zero API key, zero password required.
    private val primaryGeminiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackGeminiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val primaryGeminiJsonModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackGeminiJsonModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.ROOT)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runGeminiWithFailover(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryGeminiModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini model hit transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackGeminiModel) }
    }

    /**
     * Streams a real-time response from built-in Gemini AI (no API key or password needed).
     */
    suspend fun streamBuiltInGemini(
        prompt: String,
        onChunk: (String) -> Unit
    ): String = runGeminiWithFailover { model ->
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onChunk(buffer.toString())
            }
        }
        buffer.toString().trim()
    }

    /**
     * Streams strict JSON from built-in Gemini AI with split-timeout failover
     * (prevents unary 60s hangs and thinking-token truncation).
     */
    suspend fun generateStructuredJson(prompt: String): String {
        suspend fun streamFrom(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString().trim()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { streamFrom(primaryGeminiJsonModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary JSON Gemini model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary JSON Gemini model hit transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { streamFrom(fallbackGeminiJsonModel) }
    }

    data class StructuredJsonResult(
        val json: String,
        val providerLabel: String,
        val errorMessage: String? = null
    )

    /**
     * Generates a strict JSON repair plan using the selected provider:
     * - Built-in Gemini AI (zero API key, zero password)
     * - Optional Claude or DeepSeek ONLY when the user configures their official API key
     */
    suspend fun generateStructuredJsonForProvider(
        prompt: String,
        settings: AppSettings,
        requestedMode: AiProviderMode
    ): StructuredJsonResult? {
        val effectiveMode = if (requestedMode == AiProviderMode.AUTO) settings.aiProviderMode else requestedMode
        if (effectiveMode == AiProviderMode.NONE) return null

        // If user/buyer explicitly chose OpenAI, Claude, or DeepSeek with an official API key, try that first!
        if (effectiveMode == AiProviderMode.OPENAI && settings.openaiKey.isNotBlank()) {
            val res = withContext(Dispatchers.IO) {
                callOptionalCustomProvider(ActiveAiProvider.OPENAI, settings.openaiKey.trim(), prompt)
            }
            if (res.isSuccess && !res.text.isNullOrBlank()) {
                return StructuredJsonResult(res.text.trim(), "OpenAI (ChatGPT)")
            }
            if (!settings.autoFallback) return null
        }

        if (effectiveMode == AiProviderMode.CLAUDE && settings.claudeKey.isNotBlank()) {
            val res = withContext(Dispatchers.IO) {
                callOptionalCustomProvider(ActiveAiProvider.CLAUDE, settings.claudeKey.trim(), prompt)
            }
            if (res.isSuccess && !res.text.isNullOrBlank()) {
                return StructuredJsonResult(res.text.trim(), "Claude AI")
            }
            if (!settings.autoFallback) return null
        }

        if (effectiveMode == AiProviderMode.DEEPSEEK && settings.deepseekKey.isNotBlank()) {
            val res = withContext(Dispatchers.IO) {
                callOptionalCustomProvider(ActiveAiProvider.DEEPSEEK, settings.deepseekKey.trim(), prompt)
            }
            if (res.isSuccess && !res.text.isNullOrBlank()) {
                return StructuredJsonResult(res.text.trim(), "DeepSeek AI")
            }
            if (!settings.autoFallback) return null
        }

        // If buyer entered a custom Gemini API key, support it optionally when explicitly provided.
        if (effectiveMode == AiProviderMode.GEMINI && settings.geminiKey.isNotBlank()) {
            val res = withContext(Dispatchers.IO) {
                callOptionalCustomProvider(ActiveAiProvider.GEMINI, settings.geminiKey.trim(), prompt)
            }
            if (res.isSuccess && !res.text.isNullOrBlank()) {
                return StructuredJsonResult(res.text.trim(), "Gemini AI (Custom Key)")
            }
            if (!settings.autoFallback) return null
        }

        // Default: Built-in Gemini AI via Firebase AI Logic (zero key, zero password)
        return try {
            val raw = generateStructuredJson(prompt)
            if (raw.isNotBlank()) StructuredJsonResult(raw, "Built-in Gemini AI") else null
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Built-in Gemini JSON timed out", e)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Built-in Gemini JSON failed: ${e.message}", e)
            null
        }
    }

    /**
     * Tests the built-in zero-key Gemini AI connection via Firebase AI Logic.
     */
    suspend fun testBuiltInGemini(): AiTestResult {
        val started = System.currentTimeMillis()
        return try {
            val reply = streamBuiltInGemini("Reply with only: OK") {}
            val elapsedMs = System.currentTimeMillis() - started
            if (reply.isNotBlank()) {
                AiTestResult(true, "Built-in Gemini AI is active and ready (${elapsedMs}ms).")
            } else {
                AiTestResult(false, "Gemini returned an empty response. Please retry.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Built-in Gemini test timed out", e)
            AiTestResult(false, "Connection timed out after 60s. Check internet connection and try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Built-in Gemini test failed", e)
            val msg = e.localizedMessage.orEmpty()
            val friendly = when {
                msg.contains("403") || msg.contains("App Check", ignoreCase = true) ->
                    "App Check verification failed (HTTP 403). Rebuild with provisioned Firebase config."
                msg.contains("429") || msg.contains("quota", ignoreCase = true) ->
                    "Rate limit reached (HTTP 429). Please wait a moment and try again."
                msg.isNotBlank() -> msg
                else -> "Built-in Gemini AI failed to connect."
            }
            AiTestResult(false, friendly)
        }
    }

    /**
     * Tests an optional custom paid provider key (DeepSeek / Claude).
     */
    suspend fun testConnection(provider: ActiveAiProvider, apiKey: String): AiTestResult {
        if (provider == ActiveAiProvider.GEMINI && apiKey.isBlank()) {
            return testBuiltInGemini()
        }
        return withContext(Dispatchers.IO) {
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) {
                return@withContext AiTestResult(false, "Please enter an API key first.")
            }
            val result = callOptionalCustomProvider(
                provider = provider,
                apiKey = trimmed,
                prompt = "Reply with only: OK"
            )
            when {
                result.isSuccess -> AiTestResult(true, "${provider.displayName} connected successfully.")
                result.quotaExceeded -> AiTestResult(false, "${provider.displayName} quota/rate limit reached (HTTP 429).", quotaExceeded = true)
                else -> AiTestResult(false, result.errorMessage ?: "Connection failed.")
            }
        }
    }

    /**
     * Generates executive report narrative strictly from pre-calculated worker results.
     * Built-in Gemini AI runs automatically without any API key or password!
     */
    suspend fun generateNarrative(
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings
    ): AiNarrativeResult {
        val activeChanges = output.changes.filter { !it.reverted }
        val contextFacts = buildWorkerFactsBlock(project, output, activeChanges.map { it.descriptionEn })
        val langInstruction = if (project.reportLanguage == "ur") {
            "Write the executive summary in clear professional Urdu."
        } else {
            "Write the executive summary in clear, client-ready English."
        }
        val prompt = """
You are a senior business intelligence analyst writing an executive, client-ready report summary.
STRICT ACCURACY RULES:
- Calculate NOTHING yourself. NEVER invent, estimate, round into new figures, or introduce any percentage, total, average, or count that is not printed verbatim in VERIFIED WORKER FACTS below.
- Our app runs an automated Accuracy Audit checking every number in your summary; any unmatched figure blocks Final delivery.
- Do NOT make causal claims or strong forecasts when sample size is small (fewer than 30 rows); note limited sample size honestly.
- Do NOT mention Machine Learning models or accuracy scores unless verified ML metrics appear in VERIFIED WORKER FACTS.
- Use only standard ASCII punctuation and plain bullets (-), no fancy arrows or star glyphs.

$langInstruction
Structure the report cleanly with these clear sections:
1. Executive Headline (1 strong sentence summarizing overall performance & data quality)
2. Key Metrics & Highlights (bullet list of exact headline totals, averages, growth, and top/bottom performers from facts)
3. Trends, Segments & Statistical Insights (explain trends, correlations, or forecasts strictly if provided)
4. Data Quality & Corrections Completed (briefly summarize cleaning & QA verification applied)
5. Actionable Recommendations (3 concrete next steps grounded strictly in the findings)

VERIFIED WORKER FACTS:
$contextFacts
""".trimIndent()

        val response = runWithFallback(prompt, settings, project.aiProviderMode)
        return if (response.text != null) {
            AiNarrativeResult(
                text = response.text,
                providerUsed = response.providerName,
                usedFallbackOffline = false,
                switchToastMessage = response.switchToast
            )
        } else {
            AiNarrativeResult(
                text = buildOfflineTemplateReport(project, output, activeChanges.map { it.description }),
                providerUsed = "Offline Template",
                usedFallbackOffline = true,
                switchToastMessage = response.switchToast,
                errorDetail = response.errorDetail
            )
        }
    }

    suspend fun generateDeliveryMessage(
        project: StudioProject,
        output: PipelineOutput,
        settings: AppSettings
    ): AiNarrativeResult {
        val activeCount = output.changes.count { !it.reverted }
        val formatsList = project.outputFormats.joinToString(", ") { it.displayName }
        val prompt = """
Write a polite, concise Fiverr order delivery message for client "${project.clientName}" (Order #${project.fiverrOrderNo.ifBlank { "N/A" }}).
Mention:
- Cleaned and analyzed file: ${project.originalFileName}
- Applied $activeCount verified data improvements
- Included formats: $formatsList
- Invite them to message if they need any revisions.
Do NOT mention any AI tool names.
""".trimIndent()

        val response = runWithFallback(prompt, settings, project.aiProviderMode)
        return if (response.text != null) {
            AiNarrativeResult(response.text, response.providerName, false, response.switchToast)
        } else {
            AiNarrativeResult(
                text = buildOfflineDeliveryMessage(project, activeCount, formatsList),
                providerUsed = "Offline Template",
                usedFallbackOffline = true,
                switchToastMessage = response.switchToast,
                errorDetail = response.errorDetail
            )
        }
    }

    /**
     * Offline keyword understanding for English + Urdu client instructions.
     */
    fun suggestWorkersFromInstructions(instructions: String): Set<WorkerName>? {
        val text = instructions.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null
        val matched = mutableSetOf(WorkerName.ENTRY, WorkerName.STATISTICS, WorkerName.CHECK)
        if (listOf("clean", "dup", "empty", "missing", "صاف", "خالی", "ڈپلیکیٹ").any { text.contains(it) }) {
            matched.add(WorkerName.CLEANING)
            matched.add(WorkerName.FORMATTING)
        }
        if (listOf("format", "date", "price", "currency", "تاریخ", "قیمت").any { text.contains(it) }) {
            matched.add(WorkerName.FORMATTING)
        }
        if (listOf("analy", "summary", "city", "top", "report", "تجزیہ", "شہر", "رپورٹ", "خلاصہ").any { text.contains(it) }) {
            matched.add(WorkerName.ANALYSIS)
            matched.add(WorkerName.STATISTICS)
        }
        if (listOf("graph", "chart", "plot", "visual", "گراف", "چارٹ").any { text.contains(it) }) {
            matched.add(WorkerName.GRAPH)
        }
        if (listOf("dash", "kpi", "executive", "ڈیش").any { text.contains(it) }) {
            matched.add(WorkerName.DASHBOARD)
            matched.add(WorkerName.GRAPH)
            matched.add(WorkerName.ANALYSIS)
            matched.add(WorkerName.STATISTICS)
        }
        if (listOf("predict", "forecast", "future", "next", "پیشگوئی", "مستقبل").any { text.contains(it) }) {
            matched.add(WorkerName.PREDICTION)
        }
        if (listOf("everything", "all", "full", "complete", "سب", "مکمل").any { text.contains(it) }) {
            return WorkerName.entries.toSet()
        }
        return if (matched.size > 2) matched else null
    }

    fun buildOfflineTemplateReport(
        project: StudioProject,
        output: PipelineOutput,
        activeChangeDescriptions: List<String>
    ): String {
        val isUrdu = project.reportLanguage == "ur"
        val analysis = output.analysis
        val primaryStat = output.stats.firstOrNull { it.column == analysis?.primaryNumericColumn }
            ?: output.stats.firstOrNull()

        return if (isUrdu) {
            buildString {
                appendLine("خلاصہ رپورٹ — ${project.clientName}")
                appendLine()
                appendLine("1. ڈیٹا کی تیاری:")
                appendLine("فائل '${project.originalFileName}' کے ${output.beforeFrame.rowCount} ریکارڈز کا جائزہ لیا گیا۔ حتمی صاف شدہ ڈیٹا میں ${output.afterFrame.rowCount} قطاریں اور ${output.afterFrame.colCount} کالم شامل ہیں۔ کل ${activeChangeDescriptions.size} تبدیلیاں لاگو کی گئیں۔")
                appendLine()
                appendLine("2. اہم نتائج:")
                if (primaryStat != null) {
                    appendLine("• کل (${primaryStat.column}): ${ValueParsers.formatExact(primaryStat.sum)}")
                    appendLine("• اوسط: ${ValueParsers.formatExact(primaryStat.mean)} | میڈین: ${ValueParsers.formatExact(primaryStat.median)}")
                    primaryStat.growthPercent?.let {
                        appendLine("• مجموعی گروتھ: ${String.format(Locale.ROOT, "%+.1f%%", it)}")
                    }
                }
                if (analysis != null) {
                    appendLine("• بہترین کارکردگی: ${analysis.bestPerformer}")
                    appendLine("• رجحان: ${analysis.trendDirection}")
                }
                output.prediction?.let { pred ->
                    appendLine("• اگلے دور کی پیشگوئی: ${pred.forecasts.joinToString(", ") { "${it.first}: ${ValueParsers.formatCompact(it.second)}" }} (${pred.confidence.label} اعتماد)")
                }
                appendLine()
                appendLine("3. اگلا قدم:")
                appendLine("تیار کردہ ایکسل اور پی ڈی ایف رپورٹس کلائنٹ کے ساتھ شیئر کرنے کے لیے تیار ہیں۔")
            }.trim()
        } else {
            buildString {
                appendLine("Executive Summary — ${project.clientName}")
                appendLine()
                appendLine("1. Data Preparation:")
                appendLine("Processed '${project.originalFileName}' (${output.beforeFrame.rowCount} raw rows to ${output.afterFrame.rowCount} verified rows across ${output.afterFrame.colCount} columns). Applied ${activeChangeDescriptions.size} reviewed improvements. Original source file remained untouched.")
                appendLine()
                appendLine("2. Key Findings:")
                if (primaryStat != null) {
                    appendLine("• Total ${ValueParsers.toTitleCase(primaryStat.column.replace('_', ' '))}: ${ValueParsers.formatExact(primaryStat.sum)}")
                    appendLine("• Average: ${ValueParsers.formatExact(primaryStat.mean)} | Median: ${ValueParsers.formatExact(primaryStat.median)} | Range: ${ValueParsers.formatExact(primaryStat.min)} – ${ValueParsers.formatExact(primaryStat.max)}")
                    primaryStat.growthPercent?.let {
                        appendLine("• Period Growth (First vs Last): ${String.format(Locale.ROOT, "%+.1f%%", it)}")
                    }
                }
                if (analysis != null) {
                    appendLine("• Domain Detected: ${analysis.domain}")
                    appendLine("• Top Performer: ${analysis.bestPerformer}")
                    appendLine("• Overall Trend: ${analysis.trendDirection}")
                }
                output.prediction?.let { pred ->
                    appendLine("• Forecast (${pred.confidence.label} confidence, R²=${String.format(Locale.ROOT, "%.2f", pred.rSquared)}): ${pred.forecasts.joinToString(" | ") { "${it.first}: ${ValueParsers.formatCompact(it.second)}" }}")
                }
                appendLine()
                appendLine("3. Recommendation:")
                val openWarnCount = output.warnings.count { !it.fixed }
                if (openWarnCount > 0) {
                    appendLine("Review the accompanying charts and summary table for top-performing segments, and address the $openWarnCount flagged data warning(s) if additional source verification is needed.")
                } else {
                    appendLine("Review the accompanying charts and summary table for top-performing segments; no unresolved data warnings remain.")
                }
            }.trim()
        }
    }

    fun buildOfflineDeliveryMessage(
        project: StudioProject,
        activeChanges: Int,
        formatsList: String
    ): String {
        val orderPart = if (project.fiverrOrderNo.isNotBlank()) " (Order #${project.fiverrOrderNo})" else ""
        return """Hi ${project.clientName},

Thank you for your order$orderPart! I have completed the work on your file (${project.originalFileName}).

Summary of what is delivered:
• $activeChanges verified data cleaning & analysis steps completed
• Deliverables prepared in: $formatsList
• Clean, formatted dataset with summary insights and visual charts

Please review everything carefully and let me know if you need any adjustments or revisions — I'm happy to help!

Best regards"""
    }

    private data class FallbackRunResult(
        val text: String?,
        val providerName: String,
        val switchToast: String?,
        val errorDetail: String? = null
    )

    private suspend fun runWithFallback(
        prompt: String,
        settings: AppSettings,
        requestedMode: AiProviderMode
    ): FallbackRunResult {
        val effectiveMode = if (requestedMode == AiProviderMode.AUTO) settings.aiProviderMode else requestedMode
        if (effectiveMode == AiProviderMode.NONE) {
            return FallbackRunResult(null, "Offline Template", null)
        }

        // 1. Built-in Gemini AI (Firebase AI Logic — no API key needed!)
        if (effectiveMode == AiProviderMode.AUTO || effectiveMode == AiProviderMode.GEMINI) {
            try {
                val text = streamBuiltInGemini(prompt) {}
                if (text.isNotBlank()) {
                    return FallbackRunResult(text, "Built-in Gemini AI", null)
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.w(TAG, "Built-in Gemini timed out", e)
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.e(TAG, "Built-in Gemini failed", e)
                if (effectiveMode == AiProviderMode.GEMINI || !settings.autoFallback) {
                    return FallbackRunResult(null, "Offline Template", null, e.localizedMessage)
                }
            }
        }

        // 2. Optional custom BYO providers (OpenAI -> DeepSeek -> Claude -> custom Gemini key) if configured
        val customCandidates = when (effectiveMode) {
            AiProviderMode.OPENAI -> listOf(ActiveAiProvider.OPENAI to settings.openaiKey)
            AiProviderMode.DEEPSEEK -> listOf(ActiveAiProvider.DEEPSEEK to settings.deepseekKey)
            AiProviderMode.CLAUDE -> listOf(ActiveAiProvider.CLAUDE to settings.claudeKey)
            AiProviderMode.AUTO -> listOf(
                ActiveAiProvider.OPENAI to settings.openaiKey,
                ActiveAiProvider.DEEPSEEK to settings.deepseekKey,
                ActiveAiProvider.CLAUDE to settings.claudeKey,
                ActiveAiProvider.GEMINI to settings.geminiKey
            )
            else -> emptyList()
        }.filter { it.second.isNotBlank() }

        var lastFailed: String? = null
        var lastError: String? = null
        for ((index, pair) in customCandidates.withIndex()) {
            val (provider, key) = pair
            if (index > 0 && !settings.autoFallback) break
            val res = withContext(Dispatchers.IO) {
                callOptionalCustomProvider(provider, key.trim(), prompt)
            }
            if (res.isSuccess && !res.text.isNullOrBlank()) {
                val toast = if (effectiveMode == AiProviderMode.AUTO) {
                    "Switched to ${provider.displayName}."
                } else null
                return FallbackRunResult(res.text.trim(), provider.displayName, toast)
            }
            lastFailed = provider.displayName
            lastError = res.errorMessage
        }

        val toast = if (lastFailed != null) "$lastFailed unavailable. Using offline basic mode." else null
        return FallbackRunResult(null, "Offline Template", toast, lastError)
    }

    private data class ProviderCallResult(
        val isSuccess: Boolean,
        val text: String? = null,
        val errorMessage: String? = null,
        val quotaExceeded: Boolean = false
    )

    private fun callOptionalCustomProvider(provider: ActiveAiProvider, apiKey: String, prompt: String): ProviderCallResult {
        return runCatching {
            val request = when (provider) {
                ActiveAiProvider.OPENAI -> {
                    val bodyJson = JSONObject().apply {
                        put("model", "gpt-4o-mini")
                        put(
                            "messages", JSONArray().put(
                                JSONObject().put("role", "user").put("content", prompt)
                            )
                        )
                    }
                    Request.Builder()
                        .url("https://api.openai.com/v1/chat/completions")
                        .addHeader("Authorization", "Bearer $apiKey")
                        .post(bodyJson.toString().toRequestBody(jsonMedia))
                        .build()
                }
                ActiveAiProvider.DEEPSEEK -> {
                    val bodyJson = JSONObject().apply {
                        put("model", "deepseek-chat")
                        put(
                            "messages", JSONArray().put(
                                JSONObject().put("role", "user").put("content", prompt)
                            )
                        )
                    }
                    Request.Builder()
                        .url("https://api.deepseek.com/v1/chat/completions")
                        .addHeader("Authorization", "Bearer $apiKey")
                        .post(bodyJson.toString().toRequestBody(jsonMedia))
                        .build()
                }
                ActiveAiProvider.CLAUDE -> {
                    val bodyJson = JSONObject().apply {
                        put("model", "claude-3-5-sonnet-latest")
                        put("max_tokens", 700)
                        put(
                            "messages", JSONArray().put(
                                JSONObject().put("role", "user").put("content", prompt)
                            )
                        )
                    }
                    Request.Builder()
                        .url("https://api.anthropic.com/v1/messages")
                        .addHeader("x-api-key", apiKey)
                        .addHeader("anthropic-version", "2023-06-01")
                        .post(bodyJson.toString().toRequestBody(jsonMedia))
                        .build()
                }
                ActiveAiProvider.GEMINI -> {
                    val bodyJson = JSONObject().apply {
                        put(
                            "contents", JSONArray().put(
                                JSONObject().put(
                                    "parts", JSONArray().put(JSONObject().put("text", prompt))
                                )
                            )
                        )
                    }
                    Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                        .post(bodyJson.toString().toRequestBody(jsonMedia))
                        .build()
                }
            }

            client.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 429) {
                    return ProviderCallResult(false, errorMessage = "Quota exceeded (HTTP 429)", quotaExceeded = true)
                }
                if (!resp.isSuccessful) {
                    return ProviderCallResult(false, errorMessage = "HTTP ${resp.code}: ${raw.take(120)}")
                }
                val json = JSONObject(raw)
                val extracted = when (provider) {
                    ActiveAiProvider.OPENAI, ActiveAiProvider.DEEPSEEK -> json.optJSONArray("choices")
                        ?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                    ActiveAiProvider.CLAUDE -> json.optJSONArray("content")
                        ?.optJSONObject(0)?.optString("text")
                    ActiveAiProvider.GEMINI -> json.optJSONArray("candidates")
                        ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                        ?.optJSONObject(0)?.optString("text")
                }
                if (!extracted.isNullOrBlank()) {
                    ProviderCallResult(true, text = extracted)
                } else {
                    ProviderCallResult(false, errorMessage = "Empty response from ${provider.displayName}")
                }
            }
        }.getOrElse { e ->
            ProviderCallResult(false, errorMessage = e.message ?: "Network error")
        }
    }

    private fun buildWorkerFactsBlock(
        project: StudioProject,
        output: PipelineOutput,
        activeChanges: List<String>
    ): String = buildString {
        appendLine("Client: ${project.clientName}")
        appendLine("File: ${project.originalFileName}")
        appendLine("Original rows: ${output.beforeFrame.rowCount}")
        appendLine("Cleaned rows: ${output.afterFrame.rowCount}")
        appendLine("Columns: ${output.afterFrame.columns.joinToString(", ")}")
        output.analysis?.let { a ->
            appendLine("Domain: ${a.domain}")
            appendLine("Best performer: ${a.bestPerformer}")
            appendLine("Worst performer: ${a.worstPerformer}")
            appendLine("Trend direction: ${a.trendDirection}")
            a.topItemsByCategory.entries.take(5).forEach { (catCol, items) ->
                val summary = items.take(8).joinToString(", ") {
                    "${it.label}=${ValueParsers.formatExact(it.value)} (${String.format(Locale.ROOT, "%.1f%%", it.sharePercent)})"
                }
                appendLine("Top $catCol: $summary")
            }
        }
        output.stats.take(20).forEach { s ->
            appendLine("Stats(${s.column}): count=${s.count}, sum=${ValueParsers.formatExact(s.sum)}, mean=${ValueParsers.formatExact(s.mean)}, median=${ValueParsers.formatExact(s.median)}, min=${ValueParsers.formatExact(s.min)}, max=${ValueParsers.formatExact(s.max)}, stdDev=${ValueParsers.formatExact(s.stdDev)}, growth=${s.growthPercent?.let { String.format(Locale.ROOT, "%.1f%%", it) } ?: "N/A"}")
        }
        output.prediction?.let { p ->
            appendLine("Forecast (${p.confidence.label}, R2=${String.format(Locale.ROOT, "%.2f", p.rSquared)}): ${p.forecasts.joinToString(", ") { "${it.first}=${ValueParsers.formatExact(it.second)}" }}")
        }
        output.mlReport?.let { ml ->
            if (ml.correlations.isNotEmpty()) {
                val corrs = ml.correlations.take(3).joinToString("; ") { "${it.colA} vs ${it.colB} r=${String.format(Locale.ROOT, "%.2f", it.r)} (${it.strength})" }
                appendLine("ML Correlations: $corrs")
            }
            ml.bestBooster?.let { b ->
                appendLine("ML Best Model (${b.boosterType.label}): target=${b.targetColumn}, R2=${String.format(Locale.ROOT, "%.2f", b.rSquared)}, topFeatures=${b.topFeatures.take(3).joinToString(", ") { it.first }}")
            }
            ml.clustering?.let { cl ->
                appendLine("ML Clusters (k=${cl.k}): ${cl.clusters.take(4).joinToString("; ") { "${it.label} (${it.count} rows)" }}")
            }
            if (ml.anomalies.isNotEmpty()) {
                appendLine("ML Anomalies detected: ${ml.anomalies.size}")
            }
        }
        output.finalQaReport?.let { qa ->
            appendLine("Final QA Score: ${qa.overallScore}/100 (Grade ${qa.grade}, Approved=${qa.approved})")
        }
        appendLine("Applied Changes (${activeChanges.size}):")
        activeChanges.take(15).forEach { appendLine("- $it") }
        if (output.warnings.isNotEmpty()) {
            appendLine("Warnings (${output.warnings.size}): ${output.warnings.take(5).joinToString("; ") { it.message }}")
        }
    }
}
