package com.example.workers

import com.example.model.DataFrame
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

data class CorrelationPair(
    val colA: String,
    val colB: String,
    val r: Double,
    val strength: String
)

data class RegressionModelResult(
    val featureColumn: String,
    val targetColumn: String,
    val slope: Double,
    val intercept: Double,
    val rSquared: Double,
    val rmse: Double,
    val sampleCount: Int,
    val summaryEn: String,
    val summaryUr: String
)

data class ClusterSegment(
    val clusterId: Int,
    val label: String,
    val count: Int,
    val sharePercent: Double,
    val centroidSummary: String
)

data class ClusteringResult(
    val featureColumns: List<String>,
    val k: Int,
    val clusters: List<ClusterSegment>,
    val inertia: Double,
    val summaryEn: String,
    val summaryUr: String
)

data class AnomalyPoint(
    val rowNumber: Int,
    val column: String,
    val value: String,
    val zScore: Double
)

data class MlLabReport(
    val numericColumnsAnalyzed: List<String>,
    val correlations: List<CorrelationPair>,
    val regression: RegressionModelResult?,
    val clustering: ClusteringResult?,
    val anomalies: List<AnomalyPoint>,
    val executiveTakeawaysEn: List<String>,
    val executiveTakeawaysUr: List<String>
)

/**
 * Pure-Kotlin Machine Learning & Statistical Science Engine.
 * Runs 100% locally inside the app on the cleaned working DataFrame
 * (the sacred original file is never modified).
 */
object MlEngine {

    fun analyze(frame: DataFrame): MlLabReport {
        if (frame.columns.isEmpty() || frame.rows.size < 4) {
            return MlLabReport(
                numericColumnsAnalyzed = emptyList(),
                correlations = emptyList(),
                regression = null,
                clustering = null,
                anomalies = emptyList(),
                executiveTakeawaysEn = listOf("Need at least 4 rows to train correlation, regression, and clustering models."),
                executiveTakeawaysUr = listOf("مشین لرننگ ماڈلز چلانے کے لیے کم از کم 4 قطاریں ضروری ہیں۔")
            )
        }

        // Extract clean numeric column vectors aligned by row index (null if missing/non-numeric)
        val numericCols = mutableListOf<String>()
        val vectors = mutableMapOf<String, List<Double?>>()
        for ((cIdx, col) in frame.columns.withIndex()) {
            val parsed = frame.rows.map { r -> ValueParsers.parseNumber(r.getOrNull(cIdx).orEmpty()) }
            val validCount = parsed.count { it != null }
            val uniqueCount = parsed.filterNotNull().toSet().size
            if (validCount >= (frame.rowCount * 0.6).coerceAtLeast(4.0) && uniqueCount >= 2) {
                numericCols.add(col)
                vectors[col] = parsed
            }
        }

        if (numericCols.isEmpty()) {
            return MlLabReport(
                numericColumnsAnalyzed = emptyList(),
                correlations = emptyList(),
                regression = null,
                clustering = null,
                anomalies = emptyList(),
                executiveTakeawaysEn = listOf("No numeric feature columns detected for ML modeling."),
                executiveTakeawaysUr = listOf("مشین لرننگ ماڈل کے لیے عددی (numeric) کالم نہیں ملے۔")
            )
        }

        // 1. Pearson Correlation Matrix
        val correlations = mutableListOf<CorrelationPair>()
        for (i in 0 until numericCols.size) {
            for (j in i + 1 until numericCols.size) {
                val colA = numericCols[i]
                val colB = numericCols[j]
                val paired = pairValues(vectors[colA]!!, vectors[colB]!!)
                if (paired.size >= 4) {
                    val r = pearson(paired)
                    if (!r.isNaN()) {
                        val absR = abs(r)
                        val strength = when {
                            absR >= 0.75 -> "Strong"
                            absR >= 0.45 -> "Moderate"
                            else -> "Weak"
                        }
                        correlations.add(CorrelationPair(colA, colB, r, strength))
                    }
                }
            }
        }
        val sortedCorr = correlations.sortedByDescending { abs(it.r) }.take(8)

        // 2. Best Feature -> Target Linear Regression Model
        val regression = buildBestRegression(sortedCorr, vectors)

        // 3. K-Means++ Clustering (Customer/Record Segmentation)
        val clustering = buildKMeansClustering(numericCols.take(4), vectors, frame.rowCount)

        // 4. Z-Score Statistical Anomaly Detection
        val anomalies = detectAnomalies(numericCols, vectors)

        // 5. Data Scientist Plain-Language Takeaways
        val takeawaysEn = mutableListOf<String>()
        val takeawaysUr = mutableListOf<String>()
        sortedCorr.firstOrNull()?.let { top ->
            val dirEn = if (top.r >= 0) "positive" else "negative"
            val dirUr = if (top.r >= 0) "مثبت" else "منفی"
            takeawaysEn.add("${top.strength} $dirEn relationship between '${top.colA}' and '${top.colB}' (r = ${fmt2(top.r)}).")
            takeawaysUr.add("'${top.colA}' اور '${top.colB}' کے درمیان ${if (top.strength == "Strong") "مضبوط" else if (top.strength == "Moderate") "درمیانہ" else "کمزور"} $dirUr تعلق ہے (r = ${fmt2(top.r)})۔")
        }
        regression?.let { reg ->
            takeawaysEn.add(reg.summaryEn)
            takeawaysUr.add(reg.summaryUr)
        }
        clustering?.let { cl ->
            takeawaysEn.add(cl.summaryEn)
            takeawaysUr.add(cl.summaryUr)
        }
        if (anomalies.isNotEmpty()) {
            takeawaysEn.add("Flagged ${anomalies.size} statistical anomaly value(s) across numeric features (|Z| ≥ 2.8).")
            takeawaysUr.add("${anomalies.size} غیر معمولی قدریں (Anomalies) پکڑی گئی ہیں جن کی جانچ فائدہ مند ہے۔")
        }

        return MlLabReport(
            numericColumnsAnalyzed = numericCols,
            correlations = sortedCorr,
            regression = regression,
            clustering = clustering,
            anomalies = anomalies.take(12),
            executiveTakeawaysEn = takeawaysEn,
            executiveTakeawaysUr = takeawaysUr
        )
    }

    private fun buildBestRegression(
        correlations: List<CorrelationPair>,
        vectors: Map<String, List<Double?>>
    ): RegressionModelResult? {
        val best = correlations.firstOrNull { abs(it.r) >= 0.2 } ?: return null
        val targetCol = best.colB
        val featureCol = best.colA
        val paired = pairValues(vectors[featureCol]!!, vectors[targetCol]!!)
        if (paired.size < 4) return null

        val meanX = paired.map { it.first }.average()
        val meanY = paired.map { it.second }.average()
        var num = 0.0
        var den = 0.0
        for ((x, y) in paired) {
            num += (x - meanX) * (y - meanY)
            den += (x - meanX) * (x - meanX)
        }
        if (den <= 1e-12) return null

        val slope = num / den
        val intercept = meanY - slope * meanX

        var ssRes = 0.0
        var ssTot = 0.0
        for ((x, y) in paired) {
            val pred = slope * x + intercept
            val err = y - pred
            ssRes += err * err
            ssTot += (y - meanY) * (y - meanY)
        }
        val r2 = if (ssTot > 1e-12) (1.0 - ssRes / ssTot).coerceIn(0.0, 1.0) else 0.0
        val rmse = sqrt(ssRes / paired.size)
        val pctExplained = (r2 * 100.0).toInt()

        val summaryEn = "Linear model: '$featureCol' explains $pctExplained% of variation in '$targetCol' (R² = ${fmt2(r2)}, RMSE = ${ValueParsers.formatCompact(rmse)})."
        val summaryUr = "لینئیر ریگریشن ماڈل: '$featureCol'، '$targetCol' میں $pctExplained% تبدیلی کی وضاحت کرتا ہے (R² = ${fmt2(r2)})۔"

        return RegressionModelResult(
            featureColumn = featureCol,
            targetColumn = targetCol,
            slope = slope,
            intercept = intercept,
            rSquared = r2,
            rmse = rmse,
            sampleCount = paired.size,
            summaryEn = summaryEn,
            summaryUr = summaryUr
        )
    }

    private fun buildKMeansClustering(
        features: List<String>,
        vectors: Map<String, List<Double?>>,
        rowCount: Int
    ): ClusteringResult? {
        if (features.isEmpty()) return null
        val rows = mutableListOf<DoubleArray>()
        for (rIdx in 0 until rowCount) {
            val vals = DoubleArray(features.size)
            var complete = true
            for (fIdx in features.indices) {
                val v = vectors[features[fIdx]]?.getOrNull(rIdx)
                if (v == null) {
                    complete = false
                    break
                }
                vals[fIdx] = v
            }
            if (complete) rows.add(vals)
        }
        val k = when {
            rows.size >= 12 -> 3
            rows.size >= 6 -> 2
            else -> return null
        }

        // Standardize features (z-score) so large-scale columns don't dominate distances
        val dims = features.size
        val means = DoubleArray(dims) { d -> rows.map { it[d] }.average() }
        val stds = DoubleArray(dims) { d ->
            val m = means[d]
            val sd = sqrt(rows.map { (it[d] - m) * (it[d] - m) }.average())
            if (sd > 1e-9) sd else 1.0
        }
        val scaled = rows.map { row ->
            DoubleArray(dims) { d -> (row[d] - means[d]) / stds[d] }
        }

        // Deterministic spread-out initialization (sorted by norm)
        val sortedIndices = scaled.indices.sortedBy { idx -> scaled[idx].sumOf { it * it } }
        val centroids = Array(k) { c ->
            val pick = sortedIndices[(c * (sortedIndices.size - 1)) / (k - 1).coerceAtLeast(1)]
            scaled[pick].copyOf()
        }
        val assignments = IntArray(scaled.size) { 0 }

        repeat(15) {
            var changed = false
            for (i in scaled.indices) {
                var bestC = 0
                var bestDist = Double.MAX_VALUE
                for (c in 0 until k) {
                    val dist = sqDist(scaled[i], centroids[c])
                    if (dist < bestDist) {
                        bestDist = dist
                        bestC = c
                    }
                }
                if (assignments[i] != bestC) {
                    assignments[i] = bestC
                    changed = true
                }
            }
            for (c in 0 until k) {
                val members = scaled.indices.filter { assignments[it] == c }
                if (members.isNotEmpty()) {
                    for (d in 0 until dims) {
                        centroids[c][d] = members.map { scaled[it][d] }.average()
                    }
                }
            }
            if (!changed) return@repeat
        }

        var inertia = 0.0
        for (i in scaled.indices) {
            inertia += sqDist(scaled[i], centroids[assignments[i]])
        }

        // Build readable clusters sorted by first feature centroid mean (Low -> Mid -> High)
        val rawClusters = (0 until k).mapNotNull { c ->
            val memberIdx = scaled.indices.filter { assignments[it] == c }
            if (memberIdx.isEmpty()) return@mapNotNull null
            val avgRaw = DoubleArray(dims) { d -> memberIdx.map { rows[it][d] }.average() }
            val centSummary = features.indices.take(2).joinToString(" • ") { d ->
                "${features[d]} ≈ ${ValueParsers.formatCompact(avgRaw[d])}"
            }
            Triple(avgRaw[0], memberIdx.size, centSummary)
        }.sortedBy { it.first }

        val labels = when (rawClusters.size) {
            3 -> listOf("Low Tier", "Mid Tier", "High Tier")
            2 -> listOf("Lower Segment", "Higher Segment")
            else -> rawClusters.indices.map { "Segment ${it + 1}" }
        }

        val segments = rawClusters.mapIndexed { idx, (_, cnt, summary) ->
            ClusterSegment(
                clusterId = idx + 1,
                label = labels.getOrElse(idx) { "Segment ${idx + 1}" },
                count = cnt,
                sharePercent = (cnt.toDouble() / rows.size) * 100.0,
                centroidSummary = summary
            )
        }

        val summaryEn = "K-Means segmented ${rows.size} complete records into ${segments.size} distinct tiers based on ${features.joinToString(", ")}."
        val summaryUr = "K-Means کلسٹرنگ نے ${rows.size} ریکارڈز کو ${segments.size} واضح گروپس (Low/Mid/High) میں تقسیم کیا۔"

        return ClusteringResult(
            featureColumns = features,
            k = segments.size,
            clusters = segments,
            inertia = inertia,
            summaryEn = summaryEn,
            summaryUr = summaryUr
        )
    }

    private fun detectAnomalies(
        numericCols: List<String>,
        vectors: Map<String, List<Double?>>
    ): List<AnomalyPoint> {
        val anomalies = mutableListOf<AnomalyPoint>()
        for (col in numericCols) {
            val colVec = vectors[col] ?: continue
            val valid = colVec.filterNotNull()
            if (valid.size < 8) continue
            val mean = valid.average()
            val sd = sqrt(valid.map { (it - mean) * (it - mean) }.average())
            if (sd <= 1e-9) continue
            colVec.forEachIndexed { idx, v ->
                if (v != null) {
                    val z = (v - mean) / sd
                    if (abs(z) >= 2.8) {
                        anomalies.add(
                            AnomalyPoint(
                                rowNumber = idx + 1,
                                column = col,
                                value = ValueParsers.formatCompact(v),
                                zScore = z
                            )
                        )
                    }
                }
            }
        }
        return anomalies.sortedByDescending { abs(it.zScore) }
    }

    private fun pairValues(a: List<Double?>, b: List<Double?>): List<Pair<Double, Double>> =
        a.indices.mapNotNull { i ->
            val x = a.getOrNull(i)
            val y = b.getOrNull(i)
            if (x != null && y != null) x to y else null
        }

    private fun pearson(pairs: List<Pair<Double, Double>>): Double {
        val meanX = pairs.map { it.first }.average()
        val meanY = pairs.map { it.second }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        return if (denom <= 1e-12) 0.0 else (num / denom).coerceIn(-1.0, 1.0)
    }

    private fun sqDist(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (i in a.indices) {
            val d = a[i] - b[i]
            sum += d * d
        }
        return sum
    }

    private fun fmt2(v: Double): String = String.format(Locale.ROOT, "%.2f", v)
}
