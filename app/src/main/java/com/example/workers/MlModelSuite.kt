package com.example.workers

import com.example.model.DataFrame
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

enum class MlModelType(
    val label: String,
    val family: String,
    val bestForEn: String,
    val bestForUr: String
) {
    LINEAR_OLS(
        label = "Linear Regression (OLS)",
        family = "Linear",
        bestForEn = "Fast, explainable straight-line relationships",
        bestForUr = "سادہ اور سیدھے تعلق والے ڈیٹا کے لیے بہترین"
    ),
    RIDGE_L2(
        label = "Ridge Regression (L2)",
        family = "Regularized Linear",
        bestForEn = "Multi-feature numeric data with correlated columns",
        bestForUr = "آپس میں جڑے ہوئے کئی عددی کالمز کے لیے موزوں"
    ),
    LASSO_L1(
        label = "Lasso Regression (L1)",
        family = "Sparse Linear",
        bestForEn = "Automatic feature selection & dropping noisy columns",
        bestForUr = "غیر ضروری کالمز نظر انداز کر کے اہم فیچرز چننے کے لیے"
    ),
    POLYNOMIAL_DEG2(
        label = "Polynomial Regression (Deg-2)",
        family = "Non-Linear",
        bestForEn = "Curved growth, saturation & non-linear trends",
        bestForUr = "مڑے ہوئے یا تیزی سے بڑھتے رجحانات کے لیے"
    ),
    DECISION_TREE(
        label = "Decision Tree (CART)",
        family = "Tree",
        bestForEn = "Clear if/else rules & threshold-based patterns",
        bestForUr = "واضح اصولوں اور شرائط پر مبنی فیصلوں کے لیے"
    ),
    RANDOM_FOREST(
        label = "Random Forest (15 Trees)",
        family = "Ensemble",
        bestForEn = "High stability against noise, outliers & variance",
        bestForUr = "شور اور غیر معمولی قدروں والے ڈیٹا میں مستحکم نتائج"
    ),
    KNN_WEIGHTED(
        label = "K-Nearest Neighbors (k=5)",
        family = "Instance-Based",
        bestForEn = "Local similarity clusters & neighborhood matching",
        bestForUr = "ایک جیسے ریکارڈز کے گروپس سے پیشگوئی کے لیے"
    ),
    HIST_GBDT_LIGHT(
        label = "LightGBM-Style Hist GBDT (built-in)",
        family = "Boosting (Built-in)",
        bestForEn = "Fast, accurate modeling on large tabular datasets (pure Kotlin, not native LightGBM)",
        bestForUr = "بڑے ڈیٹا سیٹس پر تیز اور درست پیشگوئی (بلٹ اِن ماڈل)"
    ),
    REG_GBDT_XGB(
        label = "XGBoost-Style Reg. GBDT (built-in)",
        family = "Boosting (Built-in)",
        bestForEn = "All-round champion for structured business tables (pure Kotlin, not native XGBoost)",
        bestForUr = "زیادہ تر بزنس اور سیلز ٹیبلز کے لیے آل راؤنڈر (بلٹ اِن ماڈل)"
    ),
    CAT_NATIVE_BOOST(
        label = "CatBoost-Style Cat GBDT (built-in)",
        family = "Boosting (Built-in)",
        bestForEn = "Datasets rich in category/text columns (pure Kotlin, not native CatBoost)",
        bestForUr = "کیٹیگری اور ٹیکسٹ کالمز زیادہ ہونے پر بہترین (بلٹ اِن ماڈل)"
    )
}

data class MlModelEvaluation(
    val rank: Int,
    val modelType: MlModelType,
    val targetColumn: String,
    val trainCount: Int,
    val testCount: Int,
    val rSquared: Double,
    val rmse: Double,
    val mae: Double,
    val accuracyPercent: Int,
    val isRecommended: Boolean,
    val topFeatures: List<Pair<String, Double>> = emptyList()
) {
    val bestForEn: String get() = modelType.bestForEn
    val bestForUr: String get() = modelType.bestForUr
}

data class AutoMlTournamentResult(
    val targetColumn: String,
    val evaluations: List<MlModelEvaluation>,
    val recommended: MlModelEvaluation,
    val reasonEn: String,
    val reasonUr: String,
    val datasetSignalsEn: List<String>,
    val datasetSignalsUr: List<String>
)

/**
 * Pure-Kotlin AutoML Model Tournament & Recommender.
 * Evaluates 10 distinct ML algorithms on the exact same 80/20 holdout split,
 * ranks them by Test R² (tie-broken by lower RMSE), and explains why the
 * #1 model is recommended for this dataset.
 */
object MlModelSuite {

    private data class SplitData(
        val featureNames: List<String>,
        val xTrain: Array<DoubleArray>, // [rows][features] standardized
        val xTest: Array<DoubleArray>,  // [rows][features] standardized
        val yTrain: DoubleArray,
        val yTest: DoubleArray
    )

    private data class TreeNode(
        val isLeaf: Boolean,
        val value: Double = 0.0,
        val featureIdx: Int = -1,
        val threshold: Double = 0.0,
        val left: TreeNode? = null,
        val right: TreeNode? = null
    )

    fun runTournament(
        frame: DataFrame,
        targetCol: String,
        profiles: List<ClassifiedColumnProfile> = emptyList(),
        existingBoosters: List<BoosterModelResult> = emptyList()
    ): AutoMlTournamentResult? {
        val split = prepareSplit(frame, targetCol) ?: return null
        val nTrain = split.yTrain.size
        val nTest = split.yTest.size
        val nFeat = split.featureNames.size
        if (nTrain < 6 || nTest < 2 || nFeat < 1) return null

        val rawResults = mutableListOf<MlModelEvaluation>()

        fun record(type: MlModelType, preds: DoubleArray, topFeats: List<Pair<String, Double>> = emptyList()) {
            val (r2, rmse, mae) = scorePredictions(split.yTest, preds)
            if (r2.isFinite() && rmse.isFinite() && mae.isFinite()) {
                rawResults.add(
                    MlModelEvaluation(
                        rank = 0,
                        modelType = type,
                        targetColumn = targetCol,
                        trainCount = nTrain,
                        testCount = nTest,
                        rSquared = r2,
                        rmse = rmse,
                        mae = mae,
                        accuracyPercent = (r2 * 100.0).toInt().coerceIn(0, 100),
                        isRecommended = false,
                        topFeatures = topFeats
                    )
                )
            }
        }

        // 1. Ordinary Least Squares (tiny stabilizer prevents singular matrix)
        runCatching {
            val (weights, bias, feats) = fitRidge(split.xTrain, split.yTrain, lambda = 1e-4, split.featureNames)
            record(MlModelType.LINEAR_OLS, predictLinear(split.xTest, weights, bias), feats)
        }

        // 2. Ridge Regression (L2 regularized)
        runCatching {
            val (weights, bias, feats) = fitRidge(split.xTrain, split.yTrain, lambda = 2.5, split.featureNames)
            record(MlModelType.RIDGE_L2, predictLinear(split.xTest, weights, bias), feats)
        }

        // 3. Lasso Regression (L1 coordinate descent)
        runCatching {
            val (weights, bias, feats) = fitLasso(split.xTrain, split.yTrain, alpha = 0.08, split.featureNames)
            record(MlModelType.LASSO_L1, predictLinear(split.xTest, weights, bias), feats)
        }

        // 4. Polynomial Regression (Degree 2 on up to 3 top features)
        runCatching {
            val polyCols = minOf(nFeat, 3)
            val xTrPoly = expandPolyDeg2(split.xTrain, polyCols)
            val xTePoly = expandPolyDeg2(split.xTest, polyCols)
            val (weights, bias, _) = fitRidge(xTrPoly, split.yTrain, lambda = 1.5, emptyList())
            record(MlModelType.POLYNOMIAL_DEG2, predictLinear(xTePoly, weights, bias))
        }

        // 5. Decision Tree Regressor (Depth-3 CART)
        runCatching {
            val allFeats = (0 until nFeat).toList()
            val allRows = (0 until nTrain).toList()
            val gains = DoubleArray(nFeat)
            val tree = buildTree(split.xTrain, split.yTrain, allRows, allFeats, depth = 0, maxDepth = 3, minLeaf = 3, gains = gains)
            val preds = DoubleArray(nTest) { i -> evalTree(tree, split.xTest[i]) }
            record(MlModelType.DECISION_TREE, preds, gainsToTopFeatures(gains, split.featureNames))
        }

        // 6. Random Forest Regressor (15 bagged depth-3 trees)
        runCatching {
            val rng = Random(42)
            val nTrees = 15
            val aggPreds = DoubleArray(nTest)
            val gains = DoubleArray(nFeat)
            val featSubSize = maxOf(1, sqrt(nFeat.toDouble()).toInt().coerceAtLeast(minOf(2, nFeat)))
            repeat(nTrees) {
                val bootRows = List(nTrain) { rng.nextInt(nTrain) }
                val subFeats = (0 until nFeat).shuffled(rng).take(featSubSize)
                val tree = buildTree(split.xTrain, split.yTrain, bootRows, subFeats, depth = 0, maxDepth = 3, minLeaf = 2, gains = gains)
                for (i in 0 until nTest) aggPreds[i] += evalTree(tree, split.xTest[i])
            }
            for (i in 0 until nTest) aggPreds[i] /= nTrees.toDouble()
            record(MlModelType.RANDOM_FOREST, aggPreds, gainsToTopFeatures(gains, split.featureNames))
        }

        // 7. K-Nearest Neighbors (k=5 distance-weighted)
        runCatching {
            val k = minOf(5, nTrain).coerceAtLeast(1)
            val preds = predictKnn(split.xTrain, split.yTrain, split.xTest, k)
            record(MlModelType.KNN_WEIGHTED, preds)
        }

        // 8-10. All 3 GBDT Booster Families (LightGBM, XGBoost, CatBoost styles)
        val boosterMap = existingBoosters.associateBy { it.boosterType }.toMutableMap()
        BoosterType.entries.forEach { bType ->
            if (!boosterMap.containsKey(bType)) {
                runCatching {
                    boosterMap[bType] = MlEngine.trainPredictor(frame, targetCol, bType)
                }
            }
        }
        boosterMap.values.forEach { b ->
            val mType = when (b.boosterType) {
                BoosterType.HIST_GBDT_LIGHT -> MlModelType.HIST_GBDT_LIGHT
                BoosterType.REG_GBDT_XGB -> MlModelType.REG_GBDT_XGB
                BoosterType.CAT_NATIVE_BOOST -> MlModelType.CAT_NATIVE_BOOST
            }
            rawResults.add(
                MlModelEvaluation(
                    rank = 0,
                    modelType = mType,
                    targetColumn = targetCol,
                    trainCount = b.trainCount,
                    testCount = b.testCount,
                    rSquared = b.rSquared,
                    rmse = b.rmse,
                    mae = b.mae,
                    accuracyPercent = (b.rSquared * 100.0).toInt().coerceIn(0, 100),
                    isRecommended = false,
                    topFeatures = b.topFeatures
                )
            )
        }

        if (rawResults.isEmpty()) return null

        // Rank by highest Test R², tie-break by lowest RMSE
        val ranked = rawResults
            .sortedWith(compareByDescending<MlModelEvaluation> { it.rSquared }.thenBy { it.rmse })
            .mapIndexed { idx, ev ->
                ev.copy(rank = idx + 1, isRecommended = idx == 0)
            }

        val winner = ranked.first()
        val linearBaseline = ranked.firstOrNull { it.modelType == MlModelType.LINEAR_OLS }
        val catCount = profiles.count { it.semanticType == CellSemanticType.CATEGORY }
        val totalCols = profiles.size.coerceAtLeast(frame.colCount).coerceAtLeast(1)
        val catSharePct = ((catCount.toDouble() / totalCols) * 100.0).toInt()
        val liftOverLinear = if (linearBaseline != null && winner.modelType != MlModelType.LINEAR_OLS) {
            ((winner.rSquared - linearBaseline.rSquared) * 100.0).toInt()
        } else 0

        val signalsEn = buildList {
            add("${frame.rowCount} rows")
            add("$nFeat features")
            if (catSharePct >= 30) add("$catSharePct% categorical cols")
            if (frame.rowCount >= 500) add("Large dataset") else add("Compact dataset")
            if (liftOverLinear >= 5) add("Non-linear pattern (+${liftOverLinear}% lift)")
            else if (linearBaseline != null && linearBaseline.rSquared >= 0.85) add("Strong linear signal")
        }
        val signalsUr = buildList {
            add("${frame.rowCount} قطاریں")
            add("$nFeat فیچرز")
            if (catSharePct >= 30) add("$catSharePct% کیٹیگری کالمز")
            if (frame.rowCount >= 500) add("بڑا ڈیٹا سیٹ") else add("مختصر ڈیٹا سیٹ")
            if (liftOverLinear >= 5) add("نان لینئیر پیٹرن (+${liftOverLinear}% بہتر)")
            else if (linearBaseline != null && linearBaseline.rSquared >= 0.85) add("مضبوط لینئیر تعلق")
        }

        val fmtR2 = String.format(Locale.ROOT, "%.2f", winner.rSquared)
        val fmtRmse = ValueParsers.formatCompact(winner.rmse)
        val reasonEn = buildString {
            append("Recommended because ${winner.modelType.label} ranked #1 out of ${ranked.size} tested models on unseen data (Test R² = $fmtR2, RMSE = $fmtRmse). ")
            when {
                liftOverLinear >= 5 -> append("It beat Linear Regression by +$liftOverLinear% — showing non-linear patterns in your dataset.")
                winner.modelType == MlModelType.LINEAR_OLS || winner.modelType == MlModelType.RIDGE_L2 || winner.modelType == MlModelType.LASSO_L1 ->
                    append("Your data follows a clean linear relationship, so a simpler regularized model achieves strong R² fit without overfitting.")
                catSharePct >= 40 -> append("Your table contains many category columns, giving boosting models a strong edge.")
                else -> append("It delivered the lowest prediction error with strong generalization across the 80/20 split.")
            }
        }
        val reasonUr = buildString {
            append("${winner.modelType.label} کل ${ranked.size} ٹیسٹ کیے گئے ماڈلز میں نمبر 1 رہا (Test R² = $fmtR2، RMSE = $fmtRmse)۔ ")
            when {
                liftOverLinear >= 5 -> append("اس نے لینئیر ماڈل کے مقابلے میں +$liftOverLinear% بہتر نتیجہ دیا، یعنی آپ کے ڈیٹا میں گہرے اور پیچیدہ پیٹرن موجود ہیں۔")
                winner.modelType == MlModelType.LINEAR_OLS || winner.modelType == MlModelType.RIDGE_L2 || winner.modelType == MlModelType.LASSO_L1 ->
                    append("آپ کا ڈیٹا سیدھا اور صاف ہے، اس لیے سادہ ماڈل بغیر اوورفٹنگ کے مضبوط R² فٹ دے رہا ہے۔")
                catSharePct >= 40 -> append("آپ کی فائل میں کیٹیگری کالمز زیادہ ہیں اس لیے یہ ماڈل بہترین انتخاب ہے۔")
                else -> append("اس نے 80/20 ٹیسٹ پر سب سے کم غلطی اور مضبوط ترین پیشگوئی دی۔")
            }
        }

        return AutoMlTournamentResult(
            targetColumn = targetCol,
            evaluations = ranked,
            recommended = winner,
            reasonEn = reasonEn,
            reasonUr = reasonUr,
            datasetSignalsEn = signalsEn,
            datasetSignalsUr = signalsUr
        )
    }

    private fun prepareSplit(frame: DataFrame, targetCol: String): SplitData? {
        val targetIdx = frame.columns.indexOf(targetCol)
        if (targetIdx < 0) return null
        val targetVals = frame.rows.map { ValueParsers.parseNumber(it.getOrNull(targetIdx).orEmpty()) }
        val allValid = targetVals.indices.filter { targetVals[it] != null }
        if (allValid.size < 10) return null

        // Deterministic even sampling capped at 2,000 rows keeps full 10-model tournament fast on 100k–200k+ datasets
        val maxSample = 2_000
        val sampled = if (allValid.size > maxSample) {
            val stride = allValid.size.toDouble() / maxSample
            (0 until maxSample).map { k -> allValid[(k * stride).toInt().coerceAtMost(allValid.lastIndex)] }
        } else {
            allValid
        }

        val featCols = mutableListOf<String>()
        val featIdx = mutableListOf<Int>()
        val isCat = mutableListOf<Boolean>()
        for ((cIdx, col) in frame.columns.withIndex()) {
            if (cIdx == targetIdx) continue
            val vals = sampled.map { frame.rows[it].getOrNull(cIdx)?.trim().orEmpty() }
            if (ValueParsers.isIdentifierColumn(col, vals.take(150))) continue
            val numCnt = vals.count { ValueParsers.parseNumber(it) != null }
            val uniq = vals.filter { it.isNotEmpty() }.toSet().size
            if (numCnt >= sampled.size * 0.55 && uniq >= 2) {
                featCols.add(col); featIdx.add(cIdx); isCat.add(false)
            } else if (uniq in 2..18 && vals.any { it.isNotEmpty() }) {
                featCols.add(col); featIdx.add(cIdx); isCat.add(true)
            }
        }
        if (featCols.isEmpty()) return null
        // Cap feature count for matrix stability & speed
        val keepF = minOf(featCols.size, 12)
        val fNames = featCols.take(keepF)
        val fIdx = featIdx.take(keepF)
        val fCat = isCat.take(keepF)

        val trainRows = mutableListOf<Int>()
        val testRows = mutableListOf<Int>()
        sampled.forEachIndexed { pos, rIdx ->
            if (pos % 5 == 4) testRows.add(rIdx) else trainRows.add(rIdx)
        }
        if (testRows.size < 2 || trainRows.size < 6) return null

        val yTrain = DoubleArray(trainRows.size) { i -> targetVals[trainRows[i]]!! }
        val yTest = DoubleArray(testRows.size) { i -> targetVals[testRows[i]]!! }
        val globalMean = yTrain.average()

        val xTrain = Array(trainRows.size) { DoubleArray(keepF) }
        val xTest = Array(testRows.size) { DoubleArray(keepF) }

        for (f in 0 until keepF) {
            val cIdx = fIdx[f]
            if (!fCat[f]) {
                val trVals = trainRows.map { ValueParsers.parseNumber(frame.rows[it].getOrNull(cIdx).orEmpty()) }
                val med = trVals.filterNotNull().sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] }
                val rawTr = DoubleArray(trainRows.size) { i -> trVals[i] ?: med }
                val mean = rawTr.average()
                val sd = sqrt(rawTr.map { (it - mean) * (it - mean) }.average()).let { if (it > 1e-9) it else 1.0 }
                for (i in trainRows.indices) xTrain[i][f] = (rawTr[i] - mean) / sd
                for (i in testRows.indices) {
                    val v = ValueParsers.parseNumber(frame.rows[testRows[i]].getOrNull(cIdx).orEmpty()) ?: med
                    xTest[i][f] = (v - mean) / sd
                }
            } else {
                // Smoothed leave-one-out target encoding on training rows (prevents self-leakage)
                val groupSum = mutableMapOf<String, Double>()
                val groupCnt = mutableMapOf<String, Int>()
                trainRows.forEachIndexed { i, rIdx ->
                    val key = frame.rows[rIdx].getOrNull(cIdx)?.trim().orEmpty().lowercase(Locale.ROOT)
                    groupSum[key] = (groupSum[key] ?: 0.0) + yTrain[i]
                    groupCnt[key] = (groupCnt[key] ?: 0) + 1
                }
                fun encodeTest(key: String): Double =
                    ((groupSum[key] ?: 0.0) + 5.0 * globalMean) / ((groupCnt[key] ?: 0) + 5.0)
                val rawTr = DoubleArray(trainRows.size) { i ->
                    val key = frame.rows[trainRows[i]].getOrNull(cIdx)?.trim().orEmpty().lowercase(Locale.ROOT)
                    val s = (groupSum[key] ?: 0.0) - yTrain[i]
                    val c = ((groupCnt[key] ?: 1) - 1).coerceAtLeast(0)
                    (s + 5.0 * globalMean) / (c + 5.0)
                }
                val mean = rawTr.average()
                val sd = sqrt(rawTr.map { (it - mean) * (it - mean) }.average()).let { if (it > 1e-9) it else 1.0 }
                for (i in trainRows.indices) xTrain[i][f] = (rawTr[i] - mean) / sd
                for (i in testRows.indices) {
                    val v = encodeTest(frame.rows[testRows[i]].getOrNull(cIdx)?.trim().orEmpty().lowercase(Locale.ROOT))
                    xTest[i][f] = (v - mean) / sd
                }
            }
        }
        return SplitData(fNames, xTrain, xTest, yTrain, yTest)
    }

    private fun fitRidge(
        x: Array<DoubleArray>,
        y: DoubleArray,
        lambda: Double,
        featureNames: List<String>
    ): Triple<DoubleArray, Double, List<Pair<String, Double>>> {
        val n = x.size
        val p = x[0].size
        val yMean = y.average()
        val ata = Array(p) { DoubleArray(p) }
        val atb = DoubleArray(p)

        for (i in 0 until n) {
            val yi = y[i] - yMean
            val xi = x[i]
            for (j in 0 until p) {
                atb[j] += xi[j] * yi
                for (k in j until p) {
                    ata[j][k] += xi[j] * xi[k]
                }
            }
        }
        for (j in 0 until p) {
            ata[j][j] += lambda
            for (k in 0 until j) ata[j][k] = ata[k][j]
        }

        val weights = solveGaussian(ata, atb)
        val topFeats = if (featureNames.size == p) {
            val totalAbs = weights.sumOf { abs(it) }.takeIf { it > 1e-12 } ?: 1.0
            featureNames.indices.map { j -> featureNames[j] to (abs(weights[j]) / totalAbs) * 100.0 }
                .sortedByDescending { it.second }.take(4)
        } else emptyList()
        return Triple(weights, yMean, topFeats)
    }

    private fun fitLasso(
        x: Array<DoubleArray>,
        y: DoubleArray,
        alpha: Double,
        featureNames: List<String>
    ): Triple<DoubleArray, Double, List<Pair<String, Double>>> {
        val n = x.size
        val p = x[0].size
        val yMean = y.average()
        val yCentered = DoubleArray(n) { i -> y[i] - yMean }
        val w = DoubleArray(p)
        val colNormSq = DoubleArray(p) { j ->
            var s = 0.0
            for (i in 0 until n) s += x[i][j] * x[i][j]
            if (s > 1e-12) s else 1.0
        }
        val thresh = alpha * n

        repeat(30) {
            for (j in 0 until p) {
                var rho = 0.0
                for (i in 0 until n) {
                    var predWithoutJ = 0.0
                    for (k in 0 until p) if (k != j) predWithoutJ += x[i][k] * w[k]
                    rho += x[i][j] * (yCentered[i] - predWithoutJ)
                }
                w[j] = when {
                    rho < -thresh -> (rho + thresh) / colNormSq[j]
                    rho > thresh -> (rho - thresh) / colNormSq[j]
                    else -> 0.0
                }
            }
        }
        val totalAbs = w.sumOf { abs(it) }.takeIf { it > 1e-12 } ?: 1.0
        val topFeats = featureNames.indices.map { j -> featureNames[j] to (abs(w[j]) / totalAbs) * 100.0 }
            .sortedByDescending { it.second }.take(4)
        return Triple(w, yMean, topFeats)
    }

    private fun predictLinear(x: Array<DoubleArray>, weights: DoubleArray, bias: Double): DoubleArray =
        DoubleArray(x.size) { i ->
            var s = bias
            val xi = x[i]
            for (j in weights.indices) s += xi[j] * weights[j]
            s
        }

    private fun expandPolyDeg2(x: Array<DoubleArray>, polyCols: Int): Array<DoubleArray> {
        val baseCols = x[0].size
        val extraCols = polyCols + (polyCols * (polyCols - 1)) / 2
        val totalCols = baseCols + extraCols
        return Array(x.size) { i ->
            val out = DoubleArray(totalCols)
            val xi = x[i]
            for (j in 0 until baseCols) out[j] = xi[j]
            var pos = baseCols
            for (j in 0 until polyCols) out[pos++] = (xi[j] * xi[j]).coerceIn(-25.0, 25.0)
            for (j in 0 until polyCols) {
                for (k in j + 1 until polyCols) {
                    out[pos++] = (xi[j] * xi[k]).coerceIn(-25.0, 25.0)
                }
            }
            out
        }
    }

    private fun buildTree(
        x: Array<DoubleArray>,
        y: DoubleArray,
        rows: List<Int>,
        features: List<Int>,
        depth: Int,
        maxDepth: Int,
        minLeaf: Int,
        gains: DoubleArray
    ): TreeNode {
        if (rows.isEmpty()) return TreeNode(isLeaf = true, value = 0.0)
        var ySum = 0.0
        for (r in rows) ySum += y[r]
        val mean = ySum / rows.size
        if (depth >= maxDepth || rows.size < minLeaf * 2) {
            return TreeNode(isLeaf = true, value = mean)
        }

        val parentSse = rows.sumOf { val d = y[it] - mean; d * d }
        var bestGain = 1e-9
        var bestFeat = -1
        var bestThr = 0.0
        var bestLeft = emptyList<Int>()
        var bestRight = emptyList<Int>()

        for (f in features) {
            val vals = rows.map { x[it][f] }.sorted()
            val quantiles = listOf(0.2, 0.35, 0.5, 0.65, 0.8)
            var lastThr = Double.NaN
            for (q in quantiles) {
                val idx = (q * (vals.size - 1)).toInt().coerceIn(0, vals.lastIndex)
                val thr = vals[idx]
                if (thr == lastThr) continue
                lastThr = thr

                val leftRows = ArrayList<Int>(rows.size)
                val rightRows = ArrayList<Int>(rows.size)
                var sumL = 0.0
                var sumR = 0.0
                for (r in rows) {
                    if (x[r][f] <= thr) { leftRows.add(r); sumL += y[r] }
                    else { rightRows.add(r); sumR += y[r] }
                }
                if (leftRows.size < minLeaf || rightRows.size < minLeaf) continue
                val mL = sumL / leftRows.size
                val mR = sumR / rightRows.size
                val sseL = leftRows.sumOf { val d = y[it] - mL; d * d }
                val sseR = rightRows.sumOf { val d = y[it] - mR; d * d }
                val gain = parentSse - (sseL + sseR)
                if (gain > bestGain) {
                    bestGain = gain
                    bestFeat = f
                    bestThr = thr
                    bestLeft = leftRows
                    bestRight = rightRows
                }
            }
        }

        if (bestFeat < 0) return TreeNode(isLeaf = true, value = mean)
        gains[bestFeat] += bestGain
        return TreeNode(
            isLeaf = false,
            value = mean,
            featureIdx = bestFeat,
            threshold = bestThr,
            left = buildTree(x, y, bestLeft, features, depth + 1, maxDepth, minLeaf, gains),
            right = buildTree(x, y, bestRight, features, depth + 1, maxDepth, minLeaf, gains)
        )
    }

    private fun evalTree(node: TreeNode, row: DoubleArray): Double {
        var cur = node
        while (!cur.isLeaf) {
            cur = if (row[cur.featureIdx] <= cur.threshold) cur.left ?: break else cur.right ?: break
        }
        return cur.value
    }

    private fun predictKnn(
        xTrain: Array<DoubleArray>,
        yTrain: DoubleArray,
        xTest: Array<DoubleArray>,
        k: Int
    ): DoubleArray {
        val maxRef = minOf(xTrain.size, 600)
        val stride = xTrain.size.toDouble() / maxRef
        val refIndices = IntArray(maxRef) { i -> (i * stride).toInt().coerceAtMost(xTrain.lastIndex) }

        return DoubleArray(xTest.size) { tIdx ->
            val xt = xTest[tIdx]
            val dists = ArrayList<Pair<Double, Double>>(maxRef)
            for (rIdx in refIndices) {
                val xr = xTrain[rIdx]
                var d2 = 0.0
                for (j in xt.indices) {
                    val diff = xt[j] - xr[j]
                    d2 += diff * diff
                }
                dists.add(sqrt(d2) to yTrain[rIdx])
            }
            dists.sortBy { it.first }
            var wSum = 0.0
            var wySum = 0.0
            for (n in 0 until minOf(k, dists.size)) {
                val (d, yVal) = dists[n]
                val w = 1.0 / (d + 1e-4)
                wSum += w
                wySum += w * yVal
            }
            if (wSum > 0.0) wySum / wSum else yTrain.average()
        }
    }

    private fun solveGaussian(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val p = b.size
        val m = Array(p) { r -> DoubleArray(p + 1) { c -> if (c < p) a[r][c] else b[r] } }
        for (i in 0 until p) {
            var pivotRow = i
            for (r in i + 1 until p) {
                if (abs(m[r][i]) > abs(m[pivotRow][i])) pivotRow = r
            }
            val tmp = m[i]; m[i] = m[pivotRow]; m[pivotRow] = tmp
            val pivot = m[i][i]
            if (abs(pivot) < 1e-12) continue
            for (c in i..p) m[i][c] /= pivot
            for (r in 0 until p) {
                if (r == i) continue
                val factor = m[r][i]
                for (c in i..p) m[r][c] -= factor * m[i][c]
            }
        }
        return DoubleArray(p) { i -> m[i][p].let { if (it.isFinite()) it else 0.0 } }
    }

    private fun scorePredictions(yTrue: DoubleArray, yPred: DoubleArray): Triple<Double, Double, Double> {
        val yMean = yTrue.average()
        var ssRes = 0.0
        var ssTot = 0.0
        var absSum = 0.0
        for (i in yTrue.indices) {
            val err = yTrue[i] - yPred[i]
            ssRes += err * err
            ssTot += (yTrue[i] - yMean) * (yTrue[i] - yMean)
            absSum += abs(err)
        }
        val r2 = if (ssTot > 1e-12) 1.0 - (ssRes / ssTot) else 0.0
        val rmse = sqrt(ssRes / yTrue.size.coerceAtLeast(1))
        val mae = absSum / yTrue.size.coerceAtLeast(1)
        return Triple(r2, rmse, mae)
    }

    private fun gainsToTopFeatures(gains: DoubleArray, names: List<String>): List<Pair<String, Double>> {
        val sum = gains.sum().takeIf { it > 1e-12 } ?: return emptyList()
        return names.indices.map { i -> names[i] to (gains[i] / sum) * 100.0 }
            .sortedByDescending { it.second }
            .take(4)
    }
}
